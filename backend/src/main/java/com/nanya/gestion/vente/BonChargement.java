package com.nanya.gestion.vente;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.referentiel.Camion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Bon de chargement émis par CIMCO pour un camion : il rappelle le n° du bon d'enlèvement (« Trans. Contact »).
 * Le transport facturé à CIMCO se calcule sur le tonnage chargé.
 */
@Getter
@Setter
@Entity
public class BonChargement extends BaseEntity {

    @Column(nullable = false)
    private LocalDate dateChargement;

    /** N° du bon de chargement CIMCO, recopié du document. */
    @Column(nullable = false, unique = true, length = 60)
    private String numero;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private BonEnlevement enlevement;

    /** Camion de la flotte (facultatif : un camion externe peut être saisi par ses plaques). */
    @ManyToOne(fetch = FetchType.LAZY)
    private Camion camion;

    /** Camion-tracteur */
    @Column(nullable = false, length = 30)
    private String plaqueTete;

    /** Semi-remorque */
    @Column(length = 30)
    private String plaqueRemorque;

    @Column(length = 150)
    private String lieuChargement;

    @Column(length = 150)
    private String destination;

    @Column(length = 120)
    private String chauffeurNom;

    @Column(length = 40)
    private String chauffeurContact;

    /** N° de pesée départ */
    @Column(length = 60)
    private String numeroPesee;

    private LocalDate dateExpiration;

    /** Tonnage chargé */
    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    @Column(precision = 18, scale = 2)
    private BigDecimal prixTransportTonne = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2)
    private BigDecimal montantTransport = BigDecimal.ZERO;
}
