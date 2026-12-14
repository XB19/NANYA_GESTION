package com.nanya.gestion.transport;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.referentiel.Camion;
import jakarta.persistence.Column;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** "Incident sur la route" : date, motif, dépenses engagées. */
@Getter
@Setter
@Entity
public class Incident extends BaseEntity {

    @Column(nullable = false)
    private LocalDate dateIncident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Camion camion;

    @ManyToOne(fetch = FetchType.LAZY)
    private Voyage voyage;

    @Column(length = 150)
    private String lieu;

    @Column(nullable = false, length = 200)
    private String motif;

    @Column(length = 1000)
    private String description;

    @Column(precision = 18, scale = 2)
    private BigDecimal depenses = BigDecimal.ZERO;

    /** Reçu, facture ou bordereau joint (photo ou PDF). */
    @Embedded
    private PieceJointe justificatif;
}
