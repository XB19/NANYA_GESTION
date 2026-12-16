package com.nanya.gestion;

import com.nanya.gestion.common.Periode;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.referentiel.ClientRepository;
import com.nanya.gestion.referentiel.IntermediaireRepository;
import com.nanya.gestion.security.Role;
import com.nanya.gestion.transport.TransportDtos.RecetteDto;
import com.nanya.gestion.transport.TransportDtos.SituationTransport;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
import com.nanya.gestion.transport.TransportService;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Remarques du client après la démonstration (numérotation, vue annuelle, tiers saisis, rôle Transport). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:nanya-remarques;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@ActiveProfiles("test")
@WithMockUser(username = "test", roles = "ADMIN")
class RemarquesClientIntegrationTest {

    @Autowired VenteService ventes;
    @Autowired TransportService transport;
    @Autowired CamionRepository camions;
    @Autowired ClientRepository clients;
    @Autowired IntermediaireRepository intermediaires;
    @Autowired com.nanya.gestion.vente.TamponService tampons;
    @Autowired com.nanya.gestion.vente.PrixStandardRepository prixStandards;

    @Test
    void numeroDeBonDeCommandeAutomatiqueParMois() {
        LocalDate nov = LocalDate.of(2031, 11, 25);
        CommandeDto a = ventes.saveCommande(null, commande(nov));
        CommandeDto b = ventes.saveCommande(null, commande(nov.minusDays(3)));
        CommandeDto c = ventes.saveCommande(null, commande(LocalDate.of(2031, 12, 2)));
        assertThat(a.numero()).isEqualTo("001/11/2031");
        assertThat(b.numero()).isEqualTo("002/11/2031");
        assertThat(c.numero()).isEqualTo("001/12/2031");
        assertThat(ventes.prochainNumeroCommande(nov)).isEqualTo("003/11/2031");

        // une modification garde le numéro
        CommandeDto a2 = ventes.saveCommande(a.id(), commande(nov));
        assertThat(a2.numero()).isEqualTo("001/11/2031");
    }

    @Test
    void clientEtIntermediaireTapesSontCreesUneSeuleFois() {
        Camion camion = camion("TG-REM-01");
        long avantC = clients.count();
        long avantI = intermediaires.count();
        VoyageDto v1 = transport.saveVoyage(null, voyage(camion, LocalDate.of(2030, 3, 4), "  Ets   Kossi ", "Agent Yao"));
        VoyageDto v2 = transport.saveVoyage(null, voyage(camion, LocalDate.of(2030, 3, 5), "ets kossi", "AGENT YAO"));
        assertThat(clients.count()).isEqualTo(avantC + 1);
        assertThat(intermediaires.count()).isEqualTo(avantI + 1);
        assertThat(v1.client().label()).isEqualTo("Ets Kossi");
        assertThat(v2.client().id()).isEqualTo(v1.client().id());
        assertThat(v2.intermediaire().id()).isEqualTo(v1.intermediaire().id());
    }

    @Test
    void situationAnnuelleDetailleLesDouzeMois() {
        Camion camion = camion("TG-REM-02");
        transport.saveVoyage(null, voyage(camion, LocalDate.of(2029, 2, 10), null, null));
        transport.saveVoyage(null, voyage(camion, LocalDate.of(2029, 9, 1), null, null));
        SituationTransport s = transport.situation(new Periode(LocalDate.of(2029, 1, 1), LocalDate.of(2029, 12, 31)));
        assertThat(s.parMois()).hasSize(12);
        assertThat(s.parMois().get(1).mois()).isEqualTo("2029-02");
        assertThat(s.parMois().get(1).recettes()).isEqualByComparingTo("500000");
        assertThat(s.parMois().get(0).nombreVoyages()).isZero();
        assertThat(s.recettes()).isEqualByComparingTo("1000000");
        assertThat(s.camions()).hasSize(1);

        SituationTransport m = transport.situation(Periode.of("2029-02", null, null));
        assertThat(m.parMois()).isEmpty();
    }

    @Test
    void situationAnnuelleDesVentes() {
        ventes.saveCommande(null, commande(LocalDate.of(2028, 4, 3)));
        var an = ventes.situation(new Periode(LocalDate.of(2028, 1, 1), LocalDate.of(2028, 12, 31)));
        assertThat(an.parMois()).hasSize(12);
        assertThat(an.parMois().get(3).montantCommandes()).isEqualByComparingTo("3240000");
        assertThat(an.montantCommandes()).isEqualByComparingTo("3240000");
        assertThat(ventes.situation(Periode.of("2028-04", null, null)).parMois()).isEmpty();
    }

    @Test
    void soldeTamponSurplusRemisesEtAlerte() {
        prix(LocalDate.of(2027, 1, 1), null, "80000");
        prix(LocalDate.of(2027, 1, 1), "Savanes", "85000");
        prix(LocalDate.of(2027, 3, 1), null, "82000"); // l'État change le prix général
        CommandeDto cmd = ventes.saveCommande(null, new CommandeRequest(LocalDate.of(2027, 1, 2), null, null, "CPJ 45",
                new BigDecimal("200"), new BigDecimal("14000000"), null));
        var ch = cmd; // les enlèvements suivent directement le bon de commande
        // +1 000 x 10 t = +10 000 (prix général 80 000)
        enlevement(ch.id(), LocalDate.of(2027, 1, 10), "Maritime", "10", "81000");
        // Savanes : prix régional 85 000 -> -2 000 x 20 t = -40 000
        enlevement(ch.id(), LocalDate.of(2027, 2, 5), "Savanes", "20", "83000");
        // mars : nouveau prix général 82 000 -> +500 x 10 t = +5 000
        enlevement(ch.id(), LocalDate.of(2027, 3, 5), "Plateaux", "10", "82500");

        assertThat(tampons.prixApplicable(LocalDate.of(2027, 3, 5), "savanes")).isEqualByComparingTo("85000");
        assertThat(tampons.prixApplicable(LocalDate.of(2026, 12, 31), null)).isNull();

        var fev = tampons.tampon(Periode.of("2027-02", null, null));
        assertThat(fev.soldeOuverture()).isEqualByComparingTo("10000");
        assertThat(fev.remises()).isEqualByComparingTo("40000");
        assertThat(fev.soldeFin()).isEqualByComparingTo("-30000");
        assertThat(fev.soldeActuel()).isEqualByComparingTo("-25000");
        assertThat(fev.alerte()).isTrue();
        assertThat(fev.lignes()).hasSize(1);

        var an = tampons.tampon(new Periode(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));
        assertThat(an.surplus()).isEqualByComparingTo("15000");
        assertThat(an.lignes()).hasSize(3);
    }

    @Test
    void circuitCimcoCommandeEnlevementChargement() {
        CommandeDto cmd = ventes.saveCommande(null, new CommandeRequest(LocalDate.of(2025, 11, 10), null, null,
                "CPJ 45", new BigDecimal("90"), new BigDecimal("6480000"), null));
        var enl = enlevement(cmd.id(), LocalDate.of(2025, 11, 14), "Savanes", "45", "80000");
        assertThat(enl.commande().label()).isEqualTo(cmd.numero());
        assertThat(enl.resteACharger()).isEqualByComparingTo("45");

        // un camion sans tonnage saisi charge tout le reste du bon d'enlèvement
        var ch = chargement(enl.id(), "4500226953", null);
        assertThat(ch.quantite()).isEqualByComparingTo("45");
        assertThat(ch.montantTransport()).isEqualByComparingTo("270000");
        assertThat(ch.enlevement().label()).isEqualTo(enl.numero());
        assertThat(ch.plaqueTete()).isEqualTo("TG0993BU");
        assertThat(ch.lieuChargement()).isEqualTo("LOME");

        // plus rien à charger, ni à enlever au-delà de la commande
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> chargement(enl.id(), "4500226954", "1"))
                .hasMessageContaining("déjà entièrement chargé");
        enlevement(cmd.id(), LocalDate.of(2025, 11, 15), "Kara", "45", "80000");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> enlevement(cmd.id(), LocalDate.of(2025, 11, 16), "Kara2", "1", "80000"))
                .hasMessageContaining("reste à enlever");
        // un enlèvement chargé ne peut pas être supprimé
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ventes.deleteEnlevement(enl.id()))
                .hasMessageContaining("bons de chargement");

        var s = ventes.situation(Periode.of("2025-11", null, null));
        assertThat(s.totalTransport()).isEqualByComparingTo("270000");
        assertThat(s.etatTransport()).hasSize(1);
        assertThat(s.etatTransport().get(0).numeroChargement()).isEqualTo("4500226953");
        assertThat(s.tonnage()).isEqualByComparingTo("90");
    }

    @Test
    void roleLogisticienAfficheTransport() {
        assertThat(Role.LOGISTICIEN.getLibelle()).isEqualTo("Transport");
    }

    private void prix(LocalDate d, String region, String montant) {
        com.nanya.gestion.vente.PrixStandard p = new com.nanya.gestion.vente.PrixStandard();
        p.setDateEffet(d);
        p.setRegion(region);
        p.setPrixTonne(new BigDecimal(montant));
        prixStandards.save(p);
    }

    private com.nanya.gestion.vente.VenteDtos.EnlevementDto enlevement(Long commandeId, LocalDate d, String region,
                                                                       String qte, String prix) {
        return ventes.saveEnlevement(null, new com.nanya.gestion.vente.VenteDtos.EnlevementRequest(d,
                "BE-" + d + region, commandeId, "CPJ 45 SAC 50 KG KRAFT", "Kraft", new BigDecimal(qte), region,
                null, "LOME", null, "Client " + region, new BigDecimal(prix)));
    }

    private com.nanya.gestion.vente.VenteDtos.ChargementDto chargement(Long enlevementId, String numero, String qte) {
        return ventes.saveChargement(null, new com.nanya.gestion.vente.VenteDtos.ChargementRequest(
                LocalDate.of(2025, 11, 14), numero, enlevementId, null, "tg0993bu", "tg0994bu", null, null,
                "Kossi", "90000000", "P-12", LocalDate.of(2025, 11, 14), qte == null ? null : new BigDecimal(qte),
                new BigDecimal("6000")));
    }

    private static CommandeRequest commande(LocalDate d) {
        return new CommandeRequest(d, null, null, "CPJ 45", new BigDecimal("45"), new BigDecimal("3240000"), null);
    }

    private Camion camion(String plaque) {
        Camion c = new Camion();
        c.setPlaqueTete(plaque);
        return camions.save(c);
    }

    private static VoyageRequest voyage(Camion c, LocalDate d, String client, String intermediaire) {
        return new VoyageRequest(Voyage.Type.CIMENT, Voyage.Portee.LOCAL, Voyage.Statut.TERMINE, c.getId(), null, d, d,
                "Lomé", "Dapaong", null, null,
                List.of(new RecetteDto("Transport", new BigDecimal("45"), null, new BigDecimal("500000"))),
                List.of(), true, null, null, client, intermediaire);
    }
}
