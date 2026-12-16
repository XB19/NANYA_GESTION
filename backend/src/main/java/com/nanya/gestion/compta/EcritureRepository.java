package com.nanya.gestion.compta;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EcritureRepository extends JpaRepository<Ecriture, Long> {

    @Query("select distinct e from Ecriture e left join fetch e.lignes "
            + "where e.dateEcriture between :debut and :fin "
            + "and (:journal is null or e.journal = :journal) order by e.dateEcriture desc, e.id desc")
    List<Ecriture> search(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin,
                          @Param("journal") JournalCode journal);

    Optional<Ecriture> findFirstBySourceAndSourceId(String source, Long sourceId);

    List<Ecriture> findBySourceAndSourceId(String source, Long sourceId);

    long countByDateEcritureBetweenAndSourceNot(LocalDate debut, LocalDate fin, String source);
}
