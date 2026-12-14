package com.nanya.gestion.justificatif;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

public interface JustificatifRepository extends JpaRepository<Justificatif, Long> {

    /** Nom du fichier sans charger son contenu. */
    @Query("select new com.nanya.gestion.justificatif.JustificatifRef(j.id, j.nom) from Justificatif j where j.id = :id")
    Optional<JustificatifRef> findRef(Long id);

    /**
     * Supprime les justificatifs envoyés avant {@code limite} et rattachés à aucune opération
     * (formulaire annulé, reçu remplacé ou retiré, opération supprimée).
     */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = """
            delete from justificatif j
            where j.created_at < :limite
              and not exists (select 1 from voyage_charge x where x.justificatif_id = j.id)
              and not exists (select 1 from incident x where x.justificatif_id = j.id)
              and not exists (select 1 from depense_camion x where x.justificatif_id = j.id)
              and not exists (select 1 from mouvement_tresorerie x where x.justificatif_id = j.id)
              and not exists (select 1 from versement x where x.justificatif_id = j.id)
              and not exists (select 1 from avance_salaire x where x.justificatif_id = j.id)
            """)
    int supprimerOrphelins(Instant limite);
}
