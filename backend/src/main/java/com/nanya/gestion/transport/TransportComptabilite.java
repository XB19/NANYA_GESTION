package com.nanya.gestion.transport;

import com.nanya.gestion.common.Money;
import com.nanya.gestion.compta.ComptaService;
import com.nanya.gestion.compta.EcritureDtos.LigneRequest;
import com.nanya.gestion.compta.JournalCode;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import com.nanya.gestion.tresorerie.MouvementTresorerie.Sens;
import com.nanya.gestion.tresorerie.TresorerieService;
import com.nanya.gestion.tresorerie.TresorerieService.MouvementRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Traduction comptable des opérations de transport :
 * - recettes d'un voyage : écriture de vente 411 / 706 ;
 * - charges de route, incidents, dépenses camion : sorties de trésorerie imputées au compte de charge adéquat.
 */
@Component
@RequiredArgsConstructor
class TransportComptabilite {

    static final String SRC_VOYAGE = "VOYAGE";
    static final String SRC_INCIDENT = "INCIDENT";
    static final String SRC_DEPENSE = "DEPENSE_CAMION";
    private static final String PREFIXE_CHARGE_VOYAGE = "VOYAGE_";

    private static final Set<String> COMPTES_CHARGES_VOYAGE = Set.of("6053", "618", "632", "6381", "658");

    private final ComptaService compta;
    private final TresorerieService tresorerie;

    static String compteCharge(Voyage.ChargeType type) {
        return switch (type) {
            case CARBURANT -> "6053";
            case PEAGE, DSR, UNATROT, CBC, CARNET, FRAIS_ROUTE -> "618";
            case COMMISSION, ATTACHEMENT -> "632";
            case DOUANE, FORMALITES_DECHARGEMENT -> "6381";
            case AUTRE -> "658";
        };
    }

    static String compteDepense(DepenseCamion.Categorie cat) {
        return switch (cat) {
            case SALAIRE -> "661";
            case VIDANGE, MAINTENANCE, PNEUMATIQUES -> "6241";
            case PIECES_RECHANGE -> "6056";
            case ASSURANCE -> "625";
            case VISITE_TECHNIQUE -> "646";
            case AUTRE -> "658";
        };
    }

    void comptabiliserVoyage(Voyage v) {
        supprimerVoyage(v.getId());
        if (v.getStatut() == Voyage.Statut.ANNULE) {
            return;
        }
        String tiers = v.getClient() == null ? null : v.getClient().getNom();
        if (Money.nz(v.getTotalRecettes()).signum() > 0) {
            String lib = "Transport " + v.getReference() + (tiers == null ? "" : " - " + tiers);
            compta.postAuto(SRC_VOYAGE, v.getId(), v.getDateDepart(), JournalCode.VENTES, v.getReference(), lib,
                    List.of(new LigneRequest("411", lib, v.getTotalRecettes(), null),
                            new LigneRequest("706", lib, null, v.getTotalRecettes())));
        }
        Map<String, BigDecimal> parCompte = new LinkedHashMap<>();
        for (Voyage.LigneCharge c : v.getCharges()) {
            parCompte.merge(compteCharge(c.getType()), Money.nz(c.getMontant()), BigDecimal::add);
        }
        String plaque = v.getCamion().getPlaqueTete();
        parCompte.forEach((compte, montant) -> {
            if (montant.signum() > 0) {
                tresorerie.upsertAuto(PREFIXE_CHARGE_VOYAGE + compte, v.getId(), new MouvementRequest(v.getDateDepart(),
                        CompteTresorerie.CAISSE, Sens.SORTIE, montant, "Frais de route " + v.getReference() + " (" + plaque + ")",
                        compte, plaque, v.getReference()));
            }
        });
    }

    void supprimerVoyage(Long id) {
        compta.deleteAuto(SRC_VOYAGE, id);
        for (String compte : COMPTES_CHARGES_VOYAGE) {
            tresorerie.deleteAuto(PREFIXE_CHARGE_VOYAGE + compte, id);
        }
    }

    void comptabiliserIncident(Incident i) {
        if (Money.nz(i.getDepenses()).signum() > 0) {
            tresorerie.upsertAuto(SRC_INCIDENT, i.getId(), new MouvementRequest(i.getDateIncident(), CompteTresorerie.CAISSE,
                    Sens.SORTIE, i.getDepenses(), "Incident " + i.getCamion().getPlaqueTete() + " : " + i.getMotif(),
                    "658", i.getCamion().getPlaqueTete(), null, PieceJointe.ref(i.getJustificatif())));
        } else {
            tresorerie.deleteAuto(SRC_INCIDENT, i.getId());
        }
    }

    void supprimerIncident(Long id) {
        tresorerie.deleteAuto(SRC_INCIDENT, id);
    }

    void comptabiliserDepense(DepenseCamion d) {
        String plaque = d.getCamion() == null ? "Parc" : d.getCamion().getPlaqueTete();
        String lib = (d.getLibelle() == null || d.getLibelle().isBlank() ? d.getCategorie().name() : d.getLibelle())
                + " - " + plaque;
        tresorerie.upsertAuto(SRC_DEPENSE, d.getId(), new MouvementRequest(d.getDateDepense(),
                d.getPayeVia() == null ? CompteTresorerie.CAISSE : d.getPayeVia(), Sens.SORTIE, d.getMontant(), lib,
                compteDepense(d.getCategorie()), d.getFournisseur(), d.getReference(), PieceJointe.ref(d.getJustificatif())));
    }

    void supprimerDepense(Long id) {
        tresorerie.deleteAuto(SRC_DEPENSE, id);
    }
}
