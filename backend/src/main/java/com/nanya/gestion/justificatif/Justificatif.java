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

    /** Le fichier (vide sur un poste tant qu'il n'est pas téléchargé depuis le serveur central). */
    private byte[] contenu;

    /** Faux tant que le fichier d'un reçu saisi ailleurs n'est pas arrivé dans cette base. */
    @Column(nullable = false)
    private boolean contenuPresent = true;

    /** Sur un poste : vrai une fois le fichier envoyé au serveur central. */
    @Column(nullable = false)
    private boolean contenuEnvoye;
}
