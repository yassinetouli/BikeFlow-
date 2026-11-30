package com.ecom.servicelocations.service;

import com.ecom.servicelocations.dto.RentalResponse;

/** Résultat d'une création : created=false quand la requête est un rejeu (même clé d'idempotence). */
public record CreationResult(RentalResponse rental, boolean created) {
}
