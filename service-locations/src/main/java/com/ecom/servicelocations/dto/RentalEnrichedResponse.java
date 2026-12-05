package com.ecom.servicelocations.dto;

import java.util.Map;

/**
 * DTO composite agregeant la location et les informations distantes
 * obtenues via OpenFeign :
 * - User (service-utilisateurs)
 * - Vehicle (service-flotte)
 * - Station depart & arrivee (service-flotte)
 * - Invoice (service-utilisateurs)
 */
public record RentalEnrichedResponse(
        RentalResponse rental,
        Map<String, Object> user,
        Map<String, Object> vehicle,
        Map<String, Object> stationDepart,
        Map<String, Object> stationArrive,
        Map<String, Object> invoice
) {
}
