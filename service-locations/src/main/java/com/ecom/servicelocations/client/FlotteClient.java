package com.ecom.servicelocations.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * Client OpenFeign vers service-flotte (V4).
 * Valide les vehicules et les stations de depart / arrivee.
 */
@FeignClient(name = "service-flotte", url = "${service-flotte.url:http://localhost:8083}")
public interface FlotteClient {

    @GetMapping("/api/vehicles/{id}")
    Map<String, Object> getVehicleById(@PathVariable("id") Long id);

    @PutMapping("/api/vehicles/{id}")
    Map<String, Object> updateVehicle(@PathVariable("id") Long id, @RequestBody Map<String, Object> body);

    @GetMapping("/api/stations/{id}")
    Map<String, Object> getStationById(@PathVariable("id") Long id);
}
