package com.nanya.gestion.rh;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.tresorerie.MouvementTresorerie.CompteTresorerie;
import jakarta.persistence.Column;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@Entity
public class AvanceSalaire extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Employe employe;

    @Column(nullable = false)
    private LocalDate dateAvance;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal montant;

    /** Mois de paie (AAAA-MM) sur lequel l'avance sera retenue. */
    @Column(nullable = false, length = 7)
    private String moisRetenue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CompteTresorerie payeeVia = CompteTresorerie.CAISSE;

    @Column(length = 300)
    private String motif;

    /** Reçu, facture ou bordereau joint (photo ou PDF). */
    @Embedded
    private PieceJointe justificatif;
}
