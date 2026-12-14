package com.nanya.gestion.transport;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.referentiel.Camion;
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

/** "Autres dépenses mensuel" : salaire, vidange, maintenance, pièces de rechange... */
@Getter
@Setter
@Entity
public class DepenseCamion extends BaseEntity {

    public enum Categorie {
        SALAIRE, VIDANGE, MAINTENANCE, PIECES_RECHANGE, PNEUMATIQUES, ASSURANCE, VISITE_TECHNIQUE, AUTRE
    }

    @Column(nullable = false)
    private LocalDate dateDepense;

    /** Null = dépense générale du parc, non affectée à un camion. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Camion camion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Categorie categorie;

    @Column(length = 250)
    private String libelle;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal montant;

    @Column(length = 150)
    private String fournisseur;

    @Column(length = 60)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private CompteTresorerie payeVia = CompteTresorerie.CAISSE;

    /** Reçu, facture ou bordereau joint (photo ou PDF). */
    @Embedded
    private PieceJointe justificatif;
}
