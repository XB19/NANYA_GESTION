package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

    private final JournalSyncService journal;
    private final SyncClientService client;

    /** Identité du poste et nombre de changements pas encore envoyés au serveur central. */
    @GetMapping("/etat")
    public JournalSyncService.Etat etat() {
        return journal.etat();
    }

    /** Synchroniser tout de suite (bouton « Synchroniser » sur le poste). */
    @PostMapping("/maintenant")
    public SyncClientService.Bilan maintenant() {
        return client.synchroniser();
    }
}
