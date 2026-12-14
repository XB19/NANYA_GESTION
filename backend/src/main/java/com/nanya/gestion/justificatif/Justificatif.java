package com.nanya.gestion.justificatif;

import com.nanya.gestion.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

/** Fichier justificatif (photo ou PDF d'un reçu, d'une facture, d'un bordereau...) stocké dans la base. */
@Getter
@Setter
@Entity
public class Justificatif extends BaseEntity {

    @Column(nullable = false, length = 255)
    private String nom;

    @Column(nullable = false, length = 100)
    private String contentType;

    @Column(nullable = false)
    private long taille;

    @Column(nullable = false)
    private byte[] contenu;
}
