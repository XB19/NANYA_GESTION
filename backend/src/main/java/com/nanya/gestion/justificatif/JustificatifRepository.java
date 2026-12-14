package com.nanya.gestion.justificatif;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface JustificatifRepository extends JpaRepository<Justificatif, Long> {

    /** Nom du fichier sans charger son contenu. */
    @Query("select new com.nanya.gestion.justificatif.JustificatifRef(j.id, j.nom) from Justificatif j where j.id = :id")
    Optional<JustificatifRef> findRef(Long id);
}
