package com.nanya.gestion.transport;

import com.nanya.gestion.common.Periode;
import com.nanya.gestion.security.Perms;
import com.nanya.gestion.transport.TransportDtos.DepenseDto;
import com.nanya.gestion.transport.TransportDtos.DepenseRequest;
import com.nanya.gestion.transport.TransportDtos.IncidentDto;
import com.nanya.gestion.transport.TransportDtos.IncidentRequest;
import com.nanya.gestion.transport.TransportDtos.SituationTransport;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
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
@RequestMapping("/api/transport")
@RequiredArgsConstructor
public class TransportController {

    private final TransportService service;

    // ---------------------------------------------------------------- voyages

    @GetMapping("/voyages")
    public List<VoyageDto> voyages(@RequestParam(required = false) String mois,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                   @RequestParam(required = false) Voyage.Type type,
                                   @RequestParam(required = false) Long camionId) {
        return service.voyages(Periode.of(mois, debut, fin), type, camionId);
    }

    @GetMapping("/voyages/{id}")
    public VoyageDto voyage(@PathVariable Long id) {
        return service.voyage(id);
    }

    @PostMapping("/voyages")
    @PreAuthorize(Perms.TRANSPORT)
    public VoyageDto createVoyage(@Valid @RequestBody VoyageRequest req) {
        return service.saveVoyage(null, req);
    }

    @PutMapping("/voyages/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public VoyageDto updateVoyage(@PathVariable Long id, @Valid @RequestBody VoyageRequest req) {
        return service.saveVoyage(id, req);
    }

    @DeleteMapping("/voyages/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public void deleteVoyage(@PathVariable Long id) {
        service.deleteVoyage(id);
    }

    // ---------------------------------------------------------------- incidents

    @GetMapping("/incidents")
    public List<IncidentDto> incidents(@RequestParam(required = false) String mois,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.incidents(Periode.of(mois, debut, fin));
    }

    @PostMapping("/incidents")
    @PreAuthorize(Perms.TRANSPORT)
    public IncidentDto createIncident(@Valid @RequestBody IncidentRequest req) {
        return service.saveIncident(null, req);
    }

    @PutMapping("/incidents/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public IncidentDto updateIncident(@PathVariable Long id, @Valid @RequestBody IncidentRequest req) {
        return service.saveIncident(id, req);
    }

    @DeleteMapping("/incidents/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public void deleteIncident(@PathVariable Long id) {
        service.deleteIncident(id);
    }

    // ---------------------------------------------------------------- dépenses camion

    @GetMapping("/depenses")
    public List<DepenseDto> depenses(@RequestParam(required = false) String mois,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.depenses(Periode.of(mois, debut, fin));
    }

    @PostMapping("/depenses")
    @PreAuthorize(Perms.TRANSPORT)
    public DepenseDto createDepense(@Valid @RequestBody DepenseRequest req) {
        return service.saveDepense(null, req);
    }

    @PutMapping("/depenses/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public DepenseDto updateDepense(@PathVariable Long id, @Valid @RequestBody DepenseRequest req) {
        return service.saveDepense(id, req);
    }

    @DeleteMapping("/depenses/{id}")
    @PreAuthorize(Perms.TRANSPORT)
    public void deleteDepense(@PathVariable Long id) {
        service.deleteDepense(id);
    }

    // ---------------------------------------------------------------- situation

    @GetMapping("/situation")
    public SituationTransport situation(@RequestParam(required = false) String mois,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                                        @RequestParam(required = false) Integer annee) {
        if (annee != null) {
            return service.situation(new Periode(LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31)));
        }
        return service.situation(Periode.of(mois, debut, fin));
    }
}
