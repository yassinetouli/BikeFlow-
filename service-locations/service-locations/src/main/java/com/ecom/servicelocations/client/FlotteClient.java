package com.ecom.servicelocations.client;

import com.ecom.servicelocations.client.dto.StationDto;
import com.ecom.servicelocations.client.dto.VehicleDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Client OpenFeign vers service-flotte : le nom est résolu par Eureka (load balancing côté client). */
@FeignClient(name = "service-flotte")
public interface FlotteClient {

    @GetMapping("/api/vehicles/{id}")
    VehicleDto getVehicle(@PathVariable("id") Long id);

    @GetMapping("/api/stations/{id}")
    StationDto getStation(@PathVariable("id") Long id);
}
