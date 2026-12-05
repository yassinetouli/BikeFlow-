package com.ecom.serviceutilisateurs.controller;

import com.ecom.serviceutilisateurs.client.RentalClient;
import com.ecom.serviceutilisateurs.dto.InvoiceRequestDTO;
import com.ecom.serviceutilisateurs.dto.InvoiceResponseDTO;
import com.ecom.serviceutilisateurs.entity.InvoiceStatus;
import com.ecom.serviceutilisateurs.idempotence.IdempotencyStore;
import com.ecom.serviceutilisateurs.service.InvoiceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final IdempotencyStore idempotence;
    private final RentalClient rentalClient;

    public InvoiceController(InvoiceService invoiceService, IdempotencyStore idempotence, RentalClient rentalClient) {
        this.invoiceService = invoiceService;
        this.idempotence = idempotence;
        this.rentalClient = rentalClient;
    }

    @GetMapping
    public List<InvoiceResponseDTO> getAllInvoices() {
        return invoiceService.findAll();
    }

    @GetMapping("/{id}")
    public InvoiceResponseDTO getInvoiceById(@PathVariable Long id) {
        return invoiceService.findById(id);
    }

    @GetMapping("/by-rental/{rentalId}")
    public InvoiceResponseDTO getInvoiceByRentalId(@PathVariable Long rentalId) {
        return invoiceService.findByRentalId(rentalId);
    }

    /**
     * Consultation enrichie (OpenFeign V4) : renvoie la facture avec le détail
     * complet de la location associée récupéré auprès de service-locations.
     */
    @GetMapping("/{id}/detail")
    public Map<String, Object> getInvoiceWithRentalDetail(@PathVariable Long id) {
        InvoiceResponseDTO invoice = invoiceService.findById(id);
        Map<String, Object> rentalData = null;
        if (invoice.getRentalId() != null) {
            try {
                rentalData = rentalClient.getRentalById(invoice.getRentalId());
            } catch (Exception ignored) {
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("invoice", invoice);
        result.put("rental", rentalData);
        result.put("feignStatus", rentalData != null ? "SUCCESS" : "UNAVAILABLE");
        return result;
    }

    @PostMapping
    public ResponseEntity<InvoiceResponseDTO> createInvoice(@Valid @RequestBody InvoiceRequestDTO request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        Optional<InvoiceResponseDTO> deja = idempotence.lire(idempotencyKey, InvoiceResponseDTO.class);
        if (deja.isPresent()) {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .header("Idempotent-Replay", "true")
                    .body(deja.get());
        }
        InvoiceResponseDTO created = invoiceService.create(request);
        idempotence.enregistrer(idempotencyKey, created);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public InvoiceResponseDTO updateInvoice(@PathVariable Long id, @Valid @RequestBody InvoiceRequestDTO request) {
        return invoiceService.update(id, request);
    }

    @PutMapping("/{id}/statut")
    public InvoiceResponseDTO updateStatut(@PathVariable Long id, @RequestParam InvoiceStatus statut) {
        return invoiceService.updateStatut(id, statut);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteInvoice(@PathVariable Long id) {
        invoiceService.delete(id);
    }
}
