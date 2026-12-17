package com.nanya.gestion.sync;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nanya.gestion.parametre.Parametre;
import com.nanya.gestion.sync.SyncDtos.ChangementEnvoye;
import com.nanya.gestion.sync.SyncDtos.ChangementRecu;
import com.nanya.gestion.sync.SyncDtos.Reception;
import com.nanya.gestion.sync.SyncDtos.ResultatEnvoi;
import com.nanya.gestion.sync.SyncDtos.Statut;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Le serveur central : il reçoit les changements des postes, tranche les conflits et redistribue.
 * <p>Version d'un enregistrement = n° de la dernière ligne du journal du serveur qui le concerne. Un poste
 * envoie la version qu'il connaissait ; si l'enregistrement a changé depuis sur le serveur à cause d'un autre
 * poste, il y a conflit : le changement le plus récent gagne, l'autre version est rangée dans
 * {@code sync_conflit} pour qu'un responsable la vérifie. Rien n'est perdu.</p>
 */
@Service
@RequiredArgsConstructor
public class SyncServeurService {

    private static final Logger log = LoggerFactory.getLogger(SyncServeurService.class);
    /** Les lignes plus récentes peuvent encore être en cours d'écriture : elles seront relues au passage suivant. */
    static final Duration MARGE = Duration.ofSeconds(10);
    static final String ORIGINE_SERVEUR = "SERVEUR";

    private final JdbcTemplate jdbc;
    private final SyncApplicateur applicateur;
    private final SnapshotCodec codec;
    private final EntitesSync entites;
    private final ObjectMapper json;
    private final PlatformTransactionManager txManager;

    @PersistenceContext
    private EntityManager em;

    private record Derniere(long id, String origine, Instant horodatage) {
    }

    // ------------------------------------------------------------------ postes

    public synchronized int enregistrer(String posteUuid, String nom) {
        return tx().execute(s -> {
            List<Integer> l = jdbc.queryForList("select numero from sync_poste_distant where poste_uuid = ?",
                    Integer.class, UUID.fromString(posteUuid));
            if (!l.isEmpty()) {
                jdbc.update("update sync_poste_distant set nom = ?, dernier_contact = ? where poste_uuid = ?",
                        nom, maintenant(), UUID.fromString(posteUuid));
                return l.get(0);
            }
            Integer max = jdbc.queryForObject("select coalesce(max(numero), 0) from sync_poste_distant", Integer.class);
            int numero = (max == null ? 0 : max) + 1;
            jdbc.update("insert into sync_poste_distant (poste_uuid, nom, numero, enregistre_le, dernier_contact) "
                    + "values (?, ?, ?, ?, ?)", UUID.fromString(posteUuid), nom, numero, maintenant(), maintenant());
            log.info("Nouveau poste enregistré : {} (n° {})", nom, numero);
            return numero;
        });
    }

    // ------------------------------------------------------------------ réception des envois d'un poste

    /** Traité un poste à la fois : l'ordre des versions reste simple à raisonner. */
    public synchronized List<ResultatEnvoi> recevoir(String poste, List<ChangementEnvoye> changements) {
        jdbc.update("update sync_poste_distant set dernier_contact = ? where poste_uuid = ?", maintenant(),
                UUID.fromString(poste));
        List<ResultatEnvoi> res = new ArrayList<>();
        for (ChangementEnvoye c : changements) {
            res.add(traiter(poste, c));
        }
        return res;
    }

    private ResultatEnvoi traiter(String poste, ChangementEnvoye c) {
        if (!entites.connue(c.entite())) {
            return new ResultatEnvoi(c.entite(), c.cle(), Statut.ERREUR, 0, c.cle(), "Type inconnu du serveur");
        }
        try {
            Derniere d = derniere(c.entite(), c.cle());
            boolean conflit = d != null && d.id() > c.versionBase() && !poste.equals(d.origine());
            if (conflit && !c.horodatage().isAfter(d.horodatage())) {
                // L'autre version est plus récente : elle reste, celle du poste est mise de côté.
                Map<String, Object> actuel = instantaneActuel(c.entite(), c.cle());
                conflit(c.entite(), c.cle(), d.origine(), actuel, poste, c.instantane(),
                        "Modifié ailleurs plus récemment");
                long v = renvoyerEtatServeur(c.entite(), c.cle(), actuel == null ? "D" : "U", d.horodatage());
                return new ResultatEnvoi(c.entite(), c.cle(), Statut.CONFLIT_PERDU, v, c.cle(), null);
            }
            Map<String, Object> avant = conflit ? instantaneActuel(c.entite(), c.cle()) : null;
            SyncApplicateur.Resultat r = SyncContext.depuis(poste, c.horodatage(), () -> tx().execute(s ->
                    applicateur.appliquer(c.entite(), c.cle(), c.operation(), c.instantane(), true)));
            if (conflit) {
                conflit(c.entite(), r.uuidCanonique(), poste, c.instantane(), d.origine(), avant,
                        "Modifié à deux endroits : la version la plus récente a été gardée");
            }
            long v = versionActuelle(c.entite(), r.uuidCanonique());
            return new ResultatEnvoi(c.entite(), c.cle(), conflit ? Statut.CONFLIT_GAGNE : Statut.APPLIQUE, v,
                    r.uuidCanonique(), null);
        } catch (SnapshotCodec.ReferenceManquante e) {
            return new ResultatEnvoi(c.entite(), c.cle(), Statut.ATTENTE, 0, c.cle(), e.getMessage());
        } catch (RuntimeException e) {
            if (!estContrainte(e)) {
                log.warn("Changement {} {} refusé : {}", c.entite(), c.cle(), e.toString());
                return new ResultatEnvoi(c.entite(), c.cle(), Statut.ERREUR, 0, c.cle(), e.getMessage());
            }
            if ("D".equals(c.operation())) {
                // Suppression impossible : l'enregistrement sert encore ailleurs. Il est renvoyé au poste.
                Map<String, Object> actuel = instantaneActuel(c.entite(), c.cle());
                conflit(c.entite(), c.cle(), ORIGINE_SERVEUR, actuel, poste, null,
                        "Suppression refusée : encore utilisé par d'autres enregistrements");
                long v = renvoyerEtatServeur(c.entite(), c.cle(), "U", Instant.now());
                return new ResultatEnvoi(c.entite(), c.cle(), Statut.CONFLIT_PERDU, v, c.cle(),
                        "Suppression refusée : encore utilisé ailleurs");
            }
            return new ResultatEnvoi(c.entite(), c.cle(), Statut.ERREUR, 0, c.cle(), messageContrainte(e));
        }
    }

    // ------------------------------------------------------------------ envoi aux postes

    public Reception envoyer(String poste, long curseur, int lot) {
        return tx().execute(s -> {
            List<Object[]> lignes = jdbc.query(
                    "select id, entite, cle, origine, horodatage from journal_sync where id > ? order by id limit ?",
                    (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getObject(5, OffsetDateTime.class).toInstant()}, curseur, lot);
            Instant limite = Instant.now().minus(MARGE);
            long sur = curseur;
            boolean recentVu = false;
            Map<String, Long> aEnvoyer = new LinkedHashMap<>();
            for (Object[] l : lignes) {
                long id = (Long) l[0];
                if (!recentVu && ((Instant) l[4]).isBefore(limite)) {
                    sur = id;
                } else {
                    recentVu = true;
                }
                if (poste.equals(l[3])) {
                    continue; // ses propres changements : il les a déjà
                }
                String k = l[1] + "|" + l[2];
                aEnvoyer.remove(k);
                aEnvoyer.put(k, id);
            }
            List<ChangementRecu> changements = new ArrayList<>();
            for (Map.Entry<String, Long> e : aEnvoyer.entrySet()) {
                String[] k = e.getKey().split("\\|", 2);
                if (!entites.connue(k[0])) continue;
                Map<String, Object> m = instantaneActuel(k[0], k[1]);
                changements.add(new ChangementRecu(k[0], k[1], m == null ? "D" : "U", e.getValue(), m));
            }
            long suivant = lignes.isEmpty() ? curseur : (Long) lignes.get(lignes.size() - 1)[0];
            return new Reception(changements, suivant, sur, lignes.size() >= lot);
        });
    }

    // ------------------------------------------------------------------ outils

    private Derniere derniere(String entite, String cle) {
        List<Derniere> l = jdbc.query("select id, origine, coalesce(date_modif, horodatage) from journal_sync "
                        + "where entite = ? and cle = ? order by id desc limit 1",
                (rs, i) -> new Derniere(rs.getLong(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class).toInstant()),
                entite, cle);
        return l.isEmpty() ? null : l.get(0);
    }

    private long versionActuelle(String entite, String cle) {
        Long v = jdbc.queryForObject("select coalesce(max(id), 0) from journal_sync where entite = ? and cle = ?",
                Long.class, entite, cle);
        return v == null ? 0 : v;
    }

    /** Note l'état du serveur comme un changement à redistribuer, pour que le poste perdant le récupère. */
    private long renvoyerEtatServeur(String entite, String cle, String operation, Instant dateModif) {
        jdbc.update("insert into journal_sync (entite, cle, operation, horodatage, transmis, origine, date_modif) "
                + "values (?, ?, ?, ?, false, ?, ?)", entite, cle, operation, maintenant(), ORIGINE_SERVEUR,
                Timestamp.from(dateModif));
        return versionActuelle(entite, cle);
    }

    Map<String, Object> instantaneActuel(String entite, String cle) {
        return tx().execute(s -> {
            Class<?> type = entites.classe(entite);
            Object o = type == Parametre.class ? em.find(Parametre.class, cle) : codec.trouver(type, UUID.fromString(cle));
            return o == null ? null : codec.versInstantane(o);
        });
    }

    private void conflit(String entite, String cle, String origineGagnante, Map<String, Object> gagnante,
                         String originePerdante, Map<String, Object> perdante, String motif) {
        jdbc.update("insert into sync_conflit (entite, cle, horodatage, origine_gagnante, origine_perdante, "
                        + "version_gagnante, version_perdante, motif, resolu) values (?, ?, ?, ?, ?, ?, ?, ?, false)",
                entite, cle, maintenant(), origineGagnante == null ? ORIGINE_SERVEUR : origineGagnante,
                originePerdante, versJson(gagnante), versJson(perdante), motif);
    }

    private String versJson(Map<String, Object> m) {
        try {
            return m == null ? null : json.writeValueAsString(m);
        } catch (Exception e) {
            return null;
        }
    }

    Map<String, Object> depuisJson(String s) {
        try {
            return s == null ? null : json.readValue(s, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return null;
        }
    }

    /** Violation d'une contrainte de la base (clé étrangère, numéro unique…), quelle que soit l'enveloppe. */
    static boolean estContrainte(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof DataIntegrityViolationException
                    || t instanceof org.hibernate.exception.ConstraintViolationException
                    || t instanceof java.sql.SQLIntegrityConstraintViolationException) {
                return true;
            }
            if (t.getCause() == t) break;
        }
        return false;
    }

    private static String messageContrainte(Throwable e) {
        Throwable racine = e;
        while (racine.getCause() != null && racine.getCause() != racine) racine = racine.getCause();
        String m = String.valueOf(racine.getMessage()).toLowerCase();
        if (m.contains("unique") || m.contains("duplicate") || m.contains("23505")) {
            return "Numéro déjà utilisé par un autre enregistrement";
        }
        return "Refusé par la base : " + racine.getMessage();
    }

    private TransactionTemplate tx() {
        TransactionTemplate t = new TransactionTemplate(txManager);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return t;
    }

    private static Timestamp maintenant() {
        return Timestamp.from(Instant.now());
    }
}
