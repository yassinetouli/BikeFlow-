package com.ecom.serviceflotte.repository;

import java.util.Optional;

import com.ecom.serviceflotte.model.Vehicle;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

/**
 * Acces a la table des vehicules. Spring Data JPA genere automatiquement
 * le code SQL des methodes declarees ici (dont findByImmatriculation).
 */
public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    /** Retrouve un vehicule par son immatriculation (retourne vide si absent). */
    Optional<Vehicle> findByImmatriculation(String immatriculation);

    /** Repond true si une immatriculation est deja utilisee par un autre vehicule. */
    boolean existsByImmatriculation(String immatriculation);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.id = :id")
    Optional<Vehicle> findWithLockById(@Param("id") Long id);
}
