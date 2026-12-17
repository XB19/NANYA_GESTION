package com.nanya.gestion.sync;

import com.nanya.gestion.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Points d'entrée du serveur central, appelés par les postes (pas par les utilisateurs) : protégés par la clé
 * de synchronisation partagée, et seulement actifs sur une installation en rôle SERVEUR.
 */
@RestController
@RequestMapping("/api/sync/serveur")
@RequiredArgsConstructor
public class SyncServeurController {

    private final SyncProperties props;
    private final SyncServeurService serveur;
    private final ConflitService conflits;
    private final SyncFichiersService fichiers;

    /** Fichier d'un reçu envoyé par un poste (après sa fiche). 404 : fiche pas encore arrivée. */
    @org.springframework.web.bind.annotation.PutMapping(value = "/fichiers/{uuid}", consumes = "application/octet-stream")
    public org.springframework.http.ResponseEntity<Void> deposer(@RequestHeader(value = "X-Sync-Cle", required = false) String cle,
                                                                 @org.springframework.web.bind.annotation.PathVariable UUID uuid,
                                                                 @RequestBody byte[] contenu) {
        verifier(cle);
        if (contenu.length > com.nanya.gestion.justificatif.JustificatifService.TAILLE_MAX) {
            throw ApiException.badRequest("Fichier trop volumineux");
        }
        try {
            return fichiers.recevoirSurServeur(uuid, contenu) ? org.springframework.http.ResponseEntity.ok().build()
                    : org.springframework.http.ResponseEntity.notFound().build();
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest(e.getMessage());
        }
    }

    @GetMapping("/fichiers/{uuid}")
    public org.springframework.http.ResponseEntity<byte[]> fichier(@RequestHeader(value = "X-Sync-Cle", required = false) String cle,
                                                                   @org.springframework.web.bind.annotation.PathVariable UUID uuid) {
        verifier(cle);
        byte[] b = fichiers.lireSurServeur(uuid);
        return b == null ? org.springframework.http.ResponseEntity.notFound().build()
                : org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM).body(b);
    }
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @GetMapping("/ping")
    public java.util.Map<String, Object> ping(@RequestHeader(value = "X-Sync-Cle", required = false) String cle) {
        verifier(cle);
        Long n = jdbc.queryForObject("select count(*) from sync_poste_distant", Long.class);
        return java.util.Map.of("serveur", "NANYA Gestion", "postes", n == null ? 0 : n);
    }

    @GetMapping("/conflits")
    public java.util.List<ConflitService.Conflit> conflits(@RequestHeader(value = "X-Sync-Cle", required = false) String cle) {
        verifier(cle);
        return conflits.liste(200);
    }

    @PostMapping("/enregistrer")
    public SyncDtos.PosteEnregistre enregistrer(@RequestHeader(value = "X-Sync-Cle", required = false) String cle,
                                                @RequestBody SyncDtos.Enregistrement e) {
        verifier(cle);
        UUID.fromString(e.posteUuid());
        return new SyncDtos.PosteEnregistre(serveur.enregistrer(e.posteUuid(), e.nom()));
    }

    @PostMapping("/push")
    public SyncDtos.ResultatsEnvoi push(@RequestHeader(value = "X-Sync-Cle", required = false) String cle,
                                        @RequestBody SyncDtos.Envoi envoi) {
        verifier(cle);
        UUID.fromString(envoi.posteUuid());
        return new SyncDtos.ResultatsEnvoi(serveur.recevoir(envoi.posteUuid(), envoi.changements()));
    }

    @GetMapping("/pull")
    public SyncDtos.Reception pull(@RequestHeader(value = "X-Sync-Cle", required = false) String cle,
                                   @RequestParam String poste, @RequestParam(defaultValue = "0") long curseur,
                                   @RequestParam(defaultValue = "100") int lot) {
        verifier(cle);
        UUID.fromString(poste);
        return serveur.envoyer(poste, curseur, Math.max(1, Math.min(lot, 500)));
    }

    private void verifier(String cle) {
        if (!props.estServeur()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Ce serveur n'est pas un serveur central");
        }
        String attendue = props.getCle();
        if (attendue == null || attendue.length() < 16) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Clé de synchronisation non configurée sur le serveur");
        }
        if (cle == null || !MessageDigest.isEqual(attendue.getBytes(StandardCharsets.UTF_8), cle.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Clé de synchronisation invalide");
        }
    }
}
