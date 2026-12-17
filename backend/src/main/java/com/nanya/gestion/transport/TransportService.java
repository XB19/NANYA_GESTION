package com.nanya.gestion.transport;

import com.nanya.gestion.referentiel.TiersService;
import com.nanya.gestion.common.ApiException;
import com.nanya.gestion.common.Money;
import com.nanya.gestion.common.Periode;
import com.nanya.gestion.justificatif.JustificatifService;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.CamionRepository;
import com.nanya.gestion.rh.Employe;
import com.nanya.gestion.rh.EmployeRepository;
import com.nanya.gestion.transport.TransportDtos.CamionPerformance;
import com.nanya.gestion.transport.TransportDtos.ChargeDto;
import com.nanya.gestion.transport.TransportDtos.DepenseDto;
import com.nanya.gestion.transport.TransportDtos.DepenseRequest;
import com.nanya.gestion.transport.TransportDtos.IncidentDto;
import com.nanya.gestion.transport.TransportDtos.IncidentRequest;
import com.nanya.gestion.transport.TransportDtos.RecetteDto;
import com.nanya.gestion.transport.TransportDtos.Ref;
import com.nanya.gestion.transport.TransportDtos.SituationTransport;
import com.nanya.gestion.transport.TransportDtos.VoyageDto;
import com.nanya.gestion.transport.TransportDtos.VoyageRequest;
import com.nanya.gestion.transport.Voyage.ChargeType;
import com.nanya.gestion.transport.Voyage.LigneCharge;
import com.nanya.gestion.transport.Voyage.LigneRecette;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class TransportService {

    private static final DateTimeFormatter REF_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final VoyageRepository voyageRepo;
    private final IncidentRepository incidentRepo;
    private final DepenseCamionRepository depenseRepo;
    private final CamionRepository camionRepo;
    private final EmployeRepository employeRepo;
    private final TiersService tiers;
    private final com.nanya.gestion.sync.PosteLocalService postes;
    private final TransportComptabilite comptabilite;
    private final JustificatifService justificatifs;

    // ================================================================= voyages

    @Transactional(readOnly = true)
    public List<VoyageDto> voyages(Periode p, Voyage.Type type, Long camionId) {
        return voyageRepo.search(p.debut(), p.fin(), type, camionId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public VoyageDto voyage(Long id) {
        return toDto(findVoyage(id));
    }

    @Transactional
    public VoyageDto saveVoyage(Long id, VoyageRequest req) {
        Voyage v = id == null ? new Voyage() : findVoyage(id);
        if (req.dateRetour() != null && req.dateRetour().isBefore(req.dateDepart())) {
            throw ApiException.badRequest("La date de retour ne peut pas précéder la date de départ");
        }
        if (v.getReference() == null) {
            v.setReference(nextReference(req.dateDepart()));
        }
        v.setType(req.type());
        v.setPortee(req.portee());
        v.setStatut(req.statut() == null ? Voyage.Statut.EN_COURS : req.statut());
        v.setCamion(camionRepo.findById(req.camionId()).orElseThrow(() -> ApiException.notFound("Camion")));
        v.setChauffeur(req.chauffeurId() == null ? null
                : employeRepo.findById(req.chauffeurId()).orElseThrow(() -> ApiException.notFound("Chauffeur")));
        v.setDateDepart(req.dateDepart());
        v.setDateRetour(req.dateRetour());
        v.setLieuChargement(req.lieuChargement());
        v.setLieuDechargement(req.lieuDechargement());
        v.setClient(tiers.client(req.clientId(), req.clientNom()));
        v.setIntermediaire(tiers.intermediaire(req.intermediaireId(), req.intermediaireNom()));

        v.getRecettes().clear();
        BigDecimal tonnage = BigDecimal.ZERO;
        BigDecimal totalR = BigDecimal.ZERO;
        if (req.recettes() != null) {
            for (RecetteDto r : req.recettes()) {
                BigDecimal montant = r.quantite() != null && r.prixUnitaire() != null
                        ? Money.mul(r.quantite(), r.prixUnitaire()) : Money.nz(r.montant());
                if (montant.signum() == 0 && Money.nz(r.quantite()).signum() == 0) {
                    continue;
                }
                v.getRecettes().add(new LigneRecette(r.designation(), r.quantite(), r.prixUnitaire(), montant));
                tonnage = tonnage.add(Money.nz(r.quantite()));
                totalR = totalR.add(montant);
            }
        }
        v.getCharges().clear();
        BigDecimal totalC = BigDecimal.ZERO;
        if (req.charges() != null) {
            for (ChargeDto c : req.charges()) {
                if (Money.nz(c.montant()).signum() == 0) {
                    continue;
                }
                v.getCharges().add(new LigneCharge(c.type(), c.libelle(), c.montant(), justificatifs.pieceJointe(c.justificatif())));
                totalC = totalC.add(c.montant());
            }
        }
        v.setTonnage(tonnage);
        v.setTotalRecettes(totalR);
        v.setTotalCharges(totalC);
        v.setRecusComplets(req.recusComplets());
        v.setRecusManquants(req.recusComplets() ? null : req.recusManquants());
        v.setObservations(req.observations());
        v = voyageRepo.save(v);
        comptabilite.comptabiliserVoyage(v);
        return toDto(v);
    }

    @Transactional
    public void deleteVoyage(Long id) {
        Voyage v = findVoyage(id);
        if (incidentRepo.existsByVoyageId(id)) {
            throw ApiException.badRequest("Des incidents sont rattachés à ce voyage : supprimez-les d'abord");
        }
        comptabilite.supprimerVoyage(id);
        voyageRepo.delete(v);
        voyageRepo.flush();
    }

    private String nextReference(LocalDate date) {
        String prefix = "VOY-" + date.format(REF_FMT) + "-";
        // Mode hybride : chaque poste numérote dans son millier (poste 1 : 1001…, en ligne : 0001…).
        long n = postes.tranche() * 1000L + 1;
        String ref;
        do {
            ref = prefix + String.format("%04d", n++);
        } while (voyageRepo.existsByReference(ref));
        return ref;
    }

    private Voyage findVoyage(Long id) {
        return voyageRepo.findById(id).orElseThrow(() -> ApiException.notFound("Voyage"));
    }

    private VoyageDto toDto(Voyage v) {
        return new VoyageDto(v.getId(), v.getReference(), v.getType(), v.getPortee(), v.getStatut(),
                camionRef(v.getCamion()), employeRef(v.getChauffeur()), v.getDateDepart(), v.getDateRetour(),
                v.getLieuChargement(), v.getLieuDechargement(),
                v.getClient() == null ? null : new Ref(v.getClient().getId(), v.getClient().getNom()),
                v.getIntermediaire() == null ? null : new Ref(v.getIntermediaire().getId(), v.getIntermediaire().getNom()),
                v.getRecettes().stream().map(r -> new RecetteDto(r.getDesignation(), r.getQuantite(), r.getPrixUnitaire(), r.getMontant())).toList(),
                v.getCharges().stream().map(c -> new ChargeDto(c.getType(), c.getLibelle(), c.getMontant(), PieceJointe.ref(c.getJustificatif()))).toList(),
                v.getTonnage(), v.getTotalRecettes(), v.getTotalCharges(),
                Money.nz(v.getTotalRecettes()).subtract(Money.nz(v.getTotalCharges())),
                v.isRecusComplets(), v.getRecusManquants(), v.getObservations(), v.getCreatedBy(), v.getCreatedAt());
    }

    private static Ref camionRef(Camion c) {
        return c == null ? null : new Ref(c.getId(), c.getPlaqueTete()
                + (c.getPlaqueRemorque() == null || c.getPlaqueRemorque().isBlank() ? "" : " / " + c.getPlaqueRemorque()));
    }

    private static Ref employeRef(Employe e) {
        return e == null ? null : new Ref(e.getId(), e.getNomComplet());
    }

    // ================================================================= incidents

    @Transactional(readOnly = true)
    public List<IncidentDto> incidents(Periode p) {
        return incidentRepo.search(p.debut(), p.fin()).stream().map(this::toDto).toList();
    }

    @Transactional
    public IncidentDto saveIncident(Long id, IncidentRequest req) {
        Incident i = id == null ? new Incident()
                : incidentRepo.findById(id).orElseThrow(() -> ApiException.notFound("Incident"));
        i.setDateIncident(req.dateIncident());
        i.setCamion(camionRepo.findById(req.camionId()).orElseThrow(() -> ApiException.notFound("Camion")));
        i.setVoyage(req.voyageId() == null ? null : findVoyage(req.voyageId()));
        i.setLieu(req.lieu());
        i.setMotif(req.motif().trim());
        i.setDescription(req.description());
        i.setDepenses(Money.nz(req.depenses()));
        i.setJustificatif(justificatifs.pieceJointe(req.justificatif()));
        i = incidentRepo.save(i);
        comptabilite.comptabiliserIncident(i);
        return toDto(i);
    }

    @Transactional
    public void deleteIncident(Long id) {
        Incident i = incidentRepo.findById(id).orElseThrow(() -> ApiException.notFound("Incident"));
        comptabilite.supprimerIncident(id);
        incidentRepo.delete(i);
    }

    private IncidentDto toDto(Incident i) {
        return new IncidentDto(i.getId(), i.getDateIncident(), camionRef(i.getCamion()),
                i.getVoyage() == null ? null : new Ref(i.getVoyage().getId(), i.getVoyage().getReference()),
                i.getLieu(), i.getMotif(), i.getDescription(), i.getDepenses(), PieceJointe.ref(i.getJustificatif()),
                i.getCreatedBy());
    }

    // ================================================================= dépenses camion

    @Transactional(readOnly = true)
    public List<DepenseDto> depenses(Periode p) {
        return depenseRepo.search(p.debut(), p.fin()).stream().map(this::toDto).toList();
    }

    @Transactional
    public DepenseDto saveDepense(Long id, DepenseRequest req) {
        DepenseCamion d = id == null ? new DepenseCamion()
                : depenseRepo.findById(id).orElseThrow(() -> ApiException.notFound("Dépense"));
        d.setDateDepense(req.dateDepense());
        d.setCamion(req.camionId() == null ? null
                : camionRepo.findById(req.camionId()).orElseThrow(() -> ApiException.notFound("Camion")));
        d.setCategorie(req.categorie());
        d.setLibelle(req.libelle());
        d.setMontant(req.montant());
        d.setFournisseur(req.fournisseur());
        d.setReference(req.reference());
        d.setPayeVia(req.payeVia() == null ? CompteTresorerie.CAISSE : req.payeVia());
        d.setJustificatif(justificatifs.pieceJointe(req.justificatif()));
        d = depenseRepo.save(d);
        comptabilite.comptabiliserDepense(d);
        return toDto(d);
    }

    @Transactional
    public void deleteDepense(Long id) {
        DepenseCamion d = depenseRepo.findById(id).orElseThrow(() -> ApiException.notFound("Dépense"));
        comptabilite.supprimerDepense(id);
        depenseRepo.delete(d);
    }

    private DepenseDto toDto(DepenseCamion d) {
        return new DepenseDto(d.getId(), d.getDateDepense(), camionRef(d.getCamion()), d.getCategorie(),
                d.getLibelle(), d.getMontant(), d.getFournisseur(), d.getReference(), d.getPayeVia(),
                PieceJointe.ref(d.getJustificatif()), d.getCreatedBy());
    }

    // ================================================================= situation mensuelle

    /** "Situation mensuel" + "Indicateurs de performance par camion". */
    @Transactional(readOnly = true)
    public SituationTransport situation(Periode p) {
        List<Voyage> voyages = voyageRepo.search(p.debut(), p.fin(), null, null).stream()
                .filter(v -> v.getStatut() != Voyage.Statut.ANNULE).toList();
        List<Incident> incidents = incidentRepo.search(p.debut(), p.fin());
        List<DepenseCamion> depenses = depenseRepo.search(p.debut(), p.fin());

        Map<Long, Acc> parCamion = new LinkedHashMap<>();
        Map<Voyage.Type, BigDecimal> recettesParType = new EnumMap<>(Voyage.Type.class);
        Map<Voyage.Type, BigDecimal> chargesParType = new EnumMap<>(Voyage.Type.class);
        Map<ChargeType, BigDecimal> chargesParNature = new EnumMap<>(ChargeType.class);
        Map<DepenseCamion.Categorie, BigDecimal> depensesParCategorie = new EnumMap<>(DepenseCamion.Categorie.class);
        for (Voyage.Type t : Voyage.Type.values()) {
            recettesParType.put(t, BigDecimal.ZERO);
            chargesParType.put(t, BigDecimal.ZERO);
        }

        Acc global = new Acc(null, "TOTAL");
        Map<java.time.YearMonth, Acc> parMois = new java.util.TreeMap<>();
        for (java.time.YearMonth m = java.time.YearMonth.from(p.debut()); !m.isAfter(java.time.YearMonth.from(p.fin())); m = m.plusMonths(1)) {
            parMois.put(m, new Acc(null, m.toString()));
        }
        java.util.function.Function<LocalDate, Acc> mois = dt -> parMois.computeIfAbsent(
                java.time.YearMonth.from(dt), k -> new Acc(null, k.toString()));
        List<VoyageDto> recusManquants = new ArrayList<>();
        for (Voyage v : voyages) {
            Acc a = parCamion.computeIfAbsent(v.getCamion().getId(), k -> new Acc(k, v.getCamion().getPlaqueTete()));
            for (Acc x : List.of(a, global, mois.apply(v.getDateDepart()))) {
                x.voyages++;
                if (v.getPortee() == Voyage.Portee.LOCAL) x.local++; else x.inter++;
                x.tonnage = x.tonnage.add(Money.nz(v.getTonnage()));
                x.recettes = x.recettes.add(Money.nz(v.getTotalRecettes()));
                x.recettesParType.merge(v.getType(), Money.nz(v.getTotalRecettes()), BigDecimal::add);
                x.chargesVoyages = x.chargesVoyages.add(Money.nz(v.getTotalCharges()));
                if (!v.isRecusComplets()) x.recusManquants++;
            }
            recettesParType.merge(v.getType(), Money.nz(v.getTotalRecettes()), BigDecimal::add);
            chargesParType.merge(v.getType(), Money.nz(v.getTotalCharges()), BigDecimal::add);
            for (LigneCharge c : v.getCharges()) {
                chargesParNature.merge(c.getType(), Money.nz(c.getMontant()), BigDecimal::add);
                if (c.getType() == ChargeType.CARBURANT) {
                    a.carburant = a.carburant.add(Money.nz(c.getMontant()));
                    global.carburant = global.carburant.add(Money.nz(c.getMontant()));
                }
            }
            if (!v.isRecusComplets()) {
                recusManquants.add(toDto(v));
            }
        }
        for (Incident i : incidents) {
            Acc a = parCamion.computeIfAbsent(i.getCamion().getId(), k -> new Acc(k, i.getCamion().getPlaqueTete()));
            a.incidents = a.incidents.add(Money.nz(i.getDepenses()));
            global.incidents = global.incidents.add(Money.nz(i.getDepenses()));
            Acc mi = mois.apply(i.getDateIncident());
            mi.incidents = mi.incidents.add(Money.nz(i.getDepenses()));
        }
        for (DepenseCamion d : depenses) {
            depensesParCategorie.merge(d.getCategorie(), d.getMontant(), BigDecimal::add);
            global.autres = global.autres.add(d.getMontant());
            Acc md = mois.apply(d.getDateDepense());
            md.autres = md.autres.add(d.getMontant());
            if (d.getCamion() != null) {
                Acc a = parCamion.computeIfAbsent(d.getCamion().getId(), k -> new Acc(k, d.getCamion().getPlaqueTete()));
                a.autres = a.autres.add(d.getMontant());
            }
        }

        List<CamionPerformance> perf = parCamion.values().stream().map(Acc::toPerf)
                .sorted(Comparator.comparing(CamionPerformance::resultat).reversed()).toList();
        CamionPerformance g = global.toPerf();
        return new SituationTransport(p.debut(), p.fin(), g.nombreVoyages(), g.toursLocal(), g.toursInter(),
                g.tonnage(), g.recettes(), g.chargesVoyages(), g.incidents(), g.autresDepenses(), g.totalDepenses(),
                g.resultat(), g.margePct(), recettesParType, chargesParType, chargesParNature, depensesParCategorie,
                perf, recusManquants, parMois.size() <= 1 ? List.of() : parMois.values().stream().map(m -> {
                    CamionPerformance x = m.toPerf();
                    return new TransportDtos.MoisResultat(m.plaque, x.nombreVoyages(), x.tonnage(), x.recettes(),
                            x.chargesVoyages(), x.incidents(), x.autresDepenses(), x.totalDepenses(), x.resultat(),
                            x.margePct());
                }).toList());
    }

    private static final class Acc {
        final Long id;
        final String plaque;
        int voyages;
        int local;
        int inter;
        int recusManquants;
        BigDecimal tonnage = BigDecimal.ZERO;
        BigDecimal recettes = BigDecimal.ZERO;
        BigDecimal chargesVoyages = BigDecimal.ZERO;
        BigDecimal carburant = BigDecimal.ZERO;
        BigDecimal incidents = BigDecimal.ZERO;
        BigDecimal autres = BigDecimal.ZERO;
        final Map<Voyage.Type, BigDecimal> recettesParType = new EnumMap<>(Voyage.Type.class);

        Acc(Long id, String plaque) {
            this.id = id;
            this.plaque = plaque;
        }

        CamionPerformance toPerf() {
            BigDecimal depenses = chargesVoyages.add(incidents).add(autres);
            BigDecimal resultat = recettes.subtract(depenses);
            BigDecimal tours = BigDecimal.valueOf(voyages);
            return new CamionPerformance(id, plaque, voyages, local, inter, tonnage, recettes, recettesParType,
                    chargesVoyages, carburant, incidents, autres, depenses, resultat,
                    pct(resultat, recettes), Money.div(recettes, tours), Money.div(depenses, tours),
                    pct(carburant, recettes), recusManquants);
        }

        private static BigDecimal pct(BigDecimal a, BigDecimal b) {
            if (b.signum() == 0) {
                return BigDecimal.ZERO;
            }
            return a.multiply(BigDecimal.valueOf(100)).divide(b, 1, RoundingMode.HALF_UP);
        }
    }
}
