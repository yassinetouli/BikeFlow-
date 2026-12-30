package com.ecom.servicelocations.repository;

import com.ecom.servicelocations.model.Rental;
import com.ecom.servicelocations.model.RentalStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RentalRepository extends JpaRepository<Rental, Long> {

    Optional<Rental> findByIdempotencyKey(String idempotencyKey);

    List<Rental> findByUserEmailOrderByIdDesc(String userEmail);

    /** RG-04 : un véhicule ne peut avoir qu'une seule location active à la fois. */
    boolean existsByVehicleIdAndStatutIn(Long vehicleId, Collection<RentalStatus> statuts);

    @Modifying
    @Query("update Rental r set r.statut = :target where r.id = :rentalId and r.statut in :sources")
    int transition(@Param("rentalId") Long rentalId,
                    @Param("sources") Collection<RentalStatus> sources,
                    @Param("target") RentalStatus target);
}
