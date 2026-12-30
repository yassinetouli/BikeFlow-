package com.ecom.servicelocations.client.dto;

/** Vue d'un utilisateur telle que renvoyée par service-utilisateurs (GET /api/users). */
public record UserDto(Long id, String nom, String email, String moyenPaiement,
                      boolean suspendu, boolean eligibleLocation) {
}
