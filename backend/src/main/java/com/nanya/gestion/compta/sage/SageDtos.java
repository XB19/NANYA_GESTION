package com.nanya.gestion.compta.sage;

import com.nanya.gestion.compta.JournalCode;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SageDtos {

    private SageDtos() {
    }

    /** Index (à partir de 0) des colonnes du fichier ; null = colonne absente. */
    public record Colonnes(Integer date, Integer journal, Integer piece, Integer compte, Integer tiers,
                           Integer libelle, Integer debit, Integer credit, Integer montant, Integer sens) {
        static final Colonnes VIDE = new Colonnes(null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * Choix de l'utilisateur, renvoyés à chaque nouvelle analyse puis à l'import.
     *
     * @param comptes     compte Sage → compte NANYA
     * @param journaux    code journal Sage → journal NANYA
     * @param dateBalance date des à-nouveaux pour une balance
     */
    public record Options(ImportSage.Type type, Colonnes colonnes, LocalDate dateBalance,
                          Map<String, JournalCode> journaux, Map<String, String> comptes,
                          boolean ignorerDesequilibrees) {
        static final Options DEFAUT = new Options(null, null, null, Map.of(), Map.of(), false);
    }

    public record LigneSage(String compte, String libelle, BigDecimal debit, BigDecimal credit) {
    }

    public record EcritureSage(int ligneFichier, LocalDate date, String journal, String piece, String libelle,
                               BigDecimal debit, BigDecimal credit, boolean equilibree, List<LigneSage> lignes) {
    }

    public record JournalSage(String code, int nombreEcritures, JournalCode suggestion) {
    }

    /**
     * @param suggestion compte NANYA proposé
     * @param creation   le compte proposé n'existe pas encore dans le plan comptable et sera créé
     */
    public record CompteSage(String numero, String libelle, int nombreLignes, BigDecimal debit, BigDecimal credit,
                             String suggestion, String suggestionLibelle, boolean creation) {
    }

    public record ImportDto(Long id, String nomFichier, ImportSage.Type type, int nombreEcritures, int nombreLignes,
                            BigDecimal totalDebit, LocalDate dateDebut, LocalDate dateFin, int comptesCrees,
                            String createdBy, Instant createdAt) {
        static ImportDto from(ImportSage i) {
            return new ImportDto(i.getId(), i.getNomFichier(), i.getType(), i.getNombreEcritures(),
                    i.getNombreLignes(), i.getTotalDebit(), i.getDateDebut(), i.getDateFin(), i.getComptesCrees(),
                    i.getCreatedBy(), i.getCreatedAt());
        }
    }

    public record Analyse(String nomFichier, ImportSage.Type type, List<String> entetes, Colonnes colonnes,
                          int lignesLues, int lignesIgnorees, int nombreEcritures, int nombreLignes,
                          int nombreDesequilibrees, BigDecimal totalDebit, BigDecimal totalCredit,
                          LocalDate dateMin, LocalDate dateMax, List<JournalSage> journaux, List<CompteSage> comptes,
                          List<EcritureSage> apercu, List<String> avertissements, long ecrituresExistantesPeriode,
                          ImportDto dejaImporte) {
    }
}
