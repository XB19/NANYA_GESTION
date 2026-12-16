package com.nanya.gestion.vente;

import com.nanya.gestion.common.Periode;
import com.nanya.gestion.security.Perms;
import com.nanya.gestion.vente.VenteDtos.ChargementDto;
import com.nanya.gestion.vente.VenteDtos.ChargementRequest;
import com.nanya.gestion.vente.VenteDtos.CommandeDto;
import com.nanya.gestion.vente.VenteDtos.CommandeRequest;
import com.nanya.gestion.vente.VenteDtos.EnlevementDto;
import com.nanya.gestion.vente.VenteDtos.EnlevementRequest;
import com.nanya.gestion.vente.VenteDtos.SituationVente;
import com.nanya.gestion.vente.VenteDtos.VersementDto;
import com.nanya.gestion.vente.VenteDtos.VersementRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/ventes")
@RequiredArgsConstructor
public class VenteController {

    private final VenteService service;
    private final TamponService tampon;

    private static Periode periode(String mois, LocalDate debut, LocalDate fin, boolean tout) {
        return tout ? null : Periode.of(mois, debut, fin);
    }

    // ---------------------------------------------------------------- versements

    @GetMapping("/versements")
    public List<VersementDto> versements(@RequestParam(required = false) String mois,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                         @RequestParam(defaultValue = "false") boolean tout) {
        return tout ? service.tousVersements() : service.versements(Periode.of(mois, debut, fin));
    }

    @PostMapping("/versements")
    @PreAuthorize(Perms.VERSEMENT)
    public VersementDto createVersement(@Valid @RequestBody VersementRequest req) {
        return service.saveVersement(null, req);
    }

    @PutMapping("/versements/{id}")
    @PreAuthorize(Perms.VERSEMENT)
    public VersementDto updateVersement(@PathVariable Long id, @Valid @RequestBody VersementRequest req) {
        return service.saveVersement(id, req);
    }

    @DeleteMapping("/versements/{id}")
    @PreAuthorize(Perms.VERSEMENT)
    public void deleteVersement(@PathVariable Long id) {
        service.deleteVersement(id);
    }

    // ---------------------------------------------------------------- commandes

    @GetMapping("/commandes")
    public List<CommandeDto> commandes(@RequestParam(required = false) String mois,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                       @RequestParam(defaultValue = "false") boolean tout) {
        return service.commandes(periode(mois, debut, fin, tout));
    }

    @GetMapping("/commandes/prochain-numero")
    public java.util.Map<String, String> prochainNumero(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return java.util.Map.of("numero", service.prochainNumeroCommande(date));
    }

    @PostMapping("/commandes")
    @PreAuthorize(Perms.VENTE)
    public CommandeDto createCommande(@Valid @RequestBody CommandeRequest req) {
        return service.saveCommande(null, req);
    }

    @PutMapping("/commandes/{id}")
    @PreAuthorize(Perms.VENTE)
    public CommandeDto updateCommande(@PathVariable Long id, @Valid @RequestBody CommandeRequest req) {
        return service.saveCommande(id, req);
    }

    @DeleteMapping("/commandes/{id}")
    @PreAuthorize(Perms.VENTE)
    public void deleteCommande(@PathVariable Long id) {
        service.deleteCommande(id);
    }

    // ---------------------------------------------------------------- chargements

    @GetMapping("/chargements")
    public List<ChargementDto> chargements(@RequestParam(required = false) String mois,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                           @RequestParam(defaultValue = "false") boolean tout) {
        return service.chargements(periode(mois, debut, fin, tout));
    }

    @PostMapping("/chargements")
    @PreAuthorize(Perms.VENTE)
    public ChargementDto createChargement(@Valid @RequestBody ChargementRequest req) {
        return service.saveChargement(null, req);
    }

    @PutMapping("/chargements/{id}")
    @PreAuthorize(Perms.VENTE)
    public ChargementDto updateChargement(@PathVariable Long id, @Valid @RequestBody ChargementRequest req) {
        return service.saveChargement(id, req);
    }

    @DeleteMapping("/chargements/{id}")
    @PreAuthorize(Perms.VENTE)
    public void deleteChargement(@PathVariable Long id) {
        service.deleteChargement(id);
    }

    // ---------------------------------------------------------------- enlèvements

    @GetMapping("/enlevements")
    public List<EnlevementDto> enlevements(@RequestParam(required = false) String mois,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                           @RequestParam(defaultValue = "false") boolean tout) {
        return service.enlevements(periode(mois, debut, fin, tout));
    }

    @PostMapping("/enlevements")
    @PreAuthorize(Perms.VENTE)
    public EnlevementDto createEnlevement(@Valid @RequestBody EnlevementRequest req) {
        return service.saveEnlevement(null, req);
    }

    @PutMapping("/enlevements/{id}")
    @PreAuthorize(Perms.VENTE)
    public EnlevementDto updateEnlevement(@PathVariable Long id, @Valid @RequestBody EnlevementRequest req) {
        return service.saveEnlevement(id, req);
    }

    @DeleteMapping("/enlevements/{id}")
    @PreAuthorize(Perms.VENTE)
    public void deleteEnlevement(@PathVariable Long id) {
        service.deleteEnlevement(id);
    }

    // ---------------------------------------------------------------- solde tampon

    @GetMapping("/tampon")
    public TamponService.Tampon tampon(@RequestParam(required = false) String mois,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                       @RequestParam(required = false) Integer annee) {
        if (annee != null) {
            return tampon.tampon(new Periode(LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31)));
        }
        return tampon.tampon(Periode.of(mois, debut, fin));
    }

    @GetMapping("/prix-standard-applicable")
    public java.util.Map<String, Object> prixApplicable(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String region) {
        java.math.BigDecimal prix = tampon.prixApplicable(date == null ? LocalDate.now() : date, region);
        java.util.Map<String, Object> r = new java.util.HashMap<>();
        r.put("prixTonne", prix);
        return r;
    }

    // ---------------------------------------------------------------- situation

    @GetMapping("/situation")
    public SituationVente situation(@RequestParam(required = false) String mois,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                    @RequestParam(required = false) Integer annee) {
        if (annee != null) {
            return service.situation(new Periode(LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31)));
        }
        return service.situation(Periode.of(mois, debut, fin));
    }
}
