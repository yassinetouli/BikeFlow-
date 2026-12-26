package com.ecom.contratevenement;

public record VehicleRejected(EnvelopeEvenement envelope, RentalPayload payload, String reason) {
}
