package com.nanya.gestion.justificatif;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Justificatif rattaché à une opération (colonnes justificatif_id / justificatif_nom).
 * Le nom est recopié pour afficher les listes sans relire les fichiers.
 */
@Getter
@Setter
@Embeddable
@NoArgsConstructor
@AllArgsConstructor
public class PieceJointe {

    private Long justificatifId;

    @Column(length = 255)
    private String justificatifNom;

    public static PieceJointe of(JustificatifRef ref) {
        return ref == null || ref.id() == null ? null : new PieceJointe(ref.id(), ref.nom());
    }

    public static JustificatifRef ref(PieceJointe p) {
        return p == null || p.justificatifId == null ? null : new JustificatifRef(p.justificatifId, p.justificatifNom);
    }
}
