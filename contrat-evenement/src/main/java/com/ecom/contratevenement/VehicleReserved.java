package com.ecom.contratevenement;

public record VehicleReserved(EnvelopeEvenement envelope, RentalPayload payload, Long reservationId, String vehicleType, String vehicleImmatriculation) {
}
