package com.ecom.serviceflotte.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "reservations",
        uniqueConstraints = @UniqueConstraint(name = "uk_reservation_rental_id", columnNames = "rental_id"))
public class Reservation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rental_id", nullable = false)
    private Long rentalId;

    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus statut = ReservationStatus.ACQUISE;

    protected Reservation() {
    }

    public Reservation(Long rentalId, Long vehicleId) {
        this.rentalId = rentalId;
        this.vehicleId = vehicleId;
        this.statut = ReservationStatus.ACQUISE;
    }

    public Long getId() {
        return id;
    }

    public Long getRentalId() {
        return rentalId;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public ReservationStatus getStatut() {
        return statut;
    }

    public void liberer() {
        this.statut = ReservationStatus.LIBEREE;
    }
}
