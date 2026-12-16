package com.nanya.gestion.transport;

import com.nanya.gestion.justificatif.JustificatifRef;
import com.nanya.gestion.transport.Voyage.ChargeType;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class TransportDtos {

    private TransportDtos() {
    }

    public record Ref(Long id, String label) {
    }

    // ----------------------------------------------------------------- voyages

    public record RecetteDto(String designation, @PositiveOrZero BigDecimal quantite,
                             @PositiveOrZero BigDecimal prixUnitaire, BigDecimal montant) {
    }

    public record ChargeDto(@NotNull(message = "Type de charge obligatoire") ChargeType type, String libelle,
                            @NotNull @PositiveOrZero BigDecimal montant, JustificatifRef justificatif) {
        public ChargeDto(ChargeType type, String libelle, BigDecimal montant) {
            this(type, libelle, montant, null);
        }
    }

    public record VoyageRequest(@NotNull(message = "Type obligatoire") Voyage.Type type,
                                @NotNull(message = "Portée obligatoire") Voyage.Portee portee,
                                Voyage.Statut statut,
                                @NotNull(message = "Camion obligatoire") Long camionId,
                                Long chauffeurId,
                                @NotNull(message = "Date de départ obligatoire") LocalDate dateDepart,
                                LocalDate dateRetour,
                                String lieuChargement,
                                String lieuDechargement,
                                Long clientId,
                                Long intermediaireId,
                                List<@Valid RecetteDto> recettes,
                                List<@Valid ChargeDto> charges,
                                boolean recusComplets,
                                String recusManquants,
                                String observations,
                                String clientNom,
                                String intermediaireNom) {
        public VoyageRequest(Voyage.Type type, Voyage.Portee portee, Voyage.Statut statut, Long camionId,
                             Long chauffeurId, LocalDate dateDepart, LocalDate dateRetour, String lieuChargement,
                             String lieuDechargement, Long clientId, Long intermediaireId, List<RecetteDto> recettes,
                             List<ChargeDto> charges, boolean recusComplets, String recusManquants,
                             String observations) {
            this(type, portee, statut, camionId, chauffeurId, dateDepart, dateRetour, lieuChargement,
                    lieuDechargement, clientId, intermediaireId, recettes, charges, recusComplets, recusManquants,
                    observations, null, null);
        }
    }

    public record VoyageDto(Long id, String reference, Voyage.Type type, Voyage.Portee portee, Voyage.Statut statut,
                            Ref camion, Ref chauffeur, LocalDate dateDepart, LocalDate dateRetour,
                            String lieuChargement, String lieuDechargement, Ref client, Ref intermediaire,
                            List<RecetteDto> recettes, List<ChargeDto> charges, BigDecimal tonnage,
                            BigDecimal totalRecettes, BigDecimal totalCharges, BigDecimal marge,
                            boolean recusComplets, String recusManquants, String observations,
                            String createdBy, Instant createdAt) {
    }

    // ----------------------------------------------------------------- incidents & dépenses

    public record IncidentRequest(@NotNull(message = "Date obligatoire") LocalDate dateIncident,
                                  @NotNull(message = "Camion obligatoire") Long camionId,
                                  Long voyageId,
                                  String lieu,
                                  @NotBlank(message = "Motif obligatoire") String motif,
                                  String description,
                                  @PositiveOrZero BigDecimal depenses,
                                  JustificatifRef justificatif) {
        public IncidentRequest(LocalDate dateIncident, Long camionId, Long voyageId, String lieu, String motif,
                               String description, BigDecimal depenses) {
            this(dateIncident, camionId, voyageId, lieu, motif, description, depenses, null);
        }
    }

    public record IncidentDto(Long id, LocalDate dateIncident, Ref camion, Ref voyage, String lieu, String motif,
                              String description, BigDecimal depenses, JustificatifRef justificatif,
                              String createdBy) {
    }

    public record DepenseRequest(@NotNull(message = "Date obligatoire") LocalDate dateDepense,
                                 Long camionId,
                                 @NotNull(message = "Catégorie obligatoire") DepenseCamion.Categorie categorie,
                                 String libelle,
                                 @NotNull @Positive(message = "Montant invalide") BigDecimal montant,
                                 String fournisseur,
                                 String reference,
                                 CompteTresorerie payeVia,
                                 JustificatifRef justificatif) {
        public DepenseRequest(LocalDate dateDepense, Long camionId, DepenseCamion.Categorie categorie, String libelle,
                              BigDecimal montant, String fournisseur, String reference, CompteTresorerie payeVia) {
            this(dateDepense, camionId, categorie, libelle, montant, fournisseur, reference, payeVia, null);
        }
    }

    public record DepenseDto(Long id, LocalDate dateDepense, Ref camion, DepenseCamion.Categorie categorie,
                             String libelle, BigDecimal montant, String fournisseur, String reference,
                             CompteTresorerie payeVia, JustificatifRef justificatif, String createdBy) {
    }

    // ----------------------------------------------------------------- situation mensuelle

    public record CamionPerformance(Long camionId, String plaque, int nombreVoyages, int toursLocal, int toursInter,
                                    BigDecimal tonnage, BigDecimal recettes, Map<Voyage.Type, BigDecimal> recettesParType,
                                    BigDecimal chargesVoyages, BigDecimal carburant, BigDecimal incidents,
                                    BigDecimal autresDepenses, BigDecimal totalDepenses, BigDecimal resultat,
                                    BigDecimal margePct, BigDecimal recetteMoyenneParTour,
                                    BigDecimal coutMoyenParTour, BigDecimal ratioCarburantPct,
                                    int voyagesRecusManquants) {
    }

    public record SituationTransport(LocalDate debut, LocalDate fin, int nombreVoyages, int toursLocal, int toursInter,
                                     BigDecimal tonnage, BigDecimal recettes, BigDecimal chargesVoyages,
                                     BigDecimal incidents, BigDecimal autresDepenses, BigDecimal totalDepenses,
                                     BigDecimal resultat, BigDecimal margePct,
                                     Map<Voyage.Type, BigDecimal> recettesParType,
                                     Map<Voyage.Type, BigDecimal> chargesParType,
                                     Map<ChargeType, BigDecimal> chargesParNature,
                                     Map<DepenseCamion.Categorie, BigDecimal> depensesParCategorie,
                                     List<CamionPerformance> camions,
                                     List<VoyageDto> voyagesRecusManquants,
                                     List<MoisResultat> parMois) {
    }

    /** Ligne du détail mois par mois (vue annuelle). {@code mois} au format AAAA-MM. */
    public record MoisResultat(String mois, int nombreVoyages, BigDecimal tonnage, BigDecimal recettes,
                               BigDecimal chargesVoyages, BigDecimal incidents, BigDecimal autresDepenses,
                               BigDecimal totalDepenses, BigDecimal resultat, BigDecimal margePct) {
    }
}
