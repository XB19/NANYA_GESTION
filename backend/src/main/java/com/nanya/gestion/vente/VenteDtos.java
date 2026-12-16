package com.nanya.gestion.vente;

import com.nanya.gestion.justificatif.JustificatifRef;
import com.nanya.gestion.transport.TransportDtos.Ref;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class VenteDtos {

    private VenteDtos() {
    }

    // ----------------------------------------------------------------- versements

    public record VersementRequest(@NotNull(message = "Date obligatoire") LocalDate dateVersement,
                                   @NotNull(message = "Type obligatoire") Versement.TypeVersement typeVersement,
                                   String numeroCompte, String usine, String personneTitre, String personneNom,
                                   @NotBlank(message = "Référence obligatoire") String reference,
                                   @NotNull @Positive(message = "Montant invalide") BigDecimal montant,
                                   String observations, JustificatifRef justificatif) {
        public VersementRequest(LocalDate dateVersement, Versement.TypeVersement typeVersement, String numeroCompte,
                                String usine, String personneTitre, String personneNom, String reference,
                                BigDecimal montant, String observations) {
            this(dateVersement, typeVersement, numeroCompte, usine, personneTitre, personneNom, reference, montant,
                    observations, null);
        }
    }

    public record VersementDto(Long id, LocalDate dateVersement, Versement.TypeVersement typeVersement,
                               String numeroCompte, String usine, String personneTitre, String personneNom,
                               String reference, BigDecimal montant, BigDecimal montantCommande,
                               BigDecimal solde, String observations, JustificatifRef justificatif,
                               String createdBy) {
    }

    // ----------------------------------------------------------------- bons de commande

    /** {@code numero} vide : attribué automatiquement (NNN/MM/AAAA) à la création. */
    public record CommandeRequest(@NotNull(message = "Date obligatoire") LocalDate dateCommande,
                                  String numero,
                                  Long versementId, String produit,
                                  @NotNull @Positive(message = "Quantité invalide") BigDecimal quantite,
                                  @NotNull @Positive(message = "Montant invalide") BigDecimal montant,
                                  String observations) {
    }

    public record CommandeDto(Long id, LocalDate dateCommande, String numero, Ref versement, String produit,
                              BigDecimal quantite, BigDecimal montant, BigDecimal prixUnitaire,
                              BigDecimal quantiteEnlevee, BigDecimal resteAEnlever, String observations,
                              String createdBy) {
    }

    // ----------------------------------------------------------------- bons de chargement

    public record ChargementRequest(@NotNull(message = "Date obligatoire") LocalDate dateChargement,
                                    @NotBlank(message = "Numéro obligatoire") String numero,
                                    @NotNull(message = "Bon de commande obligatoire") Long commandeId,
                                    Long camionId, String plaqueTete, String plaqueRemorque,
                                    String lieuChargement, String destination, String chauffeurNom,
                                    @PositiveOrZero BigDecimal prixTransportTonne) {
    }

    public record ChargementDto(Long id, LocalDate dateChargement, String numero, Ref commande, Ref camion,
                                String plaqueTete, String plaqueRemorque, String lieuChargement, String destination,
                                String chauffeurNom, BigDecimal prixTransportTonne, BigDecimal quantiteEnlevee,
                                String createdBy) {
    }

    // ----------------------------------------------------------------- bons d'enlèvement

    public record EnlevementRequest(@NotNull(message = "Date obligatoire") LocalDate dateEnlevement,
                                    @NotBlank(message = "Numéro obligatoire") String numero,
                                    @NotNull(message = "Bon de chargement obligatoire") Long chargementId,
                                    @NotNull @Positive(message = "Quantité invalide") BigDecimal quantite,
                                    Long clientId,
                                    String region, String typeSac,
                                    @NotNull @Positive(message = "Prix livré invalide") BigDecimal prixLivre,
                                    String clientNom) {
        public EnlevementRequest(LocalDate dateEnlevement, String numero, Long chargementId, BigDecimal quantite,
                                 Long clientId, String region, String typeSac, BigDecimal prixLivre) {
            this(dateEnlevement, numero, chargementId, quantite, clientId, region, typeSac, prixLivre, null);
        }
    }

    public record EnlevementDto(Long id, LocalDate dateEnlevement, String numero, Ref chargement, Ref commande,
                                BigDecimal quantite, Ref client, String region, String typeSac, BigDecimal prixLivre,
                                BigDecimal montant, BigDecimal montantTransport, String plaqueTete,
                                String destination, String createdBy) {
    }

    // ----------------------------------------------------------------- situation fin du mois

    public record TonnageRegion(String region, BigDecimal tonnage, BigDecimal chiffreAffaires,
                                BigDecimal prixUnitaireMoyen) {
    }

    public record EtatTransportLigne(LocalDate dateEnlevement, LocalDate dateChargement, String numeroEnlevement,
                                     String plaque, String destination, String chauffeur, BigDecimal quantite,
                                     BigDecimal prixTransportTonne, BigDecimal montantTransport) {
    }

    public record SituationVente(LocalDate debut, LocalDate fin, BigDecimal tonnage, BigDecimal chiffreAffaires,
                                 BigDecimal prixUnitaireMoyen, BigDecimal montantTotalVerse,
                                 BigDecimal montantCommandes, BigDecimal quantiteCommandee,
                                 BigDecimal totalTransport, BigDecimal margeBrute,
                                 List<TonnageRegion> tonnageParRegion, List<EtatTransportLigne> etatTransport,
                                 List<MoisVente> parMois) {
    }

    /** Ligne du détail mois par mois (vue annuelle). {@code mois} au format AAAA-MM. */
    public record MoisVente(String mois, BigDecimal tonnage, BigDecimal chiffreAffaires, BigDecimal coutAchat,
                            BigDecimal transport, BigDecimal margeBrute, BigDecimal montantVerse,
                            BigDecimal montantCommandes, BigDecimal quantiteCommandee) {
    }
}
