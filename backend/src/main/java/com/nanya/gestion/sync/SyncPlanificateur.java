package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Synchronisation automatique en arrière-plan (poste) et préparation du journal (serveur). */
@Component
@RequiredArgsConstructor
public class SyncPlanificateur {

    private final SyncProperties props;
    private final SyncClientService client;
    private final JournalSyncService journal;

    @EventListener(ApplicationReadyEvent.class)
    public void demarrage() {
        if (props.estServeur()) {
            // Les données présentes avant la mise en service (compte admin, plan comptable…) sont
            // redistribuables comme le reste.
            journal.journaliserExistant();
        }
    }

    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "${nanya.sync.intervalle:PT30S}")
    public void tourner() {
        if (props.estPoste() && props.isAutomatique()) {
            client.synchroniser();
        }
    }
}
