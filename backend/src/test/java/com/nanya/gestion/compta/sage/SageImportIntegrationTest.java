package com.nanya.gestion.compta.sage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:nanya-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SageImportIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder encoder;

    String compta;
    String logistique;

    @BeforeEach
    void comptes() throws Exception {
        compta = token(user("s-compta", Role.COMPTABLE));
        logistique = token(user("s-logist", Role.LOGISTICIEN));
    }

    @Test
    void journalSageAnalyseImporteEtAnnule() throws Exception {
        MockMultipartFile fichier = new MockMultipartFile("fichier", "journal-janvier.csv", "text/csv",
                SageAnalyseurTest.JOURNAL.getBytes(Charset.forName("windows-1252")));

        call(multipart("/api/compta/import-sage/analyse").file(fichier), logistique).andExpect(status().isForbidden());

        JsonNode a = read(call(multipart("/api/compta/import-sage/analyse").file(fichier), compta).andExpect(status().isOk()));
        assertThat(a.get("type").asText()).isEqualTo("ECRITURES");
        assertThat(a.get("nombreEcritures").asInt()).isEqualTo(3);
        assertThat(a.get("nombreDesequilibrees").asInt()).isEqualTo(1);
        Map<String, String> sugg = new HashMap<>();
        a.get("comptes").forEach(c -> sugg.put(c.get("numero").asText(), c.get("suggestion").asText()));
        assertThat(sugg).containsEntry("40100000", "401").containsEntry("52110000", "521").containsEntry("70100000", "701");

        // Écriture déséquilibrée : refus, sauf à importer seulement les écritures équilibrées
        call(multipart("/api/compta/import-sage").file(fichier), compta).andExpect(status().isBadRequest());
        JsonNode imp = read(call(multipart("/api/compta/import-sage").file(fichier)
                .file(options(Map.of("ignorerDesequilibrees", true))), compta).andExpect(status().isOk()));
        assertThat(imp.get("nombreEcritures").asInt()).isEqualTo(2);
        assertThat(imp.get("comptesCrees").asInt()).isZero();

        JsonNode ecritures = read(call(get("/api/compta/ecritures").param("debut", "2025-01-01").param("fin", "2025-01-31")
                .param("journal", "BANQUE"), compta).andExpect(status().isOk()));
        assertThat(ecritures).hasSize(1);
        assertThat(ecritures.get(0).get("source").asText()).isEqualTo("SAGE");
        assertThat(ecritures.get(0).at("/lignes/1/compte").asText()).isEqualTo("521");

        // Même fichier : refusé tant que l'import n'est pas annulé
        call(multipart("/api/compta/import-sage").file(fichier).file(options(Map.of("ignorerDesequilibrees", true))), compta)
                .andExpect(status().isConflict());
        call(delete("/api/compta/import-sage/" + imp.get("id").asLong()), compta).andExpect(status().isOk());
        assertThat(read(call(get("/api/compta/ecritures").param("debut", "2025-01-01").param("fin", "2025-01-31"), compta)))
                .isEmpty();
    }

    @Test
    void balanceRepriseEnANouveauxAvecNouveauCompte() throws Exception {
        MockMultipartFile fichier = new MockMultipartFile("fichier", "balance-2024.csv", "text/csv",
                SageAnalyseurTest.BALANCE.getBytes(StandardCharsets.UTF_8));
        call(multipart("/api/compta/import-sage").file(fichier).file(options(Map.of("type", "BALANCE"))), compta)
                .andExpect(status().isBadRequest()); // date des à-nouveaux manquante

        JsonNode imp = read(call(multipart("/api/compta/import-sage").file(fichier).file(options(Map.of(
                "type", "BALANCE", "dateBalance", "2024-12-31",
                "comptes", Map.of("52100000", "5212"),
                "journaux", Map.of("AN", "OD")))), compta).andExpect(status().isOk()));
        assertThat(imp.get("nombreEcritures").asInt()).isEqualTo(1);
        assertThat(imp.get("nombreLignes").asInt()).isEqualTo(4);
        assertThat(imp.get("comptesCrees").asInt()).isEqualTo(1);

        JsonNode an = read(call(get("/api/compta/ecritures").param("debut", "2024-12-31").param("fin", "2024-12-31"), compta));
        assertThat(an).hasSize(1);
        assertThat(an.get(0).get("totalDebit").decimalValue()).isEqualByComparingTo("850000");
        String plan = call(get("/api/compta/comptes"), compta).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(plan).contains("\"5212\"").contains("Banque BIA");

        call(delete("/api/compta/import-sage/" + imp.get("id").asLong()), compta).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ outils

    private MockMultipartFile options(Map<String, Object> o) throws Exception {
        return new MockMultipartFile("options", "", MediaType.APPLICATION_JSON_VALUE, json.writeValueAsBytes(o));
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
        return read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", "secret123"))))
                .andExpect(status().isOk())).get("token").asText();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
