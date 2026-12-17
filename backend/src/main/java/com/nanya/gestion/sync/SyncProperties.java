package com.nanya.gestion.sync;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Réglages de la synchronisation ({@code nanya.sync.*}).
 * <ul>
 *   <li>AUTONOME (par défaut) : l'application fonctionne seule, comme avant. Le journal est quand même tenu.</li>
 *   <li>POSTE : installation locale qui se synchronise avec le serveur central dès que la connexion est là.</li>
 *   <li>SERVEUR : le serveur central (VPS), point de rencontre des postes.</li>
 * </ul>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "nanya.sync")
public class SyncProperties {

    public enum Role { AUTONOME, POSTE, SERVEUR }

    private Role role = Role.AUTONOME;

    /** Poste : adresse du serveur central, par exemple https://gestion.nanya.tg */
    private String serveurUrl;

    /** Clé partagée entre le serveur et ses postes (au moins 16 caractères). */
    private String cle;

    /** Poste : délai entre deux synchronisations. */
    private Duration intervalle = Duration.ofSeconds(30);

    /** Nombre de changements par envoi ou réception. */
    private int lot = 100;

    /** Poste : synchronisation automatique en arrière-plan (désactivée dans les tests). */
    private boolean automatique = true;

    public boolean estPoste() {
        return role == Role.POSTE && serveurUrl != null && !serveurUrl.isBlank();
    }

    public boolean estServeur() {
        return role == Role.SERVEUR;
    }
}
