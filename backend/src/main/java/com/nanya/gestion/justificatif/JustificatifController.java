package com.nanya.gestion.justificatif;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/justificatifs")
@RequiredArgsConstructor
public class JustificatifController {

    /** Toute personne qui saisit des charges, dépenses ou paiements dans l'un des modules. */
    private static final String SAISIE = "hasAnyRole('ADMIN','CAISSIERE','LOGISTICIEN','COMPTABLE')";

    private final JustificatifService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SAISIE)
    public JustificatifRef envoyer(@RequestParam("fichier") MultipartFile fichier) {
        return service.enregistrer(fichier);
    }

    @GetMapping("/{id}")
    public ResponseEntity<byte[]> lire(@PathVariable Long id) {
        Justificatif j = service.lire(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(j.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(j.getNom(), StandardCharsets.UTF_8).build().toString())
                .body(j.getContenu());
    }
}
