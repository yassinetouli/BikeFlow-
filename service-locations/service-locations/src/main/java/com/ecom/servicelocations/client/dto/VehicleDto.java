package com.ecom.servicelocations.client.dto;

/** Vue d'un véhicule telle que renvoyée par service-flotte (GET /api/vehicles/{id}). */
public record VehicleDto(Long id, String type, String immatriculation, int autonomieKm, String statut) {
}
