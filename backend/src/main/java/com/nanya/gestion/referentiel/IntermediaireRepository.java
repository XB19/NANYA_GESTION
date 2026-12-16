package com.nanya.gestion.referentiel;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IntermediaireRepository extends JpaRepository<Intermediaire, Long> {

    Optional<Intermediaire> findFirstByNomIgnoreCase(String nom);
}
