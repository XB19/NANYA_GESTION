package com.nanya.gestion.compta.sage;

import com.nanya.gestion.compta.sage.SageDtos.Analyse;
import com.nanya.gestion.compta.sage.SageDtos.ImportDto;
import com.nanya.gestion.compta.sage.SageDtos.Options;
import com.nanya.gestion.security.Perms;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Import de rapports Sage : fichier (partie « fichier ») + choix de l'utilisateur (partie JSON « options »). */
@RestController
@RequestMapping("/api/compta/import-sage")
@RequiredArgsConstructor
public class SageImportController {

    private final SageImportService service;

    @PostMapping(value = "/analyse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Perms.COMPTA)
    public Analyse analyser(@RequestPart("fichier") MultipartFile fichier,
                            @RequestPart(value = "options", required = false) Options options) {
        return service.analyser(fichier, options);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Perms.COMPTA)
    public ImportDto importer(@RequestPart("fichier") MultipartFile fichier,
                              @RequestPart(value = "options", required = false) Options options) {
        return service.importer(fichier, options);
    }

    @GetMapping
    @PreAuthorize(Perms.COMPTA_LECTURE)
    public List<ImportDto> historique() {
        return service.historique();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(Perms.COMPTA)
    public void annuler(@PathVariable Long id) {
        service.annuler(id);
    }
}
