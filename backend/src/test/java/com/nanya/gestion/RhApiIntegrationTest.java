package com.nanya.gestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nanya.gestion.compta.EcritureRepository;
import com.nanya.gestion.justificatif.JustificatifService;
import com.nanya.gestion.security.AppUser;
import com.nanya.gestion.security.AppUserRepository;
import com.nanya.gestion.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Démarre l'application complète sur H2 : le démarrage lui-même vérifie que les migrations Flyway
 * produisent exactement le schéma attendu par les entités (ddl-auto=validate).
 */
@SpringBootTest(properties = {
        // Propriétés en ligne : prioritaires sur d'éventuelles variables SPRING_DATASOURCE_* du poste
        "spring.datasource.url=jdbc:h2:mem:nanya-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RhApiIntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired EcritureRepository ecritures;
    @Autowired JustificatifService justificatifs;

    String compta;
    String caisse;
    String logistique;
    String daf;

    @BeforeEach
    void comptes() throws Exception {
        compta = token(user("t-compta", Role.COMPTABLE));
        caisse = token(user("t-caisse", Role.CAISSIERE));
        logistique = token(user("t-logist", Role.LOGISTICIEN));
        daf = token(user("t-daf", Role.DAF));
    }

    // ------------------------------------------------------------------ sécurité

    @Test
    void adminInitialDoitChangerSonMotDePasse() throws Exception {
        String t = login("admin", "admin123");
        call(get("/api/auth/me"), t).andExpect(status().isOk()).andExpect(jsonPath("$.doitChangerMotDePasse").value(true));
        call(get("/api/employes"), t).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        call(post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("ancien", "admin123", "nouveau", "admin123"))), t).andExpect(status().isBadRequest());
        call(post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("ancien", "admin123", "nouveau", "Nouveau-mdp-2026"))), t).andExpect(status().isOk());
        call(get("/api/employes"), t).andExpect(status().isOk());
    }

    @Test
    void donneesSalarialesReserveesAuxRolesConcernes() throws Exception {
        // Annuaire minimal : lisible par tous, sans salaire
        call(get("/api/employes/annuaire"), logistique).andExpect(status().isOk());
        String annuaire = call(get("/api/employes/annuaire"), logistique).andReturn().getResponse().getContentAsString();
        assertThat(annuaire).doesNotContain("salaireBase");

        call(get("/api/employes"), logistique).andExpect(status().isForbidden());
        call(get("/api/employes"), caisse).andExpect(status().isForbidden());
        call(get("/api/employes"), daf).andExpect(status().isOk());

        call(get("/api/paie").param("mois", "2026-01"), logistique).andExpect(status().isForbidden());
        call(get("/api/paie").param("mois", "2026-01"), caisse).andExpect(status().isOk());
        call(get("/api/avances"), logistique).andExpect(status().isForbidden());
        call(get("/api/compta/ecritures"), logistique).andExpect(status().isForbidden());
        call(get("/api/compta/ecritures"), compta).andExpect(status().isOk());
        call(get("/api/tresorerie/journal").param("compte", "CAISSE"), logistique).andExpect(status().isForbidden());

        call(post("/api/employes").contentType(MediaType.APPLICATION_JSON).content(body(employe("X", 100_000))), daf)
                .andExpect(status().isForbidden());
    }

    @Test
    void lEntiteNEstPlusLieeDirectementALaRequete() throws Exception {
        Map<String, Object> req = new java.util.HashMap<>(employe("MASS", 100_000));
        req.put("id", 999_999);
        req.put("createdBy", "pirate");
        JsonNode e = read(call(post("/api/employes").contentType(MediaType.APPLICATION_JSON).content(body(req)), compta)
                .andExpect(status().isOk()));
        assertThat(e.get("id").asLong()).isNotEqualTo(999_999L);
        assertThat(e.get("createdBy").asText()).isEqualTo("t-compta");
    }

    // ------------------------------------------------------------------ congés

    @Test
    void uneDecisionNePeutEtrePriseQuUneFois() throws Exception {
        long emp = creerEmploye("CONGE", 150_000, LocalDate.now().minusYears(2));
        LocalDate d = LocalDate.now().plusMonths(2).withDayOfMonth(3);
        long conge = creerConge(emp, "ANNUEL", d, d.plusDays(4));

        decider(conge, "APPROUVE", daf).andExpect(status().isOk());
        decider(conge, "REFUSE", daf).andExpect(status().isBadRequest());

        call(post("/api/conges/" + conge + "/annuler-decision"), daf).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"));
        decider(conge, "REFUSE", daf).andExpect(status().isOk());
    }

    @Test
    void congesQuiSeChevauchentRefuses() throws Exception {
        long emp = creerEmploye("CHEV", 150_000, LocalDate.now().minusYears(1));
        creerConge(emp, "ANNUEL", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13));
        call(post("/api/conges").contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "employeId", emp, "type", "MALADIE", "dateDebut", "2026-12-10", "dateFin", "2026-12-11"))), compta)
                .andExpect(status().isConflict());
    }

    // ------------------------------------------------------------------ paie

    @Test
    void cycleDePaieComplet() throws Exception {
        String mois = YearMonth.now().plusMonths(6).toString();
        YearMonth ym = YearMonth.parse(mois);
        long emp = creerEmploye("PAIE", 300_000, LocalDate.now().minusYears(3));

        JsonNode b = bulletinDe(read(call(post("/api/paie/generer").param("mois", mois), compta).andExpect(status().isOk())), emp);
        assertThat(b.get("joursAbsence").asInt()).isZero();

        // Absence approuvée APRÈS la génération : le brouillon doit être recalculé
        long absence = creerConge(emp, "SANS_SOLDE", ym.atDay(10), ym.atDay(12));
        decider(absence, "APPROUVE", daf).andExpect(status().isOk());
        b = read(call(get("/api/paie/" + b.get("id").asLong()), compta).andExpect(status().isOk()));
        assertThat(b.get("joursAbsence").asInt()).isEqualTo(3);
        assertThat(b.get("salaireBase").decimalValue()).isEqualByComparingTo("270000");

        // Saisie manuelle des jours : prioritaire ; vider le champ revient au calcul automatique
        long id = b.get("id").asLong();
        call(put("/api/paie/" + id).contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "joursAbsenceForce", 1, "impotSurSalaire", 5_000))), compta)
                .andExpect(status().isOk()).andExpect(jsonPath("$.joursAbsence").value(1));
        call(put("/api/paie/" + id).contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "impotSurSalaire", 5_000))), compta)
                .andExpect(status().isOk()).andExpect(jsonPath("$.joursAbsence").value(3))
                .andExpect(jsonPath("$.impotSurSalaire").value(5000));

        // Validation : écriture comptable passée
        long avant = ecritures.count();
        call(post("/api/paie/" + b.get("id").asLong() + "/valider"), compta).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("VALIDE"));
        assertThat(ecritures.count()).isEqualTo(avant + 1);

        // Paie clôturée : l'absence ne peut plus changer de statut
        call(post("/api/conges/" + absence + "/annuler-decision"), daf).andExpect(status().isBadRequest());

        // Employé avec historique : suppression refusée
        call(delete("/api/employes/" + emp), compta).andExpect(status().isConflict());
    }

    @Test
    void parametresDePaieValides() throws Exception {
        String admin = token(user("t-admin", Role.ADMIN));
        call(put("/api/parametres").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("paie.taux_cnss_salarie", "150"))), admin)
                .andExpect(status().isBadRequest());
        call(put("/api/parametres").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("paie.taux_cnss_patronal", "abc"))), admin)
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ justificatifs

    @Test
    void recuJointAUneAvanceEtAuMouvementDeCaisse() throws Exception {
        byte[] pdf = "%PDF-1.4 recu".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        call(multipart("/api/justificatifs").file(new MockMultipartFile("fichier", "virus.exe", "application/octet-stream", pdf)), caisse)
                .andExpect(status().isBadRequest());
        call(multipart("/api/justificatifs").file(new MockMultipartFile("fichier", "recu.pdf", "application/pdf", pdf)), daf)
                .andExpect(status().isForbidden());
        long id = read(call(multipart("/api/justificatifs")
                .file(new MockMultipartFile("fichier", "reçu avance.pdf", "application/pdf", pdf)), caisse)
                .andExpect(status().isOk())).get("id").asLong();

        long emp = creerEmploye("Recu", 100_000, LocalDate.of(2024, 1, 1));
        String mois = YearMonth.now().plusMonths(1).toString();
        JsonNode avance = read(call(post("/api/avances").contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "employeId", emp, "dateAvance", LocalDate.now().toString(), "montant", 10_000, "moisRetenue", mois,
                "payeeVia", "CAISSE", "justificatif", Map.of("id", id, "nom", "nom ignoré")))), caisse)
                .andExpect(status().isOk()));
        assertThat(avance.at("/justificatif/nom").asText()).isEqualTo("reçu avance.pdf");

        JsonNode journal = read(call(get("/api/tresorerie/journal").param("compte", "CAISSE")
                .param("mois", YearMonth.now().toString()), caisse).andExpect(status().isOk()));
        boolean trouve = false;
        for (JsonNode m : journal.get("mouvements")) {
            trouve |= m.at("/justificatif/id").asLong() == id;
        }
        assertThat(trouve).as("le mouvement de caisse de l'avance porte le reçu").isTrue();

        byte[] lu = call(get("/api/justificatifs/" + id), logistique).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf")).andReturn().getResponse().getContentAsByteArray();
        assertThat(lu).isEqualTo(pdf);

        call(post("/api/avances").contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "employeId", emp, "dateAvance", LocalDate.now().toString(), "montant", 10_000, "moisRetenue", mois,
                "payeeVia", "CAISSE", "justificatif", Map.of("id", 999_999)))), caisse)
                .andExpect(status().isNotFound());
    }

    @Test
    void recusNonRattachesSupprimes() throws Exception {
        byte[] img = "image".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long orphelin = read(call(multipart("/api/justificatifs")
                .file(new MockMultipartFile("fichier", "annule.jpg", "image/jpeg", img)), caisse)).get("id").asLong();
        long garde = read(call(multipart("/api/justificatifs")
                .file(new MockMultipartFile("fichier", "garde.jpg", "image/jpeg", img)), caisse)).get("id").asLong();
        long emp = creerEmploye("Orphelin", 100_000, LocalDate.of(2024, 1, 1));
        call(post("/api/avances").contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "employeId", emp, "dateAvance", LocalDate.now().toString(), "montant", 5_000,
                "moisRetenue", YearMonth.now().plusMonths(1).toString(), "payeeVia", "CAISSE",
                "justificatif", Map.of("id", garde)))), caisse).andExpect(status().isOk());

        // Envois récents : conservés le temps d'enregistrer l'opération
        justificatifs.supprimerOrphelins(java.time.Instant.now().minus(JustificatifService.DELAI_ORPHELIN));
        call(get("/api/justificatifs/" + orphelin), caisse).andExpect(status().isOk());

        assertThat(justificatifs.supprimerOrphelins(java.time.Instant.now().plusSeconds(60))).isPositive();
        call(get("/api/justificatifs/" + orphelin), caisse).andExpect(status().isNotFound());
        call(get("/api/justificatifs/" + garde), caisse).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ outils

    private JsonNode bulletinDe(JsonNode bulletins, long employeId) {
        for (JsonNode b : bulletins) {
            if (b.get("employeId").asLong() == employeId) {
                return b;
            }
        }
        throw new AssertionError("Pas de bulletin pour l'employé " + employeId);
    }

    private long creerEmploye(String nom, long salaire, LocalDate embauche) throws Exception {
        Map<String, Object> req = new java.util.HashMap<>(employe(nom, salaire));
        req.put("dateEmbauche", embauche.toString());
        req.put("numeroCompte", "TG0001");
        return read(call(post("/api/employes").contentType(MediaType.APPLICATION_JSON).content(body(req)), compta)
                .andExpect(status().isOk())).get("id").asLong();
    }

    private long creerConge(long emp, String type, LocalDate debut, LocalDate fin) throws Exception {
        return read(call(post("/api/conges").contentType(MediaType.APPLICATION_JSON).content(body(Map.of(
                "employeId", emp, "type", type, "dateDebut", debut.toString(), "dateFin", fin.toString()))), compta)
                .andExpect(status().isOk())).get("id").asLong();
    }

    private ResultActions decider(long conge, String statut, String t) throws Exception {
        return call(post("/api/conges/" + conge + "/decision").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("statut", statut))), t);
    }

    private static Map<String, Object> employe(String nom, long salaire) {
        return Map.of("nom", nom + SEQ.incrementAndGet(), "prenom", "Test", "poste", "Agent", "typeContrat", "CDI",
                "dateEmbauche", "2024-01-01", "salaireBase", salaire);
    }

    private String user(String username, Role role) {
        AppUser u = users.findByUsernameIgnoreCase(username).orElseGet(AppUser::new);
        u.setUsername(username);
        u.setNomComplet(username);
        u.setRole(role);
        u.setActif(true);
        u.setDoitChangerMotDePasse(false);
        u.setPasswordHash(encoder.encode("secret123"));
        users.save(u);
        return username;
    }

    private String token(String username) throws Exception {
        return login(username, "secret123");
    }

    private String login(String username, String password) throws Exception {
        return read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("username", username, "password", password)))).andExpect(status().isOk()))
                .get("token").asText();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String body(Object o) throws Exception {
        return json.writeValueAsString(o);
    }
}
