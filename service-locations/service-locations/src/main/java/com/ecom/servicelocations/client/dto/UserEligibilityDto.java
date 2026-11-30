package com.ecom.servicelocations.client.dto;

/** Réponse de GET /api/users/{id}/eligibilite (service-utilisateurs). */
public record UserEligibilityDto(Long userId, boolean eligible, boolean suspendu,
                                 boolean moyenPaiementValide, boolean impayesPresents, String motif) {
}
