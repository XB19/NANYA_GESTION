package com.nanya.gestion.security;

/**
 * Rôles définis dans le cahier "Proposition NANYA" :
 * - Saisie : caissière, transport, comptable
 * - Supervision (lecture des chiffres finaux) : DAF, responsable opération, gérant
 */
public enum Role {
    ADMIN("Administrateur", false),
    CAISSIERE("Caissière", false),
    LOGISTICIEN("Transport", false), // ex « Logisticien » (code conservé pour les comptes existants)
    COMPTABLE("Comptable", false),
    DAF("DAF", true),
    RESP_OPERATION("Responsable opération", true),
    GERANT("Gérant", true);

    private final String libelle;
    private final boolean superviseur;

    Role(String libelle, boolean superviseur) {
        this.libelle = libelle;
        this.superviseur = superviseur;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean isSuperviseur() {
        return superviseur;
    }
}
