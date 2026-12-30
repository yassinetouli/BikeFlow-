package com.ecom.contratevenement;

public record UserValidated(EnvelopeEvenement envelope, RentalPayload payload, String clientName) {
}
