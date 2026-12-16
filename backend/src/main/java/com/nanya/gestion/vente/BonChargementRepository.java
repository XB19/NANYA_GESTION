package com.nanya.gestion.vente;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface BonChargementRepository extends JpaRepository<BonChargement, Long> {

    @Query("select c from BonChargement c join fetch c.enlevement e join fetch e.commande left join fetch c.camion "
            + "where c.dateChargement between :debut and :fin order by c.dateChargement desc, c.id desc")
    List<BonChargement> search(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    @Query("select c from BonChargement c join fetch c.enlevement e join fetch e.commande left join fetch c.camion "
            + "order by c.dateChargement desc, c.id desc")
    List<BonChargement> findAllWithEnlevement();

    @Query("select coalesce(sum(c.quantite), 0) from BonChargement c where c.enlevement.id = :enlevementId")
    BigDecimal quantiteChargee(@Param("enlevementId") Long enlevementId);

    List<BonChargement> findByEnlevementId(Long enlevementId);

    boolean existsByNumero(String numero);

    boolean existsByEnlevementId(Long enlevementId);
}
