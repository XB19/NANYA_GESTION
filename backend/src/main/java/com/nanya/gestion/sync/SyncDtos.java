package com.nanya.gestion.sync;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Messages échangés entre un poste et le serveur central. */
public final class SyncDtos {

    private SyncDtos() {
    }

    public record Enregistrement(String posteUuid, String nom) {
    }

    public record PosteEnregistre(int numero) {
    }

    /** Un changement envoyé par un poste : l'état actuel de l'enregistrement (null pour une suppression). */
    public record ChangementEnvoye(String entite, String cle, String operation, Instant horodatage, long versionBase,
                                   Map<String, Object> instantane) {
    }

    public record Envoi(String posteUuid, List<ChangementEnvoye> changements) {
    }

    public enum Statut {
        /** Accepté. */
        APPLIQUE,
        /** Modifié aussi ailleurs, mais ce changement est le plus récent : il gagne, l'autre version est gardée. */
        CONFLIT_GAGNE,
        /** Modifié aussi ailleurs plus récemment : la version du serveur reste, celle-ci est gardée pour vérification. */
        CONFLIT_PERDU,
        /** Dépend d'un enregistrement pas encore reçu : à renvoyer plus tard. */
        ATTENTE,
        /** Refusé (numéro déjà utilisé…) : reste en attente sur le poste, message à vérifier. */
        ERREUR
    }

    public record ResultatEnvoi(String entite, String cle, Statut statut, long version, String uuidCanonique,
                                String message) {
    }

    public record ResultatsEnvoi(List<ResultatEnvoi> resultats) {
    }

    /** Un changement à appliquer sur le poste : l'état actuel sur le serveur (null = supprimé). */
    public record ChangementRecu(String entite, String cle, String operation, long version,
                                 Map<String, Object> instantane) {
    }

    /**
     * @param suivant curseur pour demander la suite tout de suite (lot plein)
     * @param sur     curseur à retenir : tout ce qui est avant est définitivement reçu (marge pour les
     *                enregistrements encore en cours d'écriture sur le serveur)
     */
    public record Reception(List<ChangementRecu> changements, long suivant, long sur, boolean encore) {
    }
}
