package com.nanya.gestion.sync;

import com.nanya.gestion.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Réglages de connexion d'un poste au serveur central, enregistrés dans la base locale. Ils priment sur le
 * fichier de configuration, sauf sur le serveur central lui-même (réglé à l'installation sur le VPS).
 */
@Service
@RequiredArgsConstructor
public class SyncReglagesService {

    private static final Logger log = LoggerFactory.getLogger(SyncReglagesService.class);

    private final JdbcTemplate jdbc;
    private final SyncProperties props;
    private final PosteLocalService postes;

    /** @param cleDefinie la clé n'est jamais renvoyée, on indique seulement si elle est renseignée */
    public record Reglages(SyncProperties.Role role, String serveurUrl, boolean cleDefinie, boolean modifiable) {
    }

    public record Modification(SyncProperties.Role role, String serveurUrl, String cle) {
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(0)
    public void charger() {
        if (props.estServeur()) {
            return;
        }
        postes.poste();
        List<String[]> l = jdbc.query("select role, serveur_url, cle_sync from poste_local where id = 1",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)});
        if (l.isEmpty() || l.get(0)[0] == null) {
            return;
        }
        String[] r = l.get(0);
        props.setRole(SyncProperties.Role.valueOf(r[0]));
        props.setServeurUrl(r[1]);
        if (r[2] != null) props.setCle(r[2]);
        log.info("Synchronisation : {}{}", props.getRole(), props.estPoste() ? " avec " + props.getServeurUrl() : "");
    }

    public Reglages reglages() {
        return new Reglages(props.getRole(), props.getServeurUrl(), props.getCle() != null && !props.getCle().isBlank(),
                !props.estServeur());
    }

    @Transactional
    public Reglages modifier(Modification m) {
        if (props.estServeur()) {
            throw ApiException.badRequest("Le serveur central se règle à l'installation, pas depuis l'application");
        }
        SyncProperties.Role role = m.role() == null ? SyncProperties.Role.AUTONOME : m.role();
        if (role == SyncProperties.Role.SERVEUR) {
            throw ApiException.badRequest("Un poste ne peut pas devenir serveur central depuis l'application");
        }
        String url = m.serveurUrl() == null ? null : m.serveurUrl().trim().replaceAll("/+$", "");
        String cle = m.cle() == null || m.cle().isBlank() ? props.getCle() : m.cle().trim();
        if (role == SyncProperties.Role.POSTE) {
            if (url == null || !url.matches("(?i)https?://[^\\s/]+(/.*)?")) {
                throw ApiException.badRequest("Adresse du serveur invalide (exemple : https://gestion.nanya.tg)");
            }
            if (cle == null || cle.length() < 16) {
                throw ApiException.badRequest("La clé de synchronisation doit faire au moins 16 caractères");
            }
        }
        // Changement de serveur : tout est renvoyé au nouveau serveur, comme pour une première connexion.
        String ancienne = props.getServeurUrl();
        if (role == SyncProperties.Role.POSTE && ancienne != null && !Objects.equals(ancienne, url)) {
            jdbc.update("update poste_local set numero = null, curseur = 0, initialise = false where id = 1");
            jdbc.update("delete from sync_base");
        }
        jdbc.update("update poste_local set role = ?, serveur_url = ?, cle_sync = ? where id = 1", role.name(), url, cle);
        props.setRole(role);
        props.setServeurUrl(url);
        props.setCle(cle);
        return reglages();
    }
}
