package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

    private final JournalSyncService journal;

    /** Identité du poste et nombre de changements pas encore envoyés au serveur central. */
    @GetMapping("/etat")
    public JournalSyncService.Etat etat() {
        return journal.etat();
    }
}
