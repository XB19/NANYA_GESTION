package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Identité de ce poste pour la synchronisation, créée au premier besoin. */
@Service
@RequiredArgsConstructor
public class PosteLocalService {

    private final JdbcTemplate jdbc;
    private final SyncProperties props;

    public record Poste(UUID uuid, String nom, Integer numero, String serveurUrl) {
    }

    @Transactional
    public Poste poste() {
        List<Poste> l = jdbc.query("select poste_uuid, nom, numero, serveur_url from poste_local where id = 1",
                (rs, i) -> new Poste(rs.getObject(1, UUID.class), rs.getString(2),
                        (Integer) rs.getObject(3), rs.getString(4)));
        if (!l.isEmpty()) {
            return l.get(0);
        }
        Poste p = new Poste(UUID.randomUUID(), nomMachine(), null, null);
        jdbc.update("insert into poste_local (id, poste_uuid, nom, numero, serveur_url, cree_le, curseur, initialise) "
                + "values (1, ?, ?, null, null, ?, 0, false)", p.uuid(), p.nom(), Timestamp.from(Instant.now()));
        return p;
    }

    /**
     * Tranche de numérotation de ce poste : deux postes qui créent des documents hors ligne le même mois ne
     * doivent pas produire le même numéro. 0 pour le serveur central (saisie en ligne) et pour une installation
     * autonome ; n pour le poste n° n attribué par le serveur.
     */
    @Transactional
    public int tranche() {
        if (!props.estPoste()) {
            return 0;
        }
        Integer n = poste().numero();
        return n == null ? 0 : n;
    }

    private static String nomMachine() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "Poste";
        }
    }
}
