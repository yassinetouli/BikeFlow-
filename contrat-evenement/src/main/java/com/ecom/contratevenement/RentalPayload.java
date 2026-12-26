package com.ecom.contratevenement;

public record RentalPayload(
        Long rentalId,
        Long userId,
        String userEmail,
        Long vehicleId,
        Long stationDepart,
        Long stationArrive
) {
}
