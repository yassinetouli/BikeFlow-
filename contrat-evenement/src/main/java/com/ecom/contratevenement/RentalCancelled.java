package com.ecom.contratevenement;

public record RentalCancelled(EnvelopeEvenement envelope, RentalPayload payload, String reason) {
}
