package com.nanya.gestion.vente;

import com.nanya.gestion.common.BaseEntity;
import jakarta.persistence.Column;
import com.nanya.gestion.justificatif.PieceJointe;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Versement effectué à l'usine (préalable aux bons de commande). */
@Getter
@Setter
@Entity
public class Versement extends BaseEntity {

    public enum TypeVersement { ESPECE, VIREMENT, CHEQUE }

    @Column(nullable = false)
    private LocalDate dateVersement;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TypeVersement typeVersement;

    @Column(length = 50)
    private String numeroCompte;

    @Column(length = 120)
    private String usine;

    /** Personne ayant versé : titre (M., Mme, fonction...) et nom. */
    @Column(length = 60)
    private String personneTitre;

    @Column(length = 120)
    private String personneNom;

    @Column(nullable = false, unique = true, length = 60)
    private String reference;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal montant;

    @Column(length = 500)
    private String observations;

    /** Reçu, facture ou bordereau joint (photo ou PDF). */
    @Embedded
    private PieceJointe justificatif;
}
