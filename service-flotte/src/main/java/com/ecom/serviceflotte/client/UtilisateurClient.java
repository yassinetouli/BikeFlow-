package com.ecom.serviceflotte.client;

import com.ecom.serviceflotte.client.dto.UserDto;
import com.ecom.serviceflotte.client.dto.UserEligibilityDto;
import com.ecom.serviceflotte.client.dto.InvoiceDto;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "service-utilisateurs")
public interface UtilisateurClient {

    @GetMapping("/api/users")
    List<UserDto> getAllUsers();

    @GetMapping("/api/users/{id}/eligibilite")
    UserEligibilityDto getEligibility(@PathVariable("id") Long id);

    @GetMapping("/api/users/{id}/invoices")
    List<InvoiceDto> getInvoices(@PathVariable("id") Long id);
}