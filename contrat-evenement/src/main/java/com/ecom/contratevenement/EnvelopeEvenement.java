package com.ecom.contratevenement;

import java.time.Instant;

public record EnvelopeEvenement(
        String eventId,
        int eventVersion,
        Instant occurredAt,
        String correlationId,
        String causationId
) {
}
