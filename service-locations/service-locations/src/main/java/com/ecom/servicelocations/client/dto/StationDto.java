package com.ecom.servicelocations.client.dto;

/** Vue d'une station telle que renvoyée par service-flotte (GET /api/stations/{id}). */
public record StationDto(Long id, String nom, String adresse, int capacite, int placesLibres) {
}
