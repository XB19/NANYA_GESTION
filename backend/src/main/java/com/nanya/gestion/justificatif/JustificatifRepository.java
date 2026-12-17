package com.nanya.gestion.justificatif;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

public interface JustificatifRepository extends JpaRepository<Justificatif, Long> {

    /** Nom du fichier sans charger son contenu. */
    @Query("select new com.nanya.gestion.justificatif.JustificatifRef(j.id, j.nom) from Justificatif j where j.id = :id")
    Optional<JustificatifRef> findRef(Long id);

    /**
     * Justificatifs envoyés avant {@code limite} et rattachés à aucune opération (formulaire annulé, reçu
     * remplacé ou retiré, opération supprimée). Ils sont ensuite supprimés un par un par JPA, pour que la
     * suppression soit notée dans le journal de synchronisation.
     */
    @Query(nativeQuery = true, value = """
            select j.id from justificatif j
            where j.created_at < :limite
              and not exists (select 1 from voyage_charge x where x.justificatif_id = j.id)
              and not exists (select 1 from incident x where x.justificatif_id = j.id)
              and not exists (select 1 from depense_camion x where x.justificatif_id = j.id)
              and not exists (select 1 from mouvement_tresorerie x where x.justificatif_id = j.id)
              and not exists (select 1 from versement x where x.justificatif_id = j.id)
              and not exists (select 1 from avance_salaire x where x.justificatif_id = j.id)
            """)
    java.util.List<Long> orphelins(Instant limite);
}
