package com.ecom.servicelocations.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/**
 * Client OpenFeign vers service-utilisateurs (V4).
 * Permet a service-locations de valider l'utilisateur, son moyen de paiement
 * et l'absence d'impayes avant toute reservation.
 */
@FeignClient(name = "service-utilisateurs", contextId = "userClient", url = "${service-utilisateurs.url:http://localhost:8081}")
public interface UserClient {

    @GetMapping("/api/users/{id}")
    Map<String, Object> getUserById(@PathVariable("id") Long id);

    @GetMapping("/api/users/{id}/eligibilite")
    Map<String, Object> checkEligibilityById(@PathVariable("id") Long id);

    @GetMapping("/api/users/by-email/{email}")
    Map<String, Object> getUserByEmail(@PathVariable("email") String email);

    @GetMapping("/api/users/by-email/{email}/eligibilite")
    Map<String, Object> checkEligibilityByEmail(@PathVariable("email") String email);
}
