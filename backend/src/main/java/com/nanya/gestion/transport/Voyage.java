package com.nanya.gestion.transport;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.referentiel.Camion;
import com.nanya.gestion.referentiel.Client;
import com.nanya.gestion.referentiel.Intermediaire;
import com.nanya.gestion.rh.Employe;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Un tour de camion. Les trois types correspondent aux trois colonnes du cahier :
 * ciment, marchandises retour, Ouaga/Niamey.
 */
@Getter
@Setter
@Entity
@Table(indexes = {@Index(columnList = "dateDepart"), @Index(columnList = "camion_id")})
public class Voyage extends BaseEntity {

    public enum Type { CIMENT, MARCHANDISE_RETOUR, OUAGA_NIAMEY }

    public enum Portee { LOCAL, INTER }

    public enum Statut { PLANIFIE, EN_COURS, TERMINE, ANNULE }

    public enum ChargeType {
        CARBURANT, PEAGE, DSR, UNATROT, COMMISSION, ATTACHEMENT, DOUANE, CBC, CARNET,
        FORMALITES_DECHARGEMENT, FRAIS_ROUTE, AUTRE
    }

    @Getter
    @Setter
    @Embeddable
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LigneRecette {
        @Column(length = 150)
        private String designation;
        @Column(precision = 14, scale = 3)
        private BigDecimal quantite;
        @Column(precision = 18, scale = 2)
        private BigDecimal prixUnitaire;
        @Column(precision = 18, scale = 2)
        private BigDecimal montant;
    }

    @Getter
    @Setter
    @Embeddable
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LigneCharge {
        @Enumerated(EnumType.STRING)
        @Column(length = 30)
        private ChargeType type;
        @Column(length = 150)
        private String libelle;
        @Column(precision = 18, scale = 2)
        private BigDecimal montant;
        @Embedded
        private PieceJointe justificatif;
    }

    @Column(nullable = false, unique = true, length = 30)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Portee portee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Statut statut = Statut.EN_COURS;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Camion camion;

    @ManyToOne(fetch = FetchType.LAZY)
    private Employe chauffeur;

    /** Date aller / date de chargement */
    @Column(nullable = false)
    private LocalDate dateDepart;

    /** Date retour / date de déchargement */
    private LocalDate dateRetour;

    @Column(length = 150)
    private String lieuChargement;

    @Column(length = 150)
    private String lieuDechargement;

    @ManyToOne(fetch = FetchType.LAZY)
    private Client client;

    @ManyToOne(fetch = FetchType.LAZY)
    private Intermediaire intermediaire;

    @ElementCollection
    @CollectionTable(name = "voyage_recette", joinColumns = @JoinColumn(name = "voyage_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<LigneRecette> recettes = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "voyage_charge", joinColumns = @JoinColumn(name = "voyage_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<LigneCharge> charges = new ArrayList<>();

    /** Totaux dénormalisés pour les états et le tableau de bord. */
    @Column(precision = 14, scale = 3)
    private BigDecimal tonnage = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2)
    private BigDecimal totalRecettes = BigDecimal.ZERO;

    @Column(precision = 18, scale = 2)
    private BigDecimal totalCharges = BigDecimal.ZERO;

    /** "Tous les reçus sont revenus ?" */
    private boolean recusComplets;

    /** "Si non lesquels ?" */
    @Column(length = 500)
    private String recusManquants;

    @Column(length = 1000)
    private String observations;
}
