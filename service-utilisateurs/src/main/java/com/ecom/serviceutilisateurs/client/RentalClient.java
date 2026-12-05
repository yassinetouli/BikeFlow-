package com.ecom.serviceutilisateurs.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "service-locations", url = "${service-locations.url:http://localhost:8082}")
public interface RentalClient {

    @GetMapping("/api/rentals/{id}")
    Map<String, Object> getRentalById(@PathVariable("id") Long id);
}
