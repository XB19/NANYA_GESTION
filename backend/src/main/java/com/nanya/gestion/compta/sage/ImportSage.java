package com.nanya.gestion.compta.sage;

import com.nanya.gestion.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Trace d'un fichier Sage importé : ses écritures portent source = SAGE et sourceId = id de l'import. */
@Getter
@Setter
@Entity
public class ImportSage extends BaseEntity {

    /** Écritures (journal, grand livre) ou balance reprise en à-nouveaux. */
    public enum Type { ECRITURES, BALANCE }

    @Column(nullable = false, length = 255)
    private String nomFichier;

    /** SHA-256 du fichier : empêche d'importer deux fois le même fichier. */
    @Column(nullable = false, length = 64)
    private String empreinte;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Type type;

    private int nombreEcritures;

    private int nombreLignes;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal totalDebit = BigDecimal.ZERO;

    private LocalDate dateDebut;

    private LocalDate dateFin;

    private int comptesCrees;
}
