package com.nanya.gestion.compta.sage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ImportSageRepository extends JpaRepository<ImportSage, Long> {

    Optional<ImportSage> findFirstByEmpreinte(String empreinte);

    List<ImportSage> findAllByOrderByIdDesc();
}
