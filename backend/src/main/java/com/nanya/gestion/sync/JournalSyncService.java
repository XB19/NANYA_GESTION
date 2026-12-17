package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/** Lecture du journal des changements locaux (envoi au serveur central : étape suivante). */
@Service
@RequiredArgsConstructor
public class JournalSyncService {

    private final JdbcTemplate jdbc;
    private final PosteLocalService postes;

    public record Changement(long id, String entite, String cle, String operation, Instant horodatage) {
    }

    public record Etat(PosteLocalService.Poste poste, long changementsEnAttente, Instant dernierChangement) {
    }

    @Transactional(readOnly = true)
    public List<Changement> enAttente(int limite) {
        return jdbc.query("select id, entite, cle, operation, horodatage from journal_sync where transmis = false "
                        + "order by id limit ?",
                (rs, i) -> new Changement(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class).toInstant()), limite);
    }

    @Transactional
    public Etat etat() {
        Long n = jdbc.queryForObject("select count(*) from journal_sync where transmis = false", Long.class);
        OffsetDateTime dernier = jdbc.queryForObject("select max(horodatage) from journal_sync", OffsetDateTime.class);
        return new Etat(postes.poste(), n == null ? 0 : n, dernier == null ? null : dernier.toInstant());
    }
}
