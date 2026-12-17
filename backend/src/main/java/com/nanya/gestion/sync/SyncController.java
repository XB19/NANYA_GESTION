package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Synchronisation vue depuis l'application (voyant d'état, réglages et historique pour l'administrateur). */
@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

    private final JournalSyncService journal;
    private final SyncClientService client;
    private final SyncReglagesService reglages;
    private final ConflitService conflits;
    private final SyncProperties props;

    /** Identité du poste et nombre de changements pas encore envoyés au serveur central. */
    @GetMapping("/etat")
    public JournalSyncService.Etat etat() {
        return journal.etat();
    }

    /** Synchroniser tout de suite (bouton « Synchroniser maintenant » sur le poste). */
    @PostMapping("/maintenant")
    public SyncClientService.Bilan maintenant() {
        return client.synchroniser();
    }

    @GetMapping("/reglages")
    @PreAuthorize("hasRole('ADMIN')")
    public SyncReglagesService.Reglages reglages() {
        return reglages.reglages();
    }

    @PutMapping("/reglages")
    @PreAuthorize("hasRole('ADMIN')")
    public SyncReglagesService.Reglages modifier(@RequestBody SyncReglagesService.Modification m) {
        return reglages.modifier(m);
    }

    @PostMapping("/tester")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, String> tester(@RequestBody SyncReglagesService.Modification m) {
        String cle = m.cle() == null || m.cle().isBlank() ? props.getCle() : m.cle().trim();
        try {
            return Map.of("message", client.tester(m.serveurUrl() == null ? "" : m.serveurUrl().trim(), cle));
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw com.nanya.gestion.common.ApiException.badRequest(e.getMessage());
        }
    }

    /** Historique des conflits : sur le serveur central, ou demandé au serveur depuis un poste. */
    @GetMapping("/conflits")
    @PreAuthorize("hasRole('ADMIN')")
    public List<?> conflits() {
        if (props.estServeur()) {
            return conflits.liste(200);
        }
        try {
            return client.conflitsDuServeur();
        } catch (RuntimeException e) {
            throw com.nanya.gestion.common.ApiException.badRequest("Historique indisponible : " + e.getMessage());
        }
    }
}
