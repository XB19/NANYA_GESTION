package com.nanya.gestion.sync;

import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.referentiel.ClientRepository;
import com.nanya.gestion.transport.TransportDtos.ChargeDto;
import com.nanya.gestion.transport.TransportDtos.RecetteDto;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
import com.nanya.gestion.transport.TransportService;
import com.nanya.gestion.transport.Voyage.ChargeType;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:nanya-sync;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@ActiveProfiles("test")
@WithMockUser(username = "test", roles = "ADMIN")
class JournalSyncIntegrationTest {

    @Autowired ClientRepository clients;
    @Autowired CamionRepository camions;
    @Autowired TransportService transport;
    @Autowired VenteService ventes;
    @Autowired JournalSyncService journal;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @Test
    void creationModificationSuppressionSontNotees() {
        Client c = tx.execute(s -> clients.save(client("Ets Sync")));
        assertThat(c.getUuid()).isNotNull();
        assertThat(ops("Client", c.getUuid())).containsExactly("I");

        tx.executeWithoutResult(s -> {
            Client x = clients.findById(c.getId()).orElseThrow();
            x.setTelephone("90000000");
        });
        assertThat(ops("Client", c.getUuid())).containsExactly("I", "U");

        tx.executeWithoutResult(s -> clients.deleteById(c.getId()));
        assertThat(ops("Client", c.getUuid())).containsExactly("I", "U", "D");
    }

    @Test
    void creeEtSupprimeDansLaMemeTransactionNeLaisseRien() {
        UUID[] uuid = new UUID[1];
        tx.executeWithoutResult(s -> {
            Client c = clients.saveAndFlush(client("Éphémère"));
            uuid[0] = c.getUuid();
            Client x = clients.findById(c.getId()).orElseThrow();
            x.setTelephone("1");
            clients.saveAndFlush(x);
            clients.delete(x);
        });
        assertThat(ops("Client", uuid[0])).isEmpty();
    }

    @Test
    void transactionAnnuleeNeLaisseRien() {
        UUID[] uuid = new UUID[1];
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            Client c = clients.saveAndFlush(client("Annulé"));
            uuid[0] = c.getUuid();
            throw new IllegalStateException("échec");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(ops("Client", uuid[0])).isEmpty();
    }

    @Test
    void changementsRecusDuServeurNeSontPasRenvoyes() {
        Client c = SyncContext.sansJournal(() -> tx.execute(s -> clients.save(client("Venu d'ailleurs"))));
        assertThat(ops("Client", c.getUuid())).isEmpty();
        // le journal reprend normalement ensuite
        Client d = tx.execute(s -> clients.save(client("Saisi ici")));
        assertThat(ops("Client", d.getUuid())).containsExactly("I");
    }

    @Test
    void listesDuVoyageEtLignesDEcritureVoyagentAvecLeurDocument() {
        Camion cam = new Camion();
        cam.setPlaqueTete("TG-SYNC-01");
        Camion camion = tx.execute(s -> camions.save(cam));
        VoyageDto v = transport.saveVoyage(null, voyage(camion, "500000"));
        UUID uv = uuidDe("voyage", v.id());
        assertThat(ops("Voyage", uv)).containsExactly("I");

        // modifier une charge du voyage = une modification du voyage
        transport.saveVoyage(v.id(), voyage(camion, "650000"));
        assertThat(ops("Voyage", uv)).containsExactly("I", "U");

        // le bon de commande crée une écriture et ses lignes : une seule entrée pour l'écriture
        CommandeDto cmd = ventes.saveCommande(null, new CommandeRequest(LocalDate.of(2031, 5, 2), null, null, "CPJ 45",
                new BigDecimal("45"), new BigDecimal("3240000"), null));
        Long ecritureId = jdbc.queryForObject(
                "select id from ecriture where source = 'COMMANDE' and source_id = ?", Long.class, cmd.id());
        assertThat(ops("Ecriture", uuidDe("ecriture", ecritureId))).containsExactly("I");
        assertThat(ops("BonCommande", uuidDe("bon_commande", cmd.id()))).containsExactly("I");
    }

    @Test
    void etatDuPoste() {
        tx.execute(s -> clients.save(client("Compté")));
        JournalSyncService.Etat e = journal.etat();
        assertThat(e.poste().uuid()).isNotNull();
        assertThat(journal.etat().poste().uuid()).isEqualTo(e.poste().uuid());
        assertThat(e.changementsEnAttente()).isPositive();
        assertThat(journal.enAttente(1000)).isNotEmpty();
    }

    @Test
    void resumeDesOperations() {
        assertThat(JournalSyncListener.resumer("I", "U")).isEqualTo("I");
        assertThat(JournalSyncListener.resumer("I", "D")).isNull();
        assertThat(JournalSyncListener.resumer("U", "D")).isEqualTo("D");
        assertThat(JournalSyncListener.resumer("U", "U")).isEqualTo("U");
        assertThat(JournalSyncListener.resumer("D", "I")).isEqualTo("U");
    }

    private List<String> ops(String entite, UUID uuid) {
        return jdbc.queryForList("select operation from journal_sync where entite = ? and cle = ? order by id",
                String.class, entite, String.valueOf(uuid));
    }

    private UUID uuidDe(String table, Long id) {
        return jdbc.queryForObject("select uuid from " + table + " where id = ?", UUID.class, id);
    }

    private static Client client(String nom) {
        Client c = new Client();
        c.setNom(nom);
        return c;
    }

    private static VoyageRequest voyage(Camion c, String carburant) {
        LocalDate d = LocalDate.of(2031, 5, 3);
        return new VoyageRequest(Voyage.Type.CIMENT, Voyage.Portee.LOCAL, Voyage.Statut.TERMINE, c.getId(), null, d, d,
                "Lomé", "Kara", null, null,
                List.of(new RecetteDto("Transport", new BigDecimal("45"), null, new BigDecimal("900000"))),
                List.of(new ChargeDto(ChargeType.CARBURANT, null, new BigDecimal(carburant))), true, null, null);
    }
}
