package com.nanya.gestion.vente;

import com.nanya.gestion.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Prix de vente standard du ciment, par tonne, fixé par l'État. Il s'applique à partir de {@code dateEffet}
 * et jusqu'au prix suivant. Sans région, il vaut pour toutes les régions ; un prix d'une région précise
 * l'emporte sur le prix général.
 */
@Getter
@Setter
@Entity
public class PrixStandard extends BaseEntity {

    @NotNull(message = "La date d'effet est obligatoire")
    @Column(nullable = false)
    private LocalDate dateEffet;

    @Column(length = 80)
    private String region;

    @NotNull(message = "Le prix est obligatoire")
    @Positive(message = "Le prix doit être positif")
    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal prixTonne;

    @Column(length = 250)
    private String observations;
}
