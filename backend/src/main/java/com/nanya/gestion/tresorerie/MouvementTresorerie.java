package com.nanya.gestion.tresorerie;

import com.nanya.gestion.common.BaseEntity;
import jakarta.persistence.Column;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(indexes = {@Index(columnList = "dateMouvement"), @Index(columnList = "source,sourceId")})
public class MouvementTresorerie extends BaseEntity {

    public enum CompteTresorerie {
        CAISSE("571", "Caisse"), BANQUE("521", "Banque");

        private final String compteComptable;
        private final String libelle;

        CompteTresorerie(String compteComptable, String libelle) {
            this.compteComptable = compteComptable;
            this.libelle = libelle;
        }

        public String getCompteComptable() {
            return compteComptable;
        }

        public String getLibelle() {
            return libelle;
        }
    }

    public enum Sens { ENTREE, SORTIE }

    @Column(nullable = false)
    private LocalDate dateMouvement;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CompteTresorerie compte;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Sens sens;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal montant;

    @Column(nullable = false, length = 250)
    private String libelle;

    /** Compte comptable de contrepartie (ex. 706 pour une recette de transport). */
    @Column(nullable = false, length = 12)
    private String compteContrepartie;

    @Column(length = 150)
    private String tiers;

    @Column(length = 60)
    private String reference;

    /** MANUEL, VERSEMENT, AVANCE, PAIE ... */
    @Column(nullable = false, length = 30)
    private String source = "MANUEL";

    private Long sourceId;

    /** Reçu, facture ou bordereau joint (photo ou PDF). */
    @Embedded
    private PieceJointe justificatif;
}
