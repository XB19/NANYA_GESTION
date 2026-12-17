package com.nanya.gestion.sync;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.parametre.Parametre;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Applique dans cette base un changement venu d'ailleurs (d'un poste sur le serveur, du serveur sur un poste).
 * Les données sont recopiées telles quelles, sans repasser par les règles de gestion : l'écriture comptable
 * ou le mouvement de caisse liés arrivent eux-mêmes comme des changements, il ne faut pas les recréer.
 * À appeler dans une transaction.
 */
@Component
@RequiredArgsConstructor
public class SyncApplicateur {

    private final EntitesSync entites;
    private final SnapshotCodec codec;
    private final JdbcTemplate jdbc;

    @PersistenceContext
    private EntityManager em;

    /**
     * @param uuidCanonique uuid sous lequel l'enregistrement existe désormais dans cette base (différent de
     *                      la clé reçue quand il a été rattaché à un enregistrement de même numéro métier)
     */
    public record Resultat(String cle, String uuidCanonique) {
    }

    /**
     * @param garderUuidLocal sur le serveur (vrai) l'uuid déjà connu fait foi lors d'un rattachement par numéro
     *                        métier ; sur un poste (faux), le poste adopte l'uuid du serveur.
     */
    public Resultat appliquer(String entite, String cle, String operation, Map<String, Object> instantane,
                              boolean garderUuidLocal) {
        Class<?> type = entites.classe(entite);
        if (type == Parametre.class) {
            return appliquerParametre(cle, operation, instantane);
        }
        UUID uuid = UUID.fromString(cle);
        Object existant = codec.trouver(type, uuid);

        if ("D".equals(operation)) {
            if (existant != null) {
                em.remove(existant);
                em.flush();
            }
            return new Resultat(cle, cle);
        }

        String canonique = cle;
        if (existant == null && instantane != null) {
            Object homonyme = parCleNaturelle(type, instantane);
            if (homonyme != null) {
                BaseEntity h = (BaseEntity) homonyme;
                if (garderUuidLocal) {
                    canonique = h.getUuid().toString();
                } else {
                    changerUuid(type, h, uuid);
                    em.detach(homonyme);
                    homonyme = em.find(type, h.getId());
                }
                existant = homonyme;
            }
        }

        Object cible = existant;
        if (cible == null) {
            cible = SnapshotCodec.nouvelle(type);
            ((BaseEntity) cible).setUuid(uuid);
            if (cible instanceof com.nanya.gestion.justificatif.Justificatif j) {
                // Reçu saisi ailleurs : le fichier arrivera à part ; il n'est pas à renvoyer d'ici.
                j.setContenuPresent(false);
                j.setContenuEnvoye(true);
            }
        }
        codec.appliquer(instantane, cible);
        if (existant == null) {
            em.persist(cible);
        }
        em.flush();
        restaurerAudit(type, UUID.fromString(canonique), instantane);
        return new Resultat(cle, canonique);
    }

    private Resultat appliquerParametre(String cle, String operation, Map<String, Object> m) {
        Parametre p = em.find(Parametre.class, cle);
        if ("D".equals(operation)) {
            if (p != null) em.remove(p);
        } else if (p == null) {
            em.persist(new Parametre(cle, (String) m.get("valeur")));
        } else {
            p.setValeur((String) m.get("valeur"));
        }
        em.flush();
        return new Resultat(cle, cle);
    }

    private Object parCleNaturelle(Class<?> type, Map<String, Object> m) {
        String champ = EntitesSync.CLE_NATURELLE.get(type);
        if (champ == null || m.get(champ) == null) {
            return null;
        }
        List<?> l = em.createQuery("select e from " + type.getSimpleName() + " e where e." + champ + " = :v")
                .setParameter("v", m.get(champ)).getResultList();
        return l.isEmpty() ? null : l.get(0);
    }

    /** Le poste adopte l'uuid du serveur ; son journal et ses versions suivent. */
    private void changerUuid(Class<?> type, BaseEntity e, UUID nouveau) {
        String ancien = e.getUuid().toString();
        em.flush();
        jdbc.update("update " + entites.table(type) + " set uuid = ? where id = ?", nouveau, e.getId());
        jdbc.update("update journal_sync set cle = ? where entite = ? and cle = ?", nouveau.toString(),
                type.getSimpleName(), ancien);
        jdbc.update("delete from sync_base where entite = ? and cle = ?", type.getSimpleName(), ancien);
    }

    /** Garde la date et l'auteur d'origine (l'audit automatique les aurait remplacés par « maintenant »). */
    private void restaurerAudit(Class<?> type, UUID uuid, Map<String, Object> m) {
        if (m == null) return;
        jdbc.update("update " + entites.table(type) + " set created_at = ?, created_by = ?, updated_at = ?, updated_by = ? "
                        + "where uuid = ?",
                horodatage(m.get("createdAt")), m.get("createdBy"), horodatage(m.get("updatedAt")), m.get("updatedBy"),
                uuid);
    }

    private static Timestamp horodatage(Object v) {
        return v == null ? null : Timestamp.from(Instant.parse(v.toString()));
    }
}
