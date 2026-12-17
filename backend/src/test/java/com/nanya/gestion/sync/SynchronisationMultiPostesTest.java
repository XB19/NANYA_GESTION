package com.nanya.gestion.sync;

import com.nanya.gestion.NanyaApplication;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.referentiel.ClientRepository;
import com.nanya.gestion.referentiel.Intermediaire;
import com.nanya.gestion.referentiel.IntermediaireRepository;
import com.nanya.gestion.transport.TransportDtos.ChargeDto;
import com.nanya.gestion.transport.TransportDtos.RecetteDto;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
import com.nanya.gestion.transport.TransportService;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.transport.Voyage.ChargeType;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Trois installations dans le même test : un serveur central et deux postes A et B, chacun avec sa base.
 * Les synchronisations sont déclenchées à la main, dans l'ordre voulu, pour reproduire les situations réelles
 * (poste hors ligne, modification au même moment à deux endroits, suppression…).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SynchronisationMultiPostesTest {

    static final String CLE = "cle-de-test-synchronisation-0123456789";

    static ConfigurableApplicationContext serveur;
    static ConfigurableApplicationContext a;
    static ConfigurableApplicationContext b;
    static String urlServeur;

    @BeforeAll
    static void demarrer() {
        serveur = noeud("serveur", "SERVEUR", null);
        urlServeur = "http://localhost:" + serveur.getEnvironment().getProperty("local.server.port");
        a = noeud("poste-a", "POSTE", urlServeur);
        b = noeud("poste-b", "POSTE", urlServeur);
    }

    @AfterAll
    static void arreter() {
        for (ConfigurableApplicationContext c : new ConfigurableApplicationContext[]{a, b, serveur}) {
            if (c != null) c.close();
        }
    }

    static ConfigurableApplicationContext noeud(String nom, String role, String url) {
        List<String> args = new java.util.ArrayList<>(List.of(
                "--spring.datasource.url=jdbc:h2:mem:sync-" + nom
                        + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--server.port=0",
                "--spring.jmx.enabled=false",
                "--spring.main.banner-mode=off",
                "--nanya.sync.role=" + role,
                "--nanya.sync.cle=" + CLE,
                "--nanya.sync.automatique=false",
                "--nanya.sync.lot=7"));
        if (url != null) {
            args.add("--nanya.sync.serveur-url=" + url);
        }
        return new SpringApplicationBuilder(NanyaApplication.class).profiles("test").run(args.toArray(String[]::new));
    }

    static SyncClientService.Bilan sync(ConfigurableApplicationContext poste) {
        SyncClientService.Bilan bilan = poste.getBean(SyncClientService.class).synchroniser();
        assertThat(bilan.reussie()).as(bilan.message()).isTrue();
        return bilan;
    }

    static <T> T bean(ConfigurableApplicationContext c, Class<T> t) {
        return c.getBean(t);
    }

    static JdbcTemplate jdbc(ConfigurableApplicationContext c) {
        return c.getBean(JdbcTemplate.class);
    }

    static long compter(ConfigurableApplicationContext c, String sql, Object... args) {
        Long n = jdbc(c).queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    static Client client(ConfigurableApplicationContext c, UUID uuid) {
        return bean(c, TransactionTemplate.class).execute(s -> bean(c, ClientRepository.class).findAll().stream()
                .filter(x -> x.getUuid().equals(uuid)).findFirst().orElse(null));
    }

    // ------------------------------------------------------------------ scénarios

    @Test
    @Order(1)
    void premiereSynchronisationFusionneLesDonneesDeBase() {
        // Chaque base a créé au démarrage son compte admin et le plan comptable.
        long comptes = compter(serveur, "select count(*) from compte_comptable");
        sync(a);
        sync(b);
        assertThat(compter(serveur, "select count(*) from app_user where username = 'admin'")).isEqualTo(1);
        assertThat(compter(serveur, "select count(*) from compte_comptable")).isEqualTo(comptes);
        UUID admin = jdbc(serveur).queryForObject("select uuid from app_user where username = 'admin'", UUID.class);
        assertThat(jdbc(a).queryForObject("select uuid from app_user where username = 'admin'", UUID.class)).isEqualTo(admin);
        assertThat(jdbc(b).queryForObject("select uuid from app_user where username = 'admin'", UUID.class)).isEqualTo(admin);
        UUID c571 = jdbc(serveur).queryForObject("select uuid from compte_comptable where numero = '571'", UUID.class);
        assertThat(jdbc(b).queryForObject("select uuid from compte_comptable where numero = '571'", UUID.class)).isEqualTo(c571);
        assertThat(bean(a, JournalSyncService.class).etat().changementsEnAttente()).isZero();
        assertThat(bean(a, JournalSyncService.class).etat().poste().numero()).isNotNull();
    }

    @Test
    @Order(2)
    void voyageSaisiHorsLigneSurAArriveSurBAvecSonEcriture() {
        // A est coupé du serveur : la saisie fonctionne, les changements attendent.
        SyncProperties pa = bean(a, SyncProperties.class);
        pa.setServeurUrl("http://localhost:1");
        Camion cam = new Camion();
        cam.setPlaqueTete("TG-HYB-01");
        Camion camion = bean(a, TransactionTemplate.class).execute(s -> bean(a, CamionRepository.class).save(cam));
        Client cl = new Client();
        cl.setNom("Quincaillerie Espoir");
        Client client = bean(a, TransactionTemplate.class).execute(s -> bean(a, ClientRepository.class).save(cl));
        VoyageDto v = bean(a, TransportService.class).saveVoyage(null, voyage(camion, client, "500000"));

        SyncClientService.Bilan horsLigne = bean(a, SyncClientService.class).synchroniser();
        assertThat(horsLigne.reussie()).isFalse();
        assertThat(horsLigne.message()).startsWith("Hors ligne");
        assertThat(bean(a, JournalSyncService.class).etat().changementsEnAttente()).isPositive();

        // La connexion revient.
        pa.setServeurUrl(urlServeur);
        sync(a);
        assertThat(bean(a, JournalSyncService.class).etat().changementsEnAttente()).isZero();
        sync(b);

        UUID uv = jdbc(a).queryForObject("select uuid from voyage where id = ?", UUID.class, v.id());
        Long idB = jdbc(b).queryForObject("select id from voyage where uuid = ?", Long.class, uv);
        assertThat(jdbc(b).queryForObject("select reference from voyage where id = ?", String.class, idB)).isEqualTo(v.reference());
        assertThat(jdbc(b).queryForObject("select c.nom from voyage v join client c on c.id = v.client_id where v.id = ?",
                String.class, idB)).isEqualTo("Quincaillerie Espoir");
        assertThat(compter(b, "select count(*) from voyage_charge where voyage_id = ?", idB)).isEqualTo(1);
        // L'écriture du voyage pointe vers le voyage de B (n° local traduit), pas vers celui de A.
        assertThat(compter(b, "select count(*) from ecriture where source = 'VOYAGE' and source_id = ?", idB)).isEqualTo(1);

        // B modifie le voyage : son écriture est mise à jour, pas dupliquée.
        Camion camB = bean(b, TransactionTemplate.class).execute(s -> bean(b, CamionRepository.class).findAll().stream()
                .filter(x -> x.getPlaqueTete().equals("TG-HYB-01")).findFirst().orElseThrow());
        Client clB = client(b, client.getUuid());
        bean(b, TransportService.class).saveVoyage(idB, voyage(camB, clB, "650000"));
        assertThat(compter(b, "select count(*) from ecriture where source = 'VOYAGE' and source_id = ?", idB)).isEqualTo(1);
        sync(b);
        sync(a);
        assertThat(compter(a, "select count(*) from ecriture where source = 'VOYAGE' and source_id = ?", v.id())).isEqualTo(1);
        assertThat(jdbc(a).queryForObject("select montant from voyage_charge where voyage_id = ?", BigDecimal.class, v.id()))
                .isEqualByComparingTo("650000");
        assertThat(compter(serveur, "select count(*) from ecriture where source = 'VOYAGE'")).isEqualTo(1);
    }

    @Test
    @Order(3)
    void modifieAuxDeuxEndroitsLaPlusRecenteGagneEtLAutreEstGardee() throws Exception {
        Client cl = new Client();
        cl.setNom("Ets Conflit");
        Client c = bean(a, TransactionTemplate.class).execute(s -> bean(a, ClientRepository.class).save(cl));
        sync(a);
        sync(b);

        // A puis B modifient le même client sans s'être synchronisés.
        modifierTelephone(a, c.getUuid(), "90 00 00 01");
        Thread.sleep(20);
        modifierTelephone(b, c.getUuid(), "90 00 00 02");
        sync(a);
        SyncClientService.Bilan bilanB = sync(b);
        assertThat(bilanB.conflits()).isEqualTo(1);
        sync(a);

        assertThat(client(a, c.getUuid()).getTelephone()).isEqualTo("90 00 00 02");
        assertThat(client(b, c.getUuid()).getTelephone()).isEqualTo("90 00 00 02");
        assertThat(compter(serveur, "select count(*) from sync_conflit where cle = ?", c.getUuid().toString())).isEqualTo(1);
        String perdue = jdbc(serveur).queryForObject("select version_perdante from sync_conflit where cle = ?", String.class,
                c.getUuid().toString());
        assertThat(perdue).contains("90 00 00 01");

        // Cas inverse : B modifie d'abord, A ensuite mais A se synchronise en dernier -> A gagne.
        modifierTelephone(b, c.getUuid(), "90 00 00 03");
        Thread.sleep(20);
        modifierTelephone(a, c.getUuid(), "90 00 00 04");
        sync(b);
        sync(a);
        sync(b);
        assertThat(client(b, c.getUuid()).getTelephone()).isEqualTo("90 00 00 04");
        assertThat(client(a, c.getUuid()).getTelephone()).isEqualTo("90 00 00 04");
    }

    @Test
    @Order(4)
    void uneSuppressionSePropage() {
        Intermediaire i = new Intermediaire();
        i.setNom("Agent à supprimer");
        Intermediaire x = bean(a, TransactionTemplate.class).execute(s -> bean(a, IntermediaireRepository.class).save(i));
        sync(a);
        sync(b);
        assertThat(compter(b, "select count(*) from intermediaire where uuid = ?", x.getUuid())).isEqualTo(1);
        bean(a, TransactionTemplate.class).executeWithoutResult(s -> bean(a, IntermediaireRepository.class).deleteById(x.getId()));
        sync(a);
        sync(b);
        assertThat(compter(b, "select count(*) from intermediaire where uuid = ?", x.getUuid())).isZero();
        assertThat(compter(serveur, "select count(*) from intermediaire where uuid = ?", x.getUuid())).isZero();
    }

    @Test
    @Order(5)
    void suppressionRefuseeQuandLEnregistrementSertAilleurs() {
        // B utilise un client dans un bon de commande pendant que A le supprime.
        Client cl = new Client();
        cl.setNom("Client très utilisé");
        Client c = bean(a, TransactionTemplate.class).execute(s -> bean(a, ClientRepository.class).save(cl));
        sync(a);
        sync(b);
        Client cb = client(b, c.getUuid());
        Camion cam = bean(b, TransactionTemplate.class).execute(s -> bean(b, CamionRepository.class).findAll().get(0));
        bean(b, TransportService.class).saveVoyage(null, voyage(cam, cb, "100000"));
        sync(b);

        bean(a, TransactionTemplate.class).executeWithoutResult(s -> bean(a, ClientRepository.class).deleteById(c.getId()));
        sync(a);
        sync(a);
        // Le client revient sur A, avec le voyage de B qui l'utilise.
        assertThat(client(a, c.getUuid())).isNotNull();
        assertThat(compter(serveur, "select count(*) from sync_conflit where cle = ? and motif like 'Suppression refusée%'",
                c.getUuid().toString())).isEqualTo(1);
    }

    @Test
    @Order(6)
    void bonDeCommandeEtEcritureVontDeBVersA() {
        CommandeDto cmd = bean(b, VenteService.class).saveCommande(null, new CommandeRequest(LocalDate.of(2026, 12, 10),
                null, null, "CPJ 45", new BigDecimal("90"), new BigDecimal("6480000"), null));
        sync(b);
        sync(a);
        UUID u = jdbc(b).queryForObject("select uuid from bon_commande where id = ?", UUID.class, cmd.id());
        Long idA = jdbc(a).queryForObject("select id from bon_commande where uuid = ?", Long.class, u);
        assertThat(jdbc(a).queryForObject("select numero from bon_commande where id = ?", String.class, idA)).isEqualTo(cmd.numero());
        assertThat(compter(a, "select count(*) from ecriture where source = 'COMMANDE' and source_id = ?", idA)).isEqualTo(1);
        assertThat(compter(a, "select count(*) from ligne_ecriture l join ecriture e on e.id = l.ecriture_id "
                + "where e.source = 'COMMANDE' and e.source_id = ?", idA)).isEqualTo(2);
    }

    @Test
    @Order(7)
    void synchroniserDeuxFoisNeChangeRien() {
        sync(a);
        sync(b);
        long voyages = compter(a, "select count(*) from voyage");
        long ecritures = compter(a, "select count(*) from ecriture");
        SyncClientService.Bilan r = sync(a);
        assertThat(r.envoyes()).isZero();
        assertThat(compter(a, "select count(*) from voyage")).isEqualTo(voyages);
        assertThat(compter(a, "select count(*) from ecriture")).isEqualTo(ecritures);
        assertThat(compter(b, "select count(*) from voyage")).isEqualTo(voyages);
        assertThat(compter(b, "select count(*) from ecriture")).isEqualTo(ecritures);
        assertThat(compter(serveur, "select count(*) from voyage")).isEqualTo(voyages);
    }

    @Test
    @Order(8)
    void cleInvalideRefusee() {
        SyncProperties pb = bean(b, SyncProperties.class);
        String vraie = pb.getCle();
        pb.setCle("mauvaise-cle-mauvaise-cle");
        try {
            SyncClientService.Bilan r = bean(b, SyncClientService.class).synchroniser();
            assertThat(r.reussie()).isFalse();
            assertThat(r.message()).contains("Clé de synchronisation refusée");
        } finally {
            pb.setCle(vraie);
        }
    }

    @Test
    @Order(9)
    void numerosParTrancheRecuEtParametre() {
        // Numéros : chaque poste a sa tranche, aucun doublon même hors ligne.
        int na = bean(a, JournalSyncService.class).etat().poste().numero();
        int nb = bean(b, JournalSyncService.class).etat().poste().numero();
        assertThat(na).isNotEqualTo(nb);
        LocalDate d = LocalDate.of(2027, 1, 8);
        CommandeDto ca = bean(a, VenteService.class).saveCommande(null, new CommandeRequest(d, null, null, "CPJ 45",
                new BigDecimal("45"), new BigDecimal("3240000"), null));
        CommandeDto cb = bean(b, VenteService.class).saveCommande(null, new CommandeRequest(d, null, null, "CPJ 45",
                new BigDecimal("45"), new BigDecimal("3240000"), null));
        assertThat(ca.numero()).isEqualTo(String.format("%03d/01/2027", na * 100 + 1));
        assertThat(cb.numero()).isEqualTo(String.format("%03d/01/2027", nb * 100 + 1));

        // Reçu joint à une charge : le fichier et le lien suivent.
        com.nanya.gestion.justificatif.Justificatif j = new com.nanya.gestion.justificatif.Justificatif();
        j.setNom("recu-carburant.jpg");
        j.setContentType("image/jpeg");
        j.setContenu(new byte[]{1, 2, 3, 4, 5});
        j.setTaille(5);
        com.nanya.gestion.justificatif.Justificatif jj = bean(a, TransactionTemplate.class).execute(st ->
                bean(a, com.nanya.gestion.justificatif.JustificatifRepository.class).save(j));
        Camion cam = bean(a, TransactionTemplate.class).execute(st -> bean(a, CamionRepository.class).findAll().get(0));
        LocalDate dv = LocalDate.of(2027, 1, 9);
        VoyageDto v = bean(a, TransportService.class).saveVoyage(null, new VoyageRequest(Voyage.Type.CIMENT,
                Voyage.Portee.LOCAL, Voyage.Statut.TERMINE, cam.getId(), null, dv, dv, "Lomé", "Kara", null, null,
                List.of(new RecetteDto("Transport", new BigDecimal("45"), null, new BigDecimal("900000"))),
                List.of(new ChargeDto(ChargeType.CARBURANT, null, new BigDecimal("300000"),
                        new com.nanya.gestion.justificatif.JustificatifRef(jj.getId(), "recu-carburant.jpg"))),
                true, null, null));
        assertThat(v.reference()).endsWith(String.format("-%04d", na * 1000 + 1));

        // Paramètre modifié sur A.
        bean(a, com.nanya.gestion.parametre.ParametreService.class).update(
                java.util.Map.of(com.nanya.gestion.parametre.ParametreService.SOLDE_INITIAL_CAISSE, "1250000"));

        sync(a);
        sync(b);
        sync(a);
        assertThat(compter(serveur, "select count(*) from bon_commande where numero like '%/01/2027'")).isEqualTo(2);
        assertThat(compter(a, "select count(*) from bon_commande where numero like '%/01/2027'")).isEqualTo(2);

        UUID uv = jdbc(a).queryForObject("select uuid from voyage where id = ?", UUID.class, v.id());
        Long idB = jdbc(b).queryForObject("select id from voyage where uuid = ?", Long.class, uv);
        Long jB = jdbc(b).queryForObject("select justificatif_id from voyage_charge where voyage_id = ?", Long.class, idB);
        assertThat(jdbc(b).queryForObject("select uuid from justificatif where id = ?", UUID.class, jB)).isEqualTo(jj.getUuid());
        assertThat(jdbc(b).queryForObject("select contenu from justificatif where id = ?", byte[].class, jB))
                .containsExactly(1, 2, 3, 4, 5);
        assertThat(jdbc(b).queryForObject("select valeur from parametre where cle = ?", String.class,
                com.nanya.gestion.parametre.ParametreService.SOLDE_INITIAL_CAISSE)).isEqualTo("1250000");
    }

    @Test
    @Order(10)
    void historiqueDesConflitsEtReglages() {
        // L'historique, tenu par le serveur, est lisible depuis un poste, avec les champs qui diffèrent.
        List<?> h = bean(a, SyncClientService.class).conflitsDuServeur();
        assertThat(h).isNotEmpty();
        List<ConflitService.Conflit> liste = bean(serveur, ConflitService.class).liste(50);
        ConflitService.Conflit tel = liste.stream().filter(c -> c.libelle().equals("Ets Conflit")).findFirst().orElseThrow();
        assertThat(tel.differences()).anySatisfy(d -> {
            assertThat(d.champ()).isEqualTo("telephone");
            assertThat(d.gardee()).isNotEqualTo(d.ecartee());
        });
        assertThat(tel.gardeePar()).startsWith("Poste ");

        // Test de connexion : bonne clé, mauvaise clé, mauvaise adresse.
        SyncClientService cl = bean(b, SyncClientService.class);
        assertThat(cl.tester(urlServeur, CLE)).startsWith("Connexion réussie");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cl.tester(urlServeur, "mauvaise-cle-mauvaise-cle"))
                .hasMessageContaining("Clé");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cl.tester("http://localhost:1", CLE))
                .hasMessageContaining("injoignable");

        // Réglages enregistrés en base : B passe en autonome puis revient, la synchronisation reprend.
        SyncReglagesService r = bean(b, SyncReglagesService.class);
        r.modifier(new SyncReglagesService.Modification(SyncProperties.Role.AUTONOME, null, null));
        assertThat(bean(b, SyncProperties.class).estPoste()).isFalse();
        assertThat(cl.synchroniser().reussie()).isFalse();
        r.modifier(new SyncReglagesService.Modification(SyncProperties.Role.POSTE, urlServeur, null));
        assertThat(r.reglages().cleDefinie()).isTrue();
        sync(b);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        r.modifier(new SyncReglagesService.Modification(SyncProperties.Role.POSTE, "pas-une-adresse", null)))
                .hasMessageContaining("Adresse");
    }

    @Test
    @Order(11)
    void lesFichiersDesRecusVoyagentAPart() {
        byte[] photo = new byte[300_000];
        new java.util.Random(7).nextBytes(photo);
        com.nanya.gestion.justificatif.Justificatif j = new com.nanya.gestion.justificatif.Justificatif();
        j.setNom("bordereau.jpg");
        j.setContentType("image/jpeg");
        j.setContenu(photo);
        j.setTaille(photo.length);
        com.nanya.gestion.justificatif.Justificatif ja = bean(a, TransactionTemplate.class).execute(st ->
                bean(a, com.nanya.gestion.justificatif.JustificatifRepository.class).save(j));

        SyncClientService.Bilan ba = sync(a);
        assertThat(ba.fichiersEnvoyes()).isEqualTo(1);
        // Les données échangées ne contiennent pas le fichier.
        assertThat(bean(serveur, SyncServeurService.class).instantaneActuel("Justificatif", ja.getUuid().toString()))
                .doesNotContainKeys("contenu", "contenuPresent", "contenuEnvoye")
                .containsEntry("nom", "bordereau.jpg");
        assertThat(jdbc(serveur).queryForObject("select contenu from justificatif where uuid = ?", byte[].class, ja.getUuid()))
                .isEqualTo(photo);

        SyncClientService.Bilan bb = sync(b);
        assertThat(bb.fichiersRecus()).isEqualTo(1);
        Long idB = jdbc(b).queryForObject("select id from justificatif where uuid = ?", Long.class, ja.getUuid());
        assertThat(jdbc(b).queryForObject("select contenu from justificatif where id = ?", byte[].class, idB)).isEqualTo(photo);
        // Un fichier reçu n'est pas renvoyé par B.
        assertThat(jdbc(b).queryForObject("select contenu_envoye from justificatif where id = ?", Boolean.class, idB)).isTrue();

        // Reçu ouvert avant l'arrivée de son fichier : il est demandé tout de suite au serveur.
        jdbc(b).update("update justificatif set contenu = null, contenu_present = false where id = ?", idB);
        assertThat(bean(b, com.nanya.gestion.justificatif.JustificatifService.class).lire(idB).getContenu()).isEqualTo(photo);

        // Hors ligne : message clair, le fichier sera téléchargé plus tard.
        jdbc(b).update("update justificatif set contenu = null, contenu_present = false where id = ?", idB);
        SyncProperties pb = bean(b, SyncProperties.class);
        pb.setServeurUrl("http://localhost:1");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                            bean(b, com.nanya.gestion.justificatif.JustificatifService.class).lire(idB))
                    .hasMessageContaining("pas encore arrivé");
            assertThat(bean(b, JournalSyncService.class).etat().fichiersEnAttente()).isPositive();
        } finally {
            pb.setServeurUrl(urlServeur);
        }
        sync(b);
        assertThat(jdbc(b).queryForObject("select contenu from justificatif where id = ?", byte[].class, idB)).isEqualTo(photo);
    }

    // ------------------------------------------------------------------ outils

    static void modifierTelephone(ConfigurableApplicationContext c, UUID uuid, String tel) {
        bean(c, TransactionTemplate.class).executeWithoutResult(s -> {
            Client x = bean(c, ClientRepository.class).findAll().stream().filter(y -> y.getUuid().equals(uuid))
                    .findFirst().orElseThrow();
            x.setTelephone(tel);
        });
    }

    static VoyageRequest voyage(Camion c, Client client, String carburant) {
        LocalDate d = LocalDate.of(2026, 12, 5);
        return new VoyageRequest(Voyage.Type.CIMENT, Voyage.Portee.LOCAL, Voyage.Statut.TERMINE, c.getId(), null, d, d,
                "Lomé", "Kara", client.getId(), null,
                List.of(new RecetteDto("Transport", new BigDecimal("45"), null, new BigDecimal("900000"))),
                List.of(new ChargeDto(ChargeType.CARBURANT, null, new BigDecimal(carburant))), true, null, null);
    }
}
