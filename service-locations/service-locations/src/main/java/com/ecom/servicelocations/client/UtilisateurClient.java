package com.ecom.servicelocations.client;

import com.ecom.servicelocations.client.dto.InvoiceDto;
import com.ecom.servicelocations.client.dto.UserDto;
import com.ecom.servicelocations.client.dto.UserEligibilityDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/** Client OpenFeign vers service-utilisateurs. */
@FeignClient(name = "service-utilisateurs")
public interface UtilisateurClient {

    @GetMapping("/api/users")
    List<UserDto> getAllUsers();

    @GetMapping("/api/users/{id}/eligibilite")
    UserEligibilityDto getEligibility(@PathVariable("id") Long id);

    @GetMapping("/api/users/{id}/invoices")
    List<InvoiceDto> getInvoices(@PathVariable("id") Long id);
}
