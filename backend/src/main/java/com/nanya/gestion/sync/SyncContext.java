package com.nanya.gestion.sync;

import java.util.function.Supplier;

/**
 * Contexte du fil courant pour la synchronisation. Quand le poste applique des changements reçus du
 * serveur central, ils ne doivent pas être notés comme changements locaux à renvoyer (sinon ils feraient
 * l'aller-retour indéfiniment).
 */
public final class SyncContext {

    private static final ThreadLocal<Boolean> SANS_JOURNAL = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<String> ORIGINE = new ThreadLocal<>();
    private static final ThreadLocal<java.time.Instant> DATE_MODIF = new ThreadLocal<>();

    private SyncContext() {
    }

    public static boolean journalActif() {
        return !SANS_JOURNAL.get();
    }

    /** Sur le serveur : poste d'où vient le changement en cours d'application (null = saisi sur le serveur). */
    public static String origine() {
        return ORIGINE.get();
    }

    /** Moment de saisie du changement en cours d'application (null = maintenant). */
    public static java.time.Instant dateModif() {
        return DATE_MODIF.get();
    }

    /** Exécute {@code action} en notant ses changements comme venus du poste {@code origine}, saisis à {@code date}. */
    public static <T> T depuis(String origine, java.time.Instant date, Supplier<T> action) {
        String avant = ORIGINE.get();
        java.time.Instant dAvant = DATE_MODIF.get();
        ORIGINE.set(origine);
        DATE_MODIF.set(date);
        try {
            return action.get();
        } finally {
            ORIGINE.set(avant);
            DATE_MODIF.set(dAvant);
        }
    }

    /** Exécute {@code action} sans noter ses changements dans le journal (changements venus d'ailleurs). */
    public static <T> T sansJournal(Supplier<T> action) {
        boolean avant = SANS_JOURNAL.get();
        SANS_JOURNAL.set(true);
        try {
            return action.get();
        } finally {
            SANS_JOURNAL.set(avant);
        }
    }
}
