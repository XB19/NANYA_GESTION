package com.nanya.gestion.vente;

import com.nanya.gestion.common.BaseEntity;
import com.nanya.gestion.referentiel.Client;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Bon d'enlèvement émis par CIMCO : il suit le bon de commande NANYA (champ « BC/RGLT Client ») et autorise
 * l'enlèvement d'un tonnage pour une région et une destination. Les bons de chargement CIMCO le rappellent
 * ensuite (« Trans. Contact »). La vente au client de NANYA (client et prix livré) est enregistrée ici.
 */
@Getter
@Setter
@Entity
public class BonEnlevement extends BaseEntity {

    @Column(nullable = false)
    private LocalDate dateEnlevement;

    /** N° du bon d'enlèvement CIMCO, recopié du document. */
    @Column(nullable = false, unique = true, length = 60)
    private String numero;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private BonCommande commande;

    /** Désignation CIMCO, par exemple « CPJ 45 SAC 50 KG KRAFT ». */
    @Column(length = 150)
    private String designation;

    @Column(length = 40)
    private String typeSac;

    /** Tonnage du bon */
    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantite;

    @Column(length = 80)
    private String region;

    @Column(length = 150)
    private String destination;

    @Column(length = 150)
    private String lieuChargement;

    /** Client de NANYA déchargé à la destination */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Client client;

    /** Prix livré à la tonne (vente NANYA) */
    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal prixLivre;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal montant;
}
