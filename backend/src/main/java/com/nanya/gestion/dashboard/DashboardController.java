package com.nanya.gestion.dashboard;

import com.nanya.gestion.common.Periode;
import com.nanya.gestion.rh.BulletinRepository;
import com.nanya.gestion.rh.CongeRepository;
import com.nanya.gestion.rh.Employe;
import com.nanya.gestion.rh.EmployeRepository;
import com.nanya.gestion.transport.TransportDtos.CamionPerformance;
import com.nanya.gestion.transport.TransportDtos.SituationTransport;
import com.nanya.gestion.transport.TransportService;
import com.nanya.gestion.transport.Voyage;
import com.nanya.gestion.tresorerie.TresorerieService;
import com.nanya.gestion.tresorerie.TresorerieService.Soldes;
import com.nanya.gestion.vente.VenteDtos.SituationVente;
import com.nanya.gestion.vente.VenteDtos.TonnageRegion;
import com.nanya.gestion.vente.VenteService;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final TransportService transport;
    private final VenteService ventes;
    private final com.nanya.gestion.vente.TamponService tampon;
    private final TresorerieService tresorerie;
    private final EmployeRepository employes;
    private final BulletinRepository bulletins;
    private final CongeRepository conges;

    public record Evolution(String mois, BigDecimal recettesTransport, BigDecimal depensesTransport,
                            BigDecimal resultatTransport, BigDecimal chiffreAffairesVentes, BigDecimal tonnageVendu) {
    }

    public record Dashboard(String mois,
                            BigDecimal recettesTransport, BigDecimal depensesTransport, BigDecimal resultatTransport,
                            BigDecimal margeTransportPct, int nombreVoyages, int toursLocal, int toursInter,
                            BigDecimal tonnageTransporte, int voyagesRecusManquants,
                            BigDecimal chiffreAffairesVentes, BigDecimal tonnageVendu, BigDecimal montantVerse,
                            BigDecimal margeVentes, BigDecimal soldeTampon, boolean alerteTampon,
                            Soldes tresorerie,
                            long effectifActif, BigDecimal masseSalariale, long congesEnAttente,
                            Map<Voyage.Type, BigDecimal> recettesParType,
                            List<CamionPerformance> topCamions,
                            List<TonnageRegion> tonnageParRegion,
                            List<Evolution> evolution) {
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Dashboard dashboard(@RequestParam(required = false) String mois) {
        YearMonth ym = mois == null || mois.isBlank() ? YearMonth.now() : YearMonth.parse(mois);
        SituationTransport t = transport.situation(Periode.ofMonth(ym));
        SituationVente v = ventes.situation(Periode.ofMonth(ym));
        var tp = tampon.tampon(Periode.ofMonth(ym));

        List<Evolution> evolution = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth m = ym.minusMonths(i);
            SituationTransport tm = i == 0 ? t : transport.situation(Periode.ofMonth(m));
            SituationVente vm = i == 0 ? v : ventes.situation(Periode.ofMonth(m));
            evolution.add(new Evolution(m.toString(), tm.recettes(), tm.totalDepenses(), tm.resultat(),
                    vm.chiffreAffaires(), vm.tonnage()));
        }

        return new Dashboard(ym.toString(),
                t.recettes(), t.totalDepenses(), t.resultat(), t.margePct(), t.nombreVoyages(), t.toursLocal(),
                t.toursInter(), t.tonnage(), t.voyagesRecusManquants().size(),
                v.chiffreAffaires(), v.tonnage(), v.montantTotalVerse(), v.margeBrute(), tp.soldeActuel(), tp.alerte(),
                tresorerie.soldes(),
                employes.countByStatut(Employe.Statut.ACTIF), bulletins.masseSalariale(ym.toString()),
                conges.countEnAttente(),
                t.recettesParType(), t.camions().stream().limit(5).toList(), v.tonnageParRegion(), evolution);
    }
}
