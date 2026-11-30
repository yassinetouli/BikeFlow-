package com.ecom.servicelocations.dto;

import com.ecom.servicelocations.client.dto.InvoiceDto;
import com.ecom.servicelocations.client.dto.StationDto;
import com.ecom.servicelocations.client.dto.UserDto;
import com.ecom.servicelocations.client.dto.VehicleDto;

/** Consultation enrichie : la location + les données agrégées depuis service-flotte (véhicule, stations)
 * et service-utilisateurs (utilisateur, facture). La facture est null tant que la location n'est pas facturée. */
public record RentalDetailsResponse(
        RentalResponse rental,
        VehicleDto vehicle,
        StationDto stationDepart,
        StationDto stationArrive,
        UserDto user,
        InvoiceDto invoice
) {
}
