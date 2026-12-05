package com.ecom.servicelocations.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * Client OpenFeign vers service-utilisateurs pour la facturation (V4).
 * A la fin d'un trajet, service-locations genere automatiquement la facture.
 */
@FeignClient(name = "service-utilisateurs", contextId = "invoiceClient", url = "${service-utilisateurs.url:http://localhost:8081}")
public interface InvoiceClient {

    @PostMapping("/api/invoices")
    Map<String, Object> createInvoice(@RequestBody Map<String, Object> request);

    @GetMapping("/api/invoices/by-rental/{rentalId}")
    Map<String, Object> getInvoiceByRentalId(@PathVariable("rentalId") Long rentalId);
}
