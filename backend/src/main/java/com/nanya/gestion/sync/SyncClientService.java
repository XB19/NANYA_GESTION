package com.nanya.gestion.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nanya.gestion.parametre.Parametre;
import com.nanya.gestion.sync.SyncDtos.ChangementEnvoye;
import com.nanya.gestion.sync.SyncDtos.ChangementRecu;
import com.nanya.gestion.sync.SyncDtos.Envoi;
import com.nanya.gestion.sync.SyncDtos.Reception;
import com.nanya.gestion.sync.SyncDtos.ResultatEnvoi;
import com.nanya.gestion.sync.SyncDtos.ResultatsEnvoi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Côté poste : envoie les changements locaux au serveur central, puis reçoit ceux des autres.
 * Sans connexion, rien n'est perdu : le journal garde tout et l'envoi reprend au passage suivant.
 * Un envoi interrompu peut être refait sans risque (le serveur applique l'état, pas une différence).
 */
@Service
@RequiredArgsConstructor
public class SyncClientService {

    private static final Logger log = LoggerFactory.getLogger(SyncClientService.class);
    private static final int MAX_TOURS = 200;

    private final SyncProperties props;
    private final JournalSyncService journal;
    private final PosteLocalService postes;
    private final SyncApplicateur applicateur;
    private final SnapshotCodec codec;
    private final EntitesSync entites;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final SyncFichiersService fichiers;
    private final PlatformTransactionManager txManager;

    @PersistenceContext
    private EntityManager em;

    private final AtomicBoolean enCours = new AtomicBoolean();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public record Bilan(boolean reussie, int envoyes, int recus, int conflits, int enAttente, String message,
                        int fichiersEnvoyes, int fichiersRecus) {
        Bilan(boolean reussie, int envoyes, int recus, int conflits, int enAttente, String message) {
            this(reussie, envoyes, recus, conflits, enAttente, message, 0, 0);
        }
    }

    /** Hors ligne : le serveur ne répond pas. */
    static class HorsLigne extends RuntimeException {
        HorsLigne(String m, Throwable c) {
            super(m, c);
        }
    }

    public Bilan synchroniser() {
        if (!props.estPoste()) {
            return new Bilan(false, 0, 0, 0, 0, "Ce poste n'est pas relié à un serveur central");
        }
        if (!enCours.compareAndSet(false, true)) {
            return new Bilan(false, 0, 0, 0, 0, "Synchronisation déjà en cours");
        }
        try {
            journal.journaliserExistant();
            PosteLocalService.Poste p = postes.poste();
            if (p.numero() == null) {
                SyncDtos.PosteEnregistre r = appeler("POST", "/api/sync/serveur/enregistrer",
                        new SyncDtos.Enregistrement(p.uuid().toString(), p.nom()), SyncDtos.PosteEnregistre.class);
                journal.retenirNumero(r.numero());
            }
            int[] env = envoyer(p.uuid().toString());
            int[] rec = recevoir(p.uuid().toString());
            SyncFichiersService.Transfert f = fichiers.transferer();
            String message = env[2] + rec[1] > 0
                    ? (env[2] + rec[1]) + " changement(s) en attente d'un enregistrement lié ou refusé(s) : " + derniereRaison
                    : null;
            journal.noterSynchro(true, message);
            return new Bilan(true, env[0], rec[0], env[1], env[2] + rec[1], message, f.envoyes(), f.recus());
        } catch (HorsLigne e) {
            journal.noterSynchro(false, "Hors ligne : " + e.getMessage());
            return new Bilan(false, 0, 0, 0, 0, "Hors ligne : " + e.getMessage());
        } catch (RuntimeException e) {
            log.warn("Synchronisation interrompue", e);
            journal.noterSynchro(false, "Erreur : " + e.getMessage());
            return new Bilan(false, 0, 0, 0, 0, "Erreur : " + e.getMessage());
        } finally {
            enCours.set(false);
        }
    }

    private volatile String derniereRaison;

    // ------------------------------------------------------------------ envoi

    private record Groupe(String entite, String cle, List<Long> ids, Instant horodatage) {
    }

    /** @return {envoyés, conflits, restés en attente} */
    private int[] envoyer(String poste) {
        int envoyes = 0, conflits = 0, attente = 0;
        java.util.Set<String> bloques = new java.util.HashSet<>();
        for (int tour = 0; tour < MAX_TOURS; tour++) {
            List<JournalSyncService.Changement> lignes = journal.enAttente(props.getLot() * 5);
            Map<String, Groupe> groupes = new LinkedHashMap<>();
            for (JournalSyncService.Changement c : lignes) {
                String k = c.entite() + "|" + c.cle();
                if (bloques.contains(k)) continue;
                Groupe g = groupes.get(k);
                if (g == null) {
                    if (groupes.size() >= props.getLot()) continue;
                    g = new Groupe(c.entite(), c.cle(), new ArrayList<>(), c.horodatage());
                    groupes.put(k, g);
                }
                g.ids().add(c.id());
                groupes.put(k, new Groupe(g.entite(), g.cle(), g.ids(), c.horodatage()));
            }
            if (groupes.isEmpty()) break;

            List<ChangementEnvoye> lot = new ArrayList<>();
            for (Groupe g : groupes.values()) {
                Map<String, Object> m = entites.connue(g.entite()) ? etatLocal(g.entite(), g.cle()) : null;
                lot.add(new ChangementEnvoye(g.entite(), g.cle(), m == null ? "D" : "U", g.horodatage(),
                        journal.versionConnue(g.entite(), g.cle()), m));
            }
            ResultatsEnvoi r = appeler("POST", "/api/sync/serveur/push", new Envoi(poste, lot), ResultatsEnvoi.class);
            int progres = 0;
            for (ResultatEnvoi x : r.resultats()) {
                Groupe g = groupes.get(x.entite() + "|" + x.cle());
                if (g == null) continue;
                switch (x.statut()) {
                    case APPLIQUE, CONFLIT_GAGNE -> {
                        if (x.uuidCanonique() != null && !x.uuidCanonique().equals(x.cle())) {
                            adopterUuid(x.entite(), x.cle(), x.uuidCanonique());
                        }
                        journal.retenirVersion(x.entite(), x.uuidCanonique() == null ? x.cle() : x.uuidCanonique(), x.version());
                        journal.marquerTransmis(g.ids());
                        envoyes++;
                        progres++;
                        if (x.statut() == SyncDtos.Statut.CONFLIT_GAGNE) conflits++;
                    }
                    case CONFLIT_PERDU -> {
                        journal.marquerTransmis(g.ids());
                        envoyes++;
                        conflits++;
                        progres++;
                    }
                    case ATTENTE, ERREUR -> {
                        bloques.add(x.entite() + "|" + x.cle());
                        derniereRaison = x.message();
                        attente++;
                    }
                }
            }
            if (progres == 0 && bloques.size() >= groupes.size()) {
                // Plus rien ne passe pour l'instant : on réessaiera à la prochaine synchronisation.
                continue;
            }
            bloques.clear();
            attente = 0;
        }
        return new int[]{envoyes, conflits, attente};
    }

    private Map<String, Object> etatLocal(String entite, String cle) {
        return tx(true).execute(s -> {
            Class<?> type = entites.classe(entite);
            Object o = type == Parametre.class ? em.find(Parametre.class, cle) : codec.trouver(type, UUID.fromString(cle));
            return o == null ? null : codec.versInstantane(o);
        });
    }

    /** Le serveur connaissait déjà cet enregistrement (même numéro métier) sous un autre uuid : on l'adopte. */
    private void adopterUuid(String entite, String ancien, String nouveau) {
        tx(false).executeWithoutResult(s -> {
            Class<?> type = entites.classe(entite);
            jdbc.update("update " + entites.table(type) + " set uuid = ? where uuid = ?", UUID.fromString(nouveau),
                    UUID.fromString(ancien));
            jdbc.update("update journal_sync set cle = ? where entite = ? and cle = ?", nouveau, entite, ancien);
            jdbc.update("delete from sync_base where entite = ? and cle = ?", entite, ancien);
        });
    }

    // ------------------------------------------------------------------ réception

    /** @return {reçus, restés en échec} */
    private int[] recevoir(String poste) {
        int recus = 0;
        long curseur = journal.curseur();
        for (int tour = 0; tour < MAX_TOURS; tour++) {
            Reception r = appeler("GET", "/api/sync/serveur/pull?poste=" + poste + "&curseur=" + curseur
                    + "&lot=" + props.getLot(), null, Reception.class);
            List<ChangementRecu> restants = new ArrayList<>(r.changements());
            // Plusieurs passes : un enregistrement peut dépendre d'un autre arrivé plus loin dans le lot.
            for (int passe = 0; passe < 5 && !restants.isEmpty(); passe++) {
                List<ChangementRecu> echecs = new ArrayList<>();
                for (ChangementRecu c : restants) {
                    if (!entites.connue(c.entite())) continue;
                    if (journal.aDesChangementsEnAttente(c.entite(), c.cle())) {
                        continue; // modifié ici aussi : le serveur tranchera à l'envoi
                    }
                    if (journal.versionConnue(c.entite(), c.cle()) >= c.version()) {
                        continue; // déjà reçu
                    }
                    try {
                        SyncContext.sansJournal(() -> tx(false).execute(s ->
                                applicateur.appliquer(c.entite(), c.cle(), c.operation(), c.instantane(), false)));
                        journal.retenirVersion(c.entite(), c.cle(), c.version());
                        recus++;
                    } catch (RuntimeException e) {
                        derniereRaison = e.getMessage();
                        echecs.add(c);
                    }
                }
                if (echecs.size() == restants.size()) {
                    restants = echecs;
                    break;
                }
                restants = echecs;
            }
            if (!restants.isEmpty()) {
                long premier = restants.stream().mapToLong(ChangementRecu::version).min().orElse(r.sur() + 1);
                journal.retenirCurseur(Math.max(curseur, Math.min(r.sur(), premier - 1)));
                return new int[]{recus, restants.size()};
            }
            journal.retenirCurseur(r.sur());
            if (!r.encore()) break;
            curseur = r.suivant();
        }
        return new int[]{recus, 0};
    }

    // ------------------------------------------------------------------ HTTP

    /** Essai de connexion avec des réglages pas encore enregistrés. */
    public String tester(String url, String cle) {
        try {
            Map<?, ?> r = appeler(url, cle, "GET", "/api/sync/serveur/ping", null, Map.class);
            return "Connexion réussie au serveur central (" + r.get("postes") + " poste(s) enregistré(s))";
        } catch (HorsLigne e) {
            throw new IllegalStateException("Serveur injoignable : " + e.getMessage());
        }
    }

    /** Historique des conflits, tenu par le serveur central. */
    public List<?> conflitsDuServeur() {
        if (!props.estPoste()) return List.of();
        return appeler("GET", "/api/sync/serveur/conflits", null, List.class);
    }

    private <T> T appeler(String methode, String chemin, Object corps, Class<T> type) {
        return appeler(props.getServeurUrl(), props.getCle(), methode, chemin, corps, type);
    }

    private <T> T appeler(String url, String cle, String methode, String chemin, Object corps, Class<T> type) {
        String base = url.replaceAll("/+$", "");
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + chemin))
                    .timeout(Duration.ofSeconds(120))
                    .header("X-Sync-Cle", cle == null ? "" : cle)
                    .header("Accept", "application/json");
            if ("POST".equals(methode)) {
                b.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corps)));
            } else {
                b.GET();
            }
            HttpResponse<String> rep = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (rep.statusCode() == 401 || rep.statusCode() == 403) {
                throw new IllegalStateException("Clé de synchronisation refusée par le serveur");
            }
            if (rep.statusCode() == 404) {
                throw new IllegalStateException("Cette adresse n'est pas un serveur central NANYA");
            }
            if (rep.statusCode() >= 500) {
                throw new HorsLigne("le serveur répond " + rep.statusCode(), null);
            }
            if (rep.statusCode() >= 300) {
                throw new IllegalStateException("Réponse inattendue du serveur (" + rep.statusCode() + ")");
            }
            return json.readValue(rep.body(), type);
        } catch (IOException e) {
            throw new HorsLigne(e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage()), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HorsLigne("interrompu", e);
        }
    }

    private TransactionTemplate tx(boolean lecture) {
        TransactionTemplate t = new TransactionTemplate(txManager);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        t.setReadOnly(lecture);
        return t;
    }
}
