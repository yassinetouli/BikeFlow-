package com.ecom.contratevenement;

public record UserRejected(EnvelopeEvenement envelope, RentalPayload payload, String reason) {
}
