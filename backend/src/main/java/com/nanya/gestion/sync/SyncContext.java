package com.nanya.gestion.sync;

import java.util.function.Supplier;

/**
 * Contexte du fil courant pour la synchronisation. Quand le poste applique des changements reçus du
 * serveur central, ils ne doivent pas être notés comme changements locaux à renvoyer (sinon ils feraient
 * l'aller-retour indéfiniment).
 */
public final class SyncContext {

    private static final ThreadLocal<Boolean> SANS_JOURNAL = ThreadLocal.withInitial(() -> false);

    private SyncContext() {
    }

    public static boolean journalActif() {
        return !SANS_JOURNAL.get();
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
