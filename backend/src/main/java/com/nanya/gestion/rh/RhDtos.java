package com.nanya.gestion.rh;

import com.nanya.gestion.justificatif.JustificatifRef;
import com.nanya.gestion.justificatif.PieceJointe;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public final class RhDtos {

    private RhDtos() {
    }

    public static final String MOIS_REGEX = "^\\d{4}-(0[1-9]|1[0-2])$";

    // ------------------------------------------------------------------ congés

    public record CongeRequest(@NotNull(message = "Employé obligatoire") Long employeId,
                               @NotNull(message = "Type obligatoire") Conge.Type type,
                               @NotNull(message = "Date de début obligatoire") LocalDate dateDebut,
                               @NotNull(message = "Date de fin obligatoire") LocalDate dateFin,
                               String motif) {
    }

    public record DecisionRequest(@NotNull Conge.Statut statut, String commentaire) {
    }

    public record CongeDto(Long id, Long employeId, String employeNom, String employeMatricule, Conge.Type type,
                           LocalDate dateDebut, LocalDate dateFin, int nombreJours, String motif, Conge.Statut statut,
                           String decisionPar, String commentaireDecision) {
        static CongeDto from(Conge c) {
            return new CongeDto(c.getId(), c.getEmploye().getId(), c.getEmploye().getNomComplet(),
                    c.getEmploye().getMatricule(), c.getType(), c.getDateDebut(), c.getDateFin(), c.getNombreJours(),
                    c.getMotif(), c.getStatut(), c.getDecisionPar(), c.getCommentaireDecision());
        }
    }

    // ------------------------------------------------------------------ avances

    public record AvanceRequest(@NotNull(message = "Employé obligatoire") Long employeId,
                                @NotNull(message = "Date obligatoire") LocalDate dateAvance,
                                @NotNull @Positive(message = "Montant invalide") BigDecimal montant,
                                @NotBlank @Pattern(regexp = MOIS_REGEX, message = "Mois au format AAAA-MM") String moisRetenue,
                                @NotNull CompteTresorerie payeeVia,
                                String motif,
                                JustificatifRef justificatif) {
        public AvanceRequest(Long employeId, LocalDate dateAvance, BigDecimal montant, String moisRetenue,
                             CompteTresorerie payeeVia, String motif) {
            this(employeId, dateAvance, montant, moisRetenue, payeeVia, motif, null);
        }
    }

    public record AvanceDto(Long id, Long employeId, String employeNom, LocalDate dateAvance, BigDecimal montant,
                            String moisRetenue, CompteTresorerie payeeVia, String motif, JustificatifRef justificatif,
                            String createdBy) {
        static AvanceDto from(AvanceSalaire a) {
            return new AvanceDto(a.getId(), a.getEmploye().getId(), a.getEmploye().getNomComplet(), a.getDateAvance(),
                    a.getMontant(), a.getMoisRetenue(), a.getPayeeVia(), a.getMotif(),
                    PieceJointe.ref(a.getJustificatif()), a.getCreatedBy());
        }
    }

    // ------------------------------------------------------------------ paie

    /**
     * Éléments variables d'un bulletin en brouillon (remplacement complet).
     * joursAbsenceForce : laisser vide pour reprendre les congés sans solde / absences approuvés.
     */
    public record BulletinUpdate(@PositiveOrZero BigDecimal primes,
                                 @PositiveOrZero BigDecimal heuresSupplementaires,
                                 @PositiveOrZero BigDecimal indemnites,
                                 @PositiveOrZero BigDecimal impotSurSalaire,
                                 @PositiveOrZero BigDecimal autresRetenues,
                                 @PositiveOrZero @Max(30) Integer joursAbsenceForce,
                                 @Size(max = 300) String observations) {
    }

    public record PaiementRequest(@NotNull LocalDate datePaiement, @NotNull CompteTresorerie via) {
    }

    public record BulletinDto(Long id, Long employeId, String employeNom, String matricule, String poste,
                              String departement, String numeroCnss, String mois, BigDecimal salaireBase,
                              BigDecimal primes, BigDecimal heuresSupplementaires, BigDecimal indemnites,
                              BigDecimal salaireBrut, BigDecimal cnssSalarie, BigDecimal impotSurSalaire,
                              BigDecimal avances, BigDecimal autresRetenues, BigDecimal totalRetenues,
                              BigDecimal netAPayer, BigDecimal cnssPatronale, int joursAbsence,
                              Integer joursAbsenceForce, BulletinPaie.Statut statut, LocalDate datePaiement,
                              CompteTresorerie payeVia, String observations) {
        static BulletinDto from(BulletinPaie b) {
            Employe e = b.getEmploye();
            return new BulletinDto(b.getId(), e.getId(), e.getNomComplet(), e.getMatricule(), e.getPoste(),
                    e.getDepartement() == null ? null : e.getDepartement().name(), e.getNumeroCnss(), b.getMois(),
                    b.getSalaireBase(), b.getPrimes(), b.getHeuresSupplementaires(), b.getIndemnites(),
                    b.getSalaireBrut(), b.getCnssSalarie(), b.getImpotSurSalaire(), b.getAvances(),
                    b.getAutresRetenues(), b.getTotalRetenues(), b.getNetAPayer(), b.getCnssPatronale(),
                    b.getJoursAbsence(), b.getJoursAbsenceForce(), b.getStatut(), b.getDatePaiement(),
                    b.getPayeVia(), b.getObservations());
        }
    }
}
