package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/** Journal des changements locaux, versions connues du serveur et état de la synchronisation. */
@Service
@RequiredArgsConstructor
public class JournalSyncService {

    private final JdbcTemplate jdbc;
    private final PosteLocalService postes;
    private final EntitesSync entites;
    private final SyncProperties props;

    public record Changement(long id, String entite, String cle, String operation, Instant horodatage) {
    }

    public record Etat(SyncProperties.Role role, PosteLocalService.Poste poste, String serveurUrl,
                       long changementsEnAttente, Instant dernierChangement, Instant derniereSynchro,
                       Instant dernierContact, String dernierErreur, long conflitsAVerifier, long fichiersEnAttente) {
    }

    @Transactional(readOnly = true)
    public List<Changement> enAttente(int limite) {
        return jdbc.query("select id, entite, cle, operation, coalesce(date_modif, horodatage) from journal_sync "
                        + "where transmis = false and origine is null order by id limit ?",
                (rs, i) -> new Changement(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class).toInstant()), limite);
    }

    @Transactional
    public void marquerTransmis(List<Long> ids) {
        for (Long id : ids) {
            jdbc.update("update journal_sync set transmis = true where id = ?", id);
        }
    }

    @Transactional(readOnly = true)
    public boolean aDesChangementsEnAttente(String entite, String cle) {
        Long n = jdbc.queryForObject("select count(*) from journal_sync where transmis = false and origine is null "
                + "and entite = ? and cle = ?", Long.class, entite, cle);
        return n != null && n > 0;
    }

    @Transactional(readOnly = true)
    public long versionConnue(String entite, String cle) {
        List<Long> l = jdbc.queryForList("select version from sync_base where entite = ? and cle = ?", Long.class,
                entite, cle);
        return l.isEmpty() ? 0 : l.get(0);
    }

    @Transactional
    public void retenirVersion(String entite, String cle, long version) {
        int n = jdbc.update("update sync_base set version = ? where entite = ? and cle = ? and version < ?",
                version, entite, cle, version);
        if (n == 0 && versionConnue(entite, cle) == 0) {
            jdbc.update("insert into sync_base (entite, cle, version) values (?, ?, ?)", entite, cle, version);
        }
    }

    /**
     * Première synchronisation : tout ce qui existait avant le journal y est noté comme « créé », dans l'ordre
     * des dépendances, pour être envoyé (sur un poste) ou redistribué (sur le serveur).
     */
    @Transactional
    public int journaliserExistant() {
        postes.poste();
        Boolean fait = jdbc.queryForObject("select initialise from poste_local where id = 1", Boolean.class);
        if (Boolean.TRUE.equals(fait)) {
            return 0;
        }
        Timestamp t = Timestamp.from(Instant.now());
        int n = 0;
        for (Class<?> c : EntitesSync.ORDRE) {
            String table = entites.table(c);
            String colonne = c == com.nanya.gestion.parametre.Parametre.class ? "cle" : "cast(uuid as varchar(36))";
            n += jdbc.update("insert into journal_sync (entite, cle, operation, horodatage, transmis, date_modif) "
                    + "select ?, " + colonne + ", 'I', ?, false, ? from " + table + " order by 2", c.getSimpleName(), t, t);
        }
        jdbc.update("update poste_local set initialise = true where id = 1");
        return n;
    }

    @Transactional
    public void noterSynchro(boolean reussie, String erreur) {
        Timestamp t = Timestamp.from(Instant.now());
        if (reussie) {
            jdbc.update("update poste_local set derniere_synchro = ?, dernier_contact = ?, dernier_erreur = ? where id = 1",
                    t, t, erreur);
        } else {
            jdbc.update("update poste_local set dernier_erreur = ? where id = 1", erreur);
        }
    }

    @Transactional(readOnly = true)
    public long curseur() {
        Long c = jdbc.queryForObject("select curseur from poste_local where id = 1", Long.class);
        return c == null ? 0 : c;
    }

    @Transactional
    public void retenirCurseur(long c) {
        jdbc.update("update poste_local set curseur = ? where id = 1", c);
    }

    @Transactional
    public void retenirNumero(int numero) {
        jdbc.update("update poste_local set numero = ? where id = 1", numero);
    }

    @Transactional
    public Etat etat() {
        PosteLocalService.Poste p = postes.poste();
        Long n = jdbc.queryForObject("select count(*) from journal_sync where transmis = false and origine is null",
                Long.class);
        OffsetDateTime dernier = jdbc.queryForObject("select max(horodatage) from journal_sync", OffsetDateTime.class);
        Object[] l = jdbc.queryForObject("select derniere_synchro, dernier_contact, dernier_erreur from poste_local where id = 1",
                (rs, i) -> new Object[]{rs.getObject(1, OffsetDateTime.class), rs.getObject(2, OffsetDateTime.class),
                        rs.getString(3)});
        Long conflits = jdbc.queryForObject("select count(*) from sync_conflit where resolu = false", Long.class);
        Long fichiers = jdbc.queryForObject("select count(*) from justificatif where contenu_present = false "
                + "or (contenu_envoye = false and ?)", Long.class, props.estPoste());
        return new Etat(props.getRole(), p, props.getServeurUrl(), props.estServeur() ? 0 : (n == null ? 0 : n),
                dernier == null ? null : dernier.toInstant(), instant(l[0]), instant(l[1]), (String) l[2],
                conflits == null ? 0 : conflits, fichiers == null ? 0 : fichiers);
    }

    private static Instant instant(Object o) {
        return o == null ? null : ((OffsetDateTime) o).toInstant();
    }
}
