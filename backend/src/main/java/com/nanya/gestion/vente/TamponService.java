package com.nanya.gestion.vente;

import com.nanya.gestion.common.Money;
import com.nanya.gestion.common.Periode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Solde tampon des ventes. Le prix standard est fixé par l'État ; NANYA vend parfois un peu plus cher
 * (le surplus est mis de côté) et parfois moins cher pour garder un client (la remise est prise sur le
 * surplus). Pour chaque bon d'enlèvement : écart = (prix livré - prix standard) x quantité.
 * Le solde tampon est le cumul de ces écarts depuis le début ; négatif, il signale trop de remises.
 */
@Service
@RequiredArgsConstructor
public class TamponService {

    private static final LocalDate ORIGINE = LocalDate.of(2000, 1, 1);
    private static final LocalDate FIN = LocalDate.of(2999, 12, 31);

    private final PrixStandardRepository prixRepo;
    private final BonEnlevementRepository enlevementRepo;

    public record LigneTampon(Long enlevementId, LocalDate date, String numero, String client, String region,
                              BigDecimal quantite, BigDecimal prixLivre, BigDecimal prixStandard,
                              BigDecimal ecartTonne, BigDecimal ecart, BigDecimal soldeApres) {
    }

    /**
     * @param soldeOuverture  cumul avant le début de la période
     * @param surplus         écarts positifs de la période (ventes au-dessus du prix standard)
     * @param remises         écarts négatifs de la période, en valeur positive
     * @param soldeFin        solde à la fin de la période
     * @param soldeActuel     solde à ce jour, toutes ventes comprises
     * @param sansPrix        bons de la période sans prix standard applicable (non comptés)
     */
    public record Tampon(LocalDate debut, LocalDate fin, BigDecimal soldeOuverture, BigDecimal surplus,
                         BigDecimal remises, BigDecimal soldeFin, BigDecimal soldeActuel, boolean alerte,
                         int sansPrix, List<LigneTampon> lignes) {
    }

    @Transactional(readOnly = true)
    public Tampon tampon(Periode p) {
        List<PrixStandard> prix = prixRepo.findAll(Sort.by(Sort.Direction.DESC, "dateEffet"));
        List<BonEnlevement> tous = new ArrayList<>(enlevementRepo.search(ORIGINE, FIN));
        tous.sort(Comparator.comparing(BonEnlevement::getDateEnlevement).thenComparing(BonEnlevement::getId));

        BigDecimal solde = BigDecimal.ZERO;
        BigDecimal ouverture = BigDecimal.ZERO;
        BigDecimal soldeFin = null;
        BigDecimal surplus = BigDecimal.ZERO;
        BigDecimal remises = BigDecimal.ZERO;
        int sansPrix = 0;
        List<LigneTampon> lignes = new ArrayList<>();
        for (BonEnlevement e : tous) {
            LocalDate d = e.getDateEnlevement();
            if (soldeFin == null && d.isAfter(p.fin())) {
                soldeFin = solde;
            }
            BigDecimal standard = prixApplicable(prix, d, e.getRegion());
            BigDecimal ecartTonne = standard == null ? null : e.getPrixLivre().subtract(standard);
            BigDecimal ecart = ecartTonne == null ? BigDecimal.ZERO : Money.mul(ecartTonne, e.getQuantite());
            solde = solde.add(ecart);
            if (d.isBefore(p.debut())) {
                ouverture = solde;
            } else if (!d.isAfter(p.fin())) {
                if (standard == null) sansPrix++;
                if (ecart.signum() > 0) surplus = surplus.add(ecart);
                else remises = remises.add(ecart.negate());
                lignes.add(new LigneTampon(e.getId(), d, e.getNumero(), e.getClient().getNom(), e.getRegion(),
                        e.getQuantite(), e.getPrixLivre(), standard, ecartTonne, ecart, solde));
            }
        }
        if (soldeFin == null) soldeFin = solde;
        return new Tampon(p.debut(), p.fin(), ouverture, surplus, remises, soldeFin, solde, solde.signum() < 0,
                sansPrix, lignes);
    }

    /**
     * Prix standard à une date : le dernier prix en vigueur pour la région de la vente s'il en existe un,
     * sinon le dernier prix général (toutes régions).
     */
    @Transactional(readOnly = true)
    public BigDecimal prixApplicable(LocalDate date, String region) {
        return prixApplicable(prixRepo.findAll(Sort.by(Sort.Direction.DESC, "dateEffet")), date, region);
    }

    private static BigDecimal prixApplicable(List<PrixStandard> prixDecroissants, LocalDate date, String region) {
        String r = region == null ? "" : region.trim();
        PrixStandard general = null;
        for (PrixStandard p : prixDecroissants) {
            if (p.getDateEffet().isAfter(date)) continue;
            if (p.getRegion() == null) {
                if (general == null) general = p;
            } else if (!r.isEmpty() && p.getRegion().equalsIgnoreCase(r)) {
                return p.getPrixTonne();
            }
        }
        return general == null ? null : general.getPrixTonne();
    }
}
