package com.nanya.gestion.vente;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface BonCommandeRepository extends JpaRepository<BonCommande, Long> {

    @Query("select c from BonCommande c left join fetch c.versement where c.dateCommande between :debut and :fin "
            + "order by c.dateCommande desc, c.id desc")
    List<BonCommande> search(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    @Query("select c from BonCommande c left join fetch c.versement order by c.dateCommande desc, c.id desc")
    List<BonCommande> findAllWithVersement();

    @Query("select coalesce(sum(c.montant), 0) from BonCommande c where c.versement.id = :versementId")
    BigDecimal totalParVersement(@Param("versementId") Long versementId);

    boolean existsByNumero(String numero);

    @Query("select c.numero from BonCommande c where c.numero like :motif")
    List<String> numerosLike(@Param("motif") String motif);

    boolean existsByVersementId(Long versementId);
}
