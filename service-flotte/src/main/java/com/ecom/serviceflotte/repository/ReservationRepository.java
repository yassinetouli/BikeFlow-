package com.ecom.serviceflotte.repository;

import com.ecom.serviceflotte.model.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    Optional<Reservation> findByRentalId(Long rentalId);
}
