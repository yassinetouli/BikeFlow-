package com.ecom.servicelocations.controller;

import com.ecom.servicelocations.dto.RentalCreateRequest;
import com.ecom.servicelocations.dto.RentalFinishRequest;
import com.ecom.servicelocations.dto.RentalResponse;
import com.ecom.servicelocations.dto.RentalStatusUpdateRequest;
import com.ecom.servicelocations.dto.RentalDetailsResponse;
import com.ecom.servicelocations.service.CreationResult;
import com.ecom.servicelocations.service.RentalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/rentals")
public class RentalController {

    private final RentalService service;

    public RentalController(RentalService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<RentalResponse> create(
            @Valid @RequestBody RentalCreateRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        CreationResult result = service.reserver(request, idempotencyKey);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(result.rental().id()).toUri();
        if (!result.created()) {
            // Rejeu (même clé d'idempotence) : même réponse que la création initiale, sans doublon.
            // Convention commune aux services BikeFlow : 201 + en-tête Idempotent-Replay.
            return ResponseEntity.created(location).header("Idempotent-Replay", "true").body(result.rental());
        }
        return ResponseEntity.created(location).body(result.rental());
    }

    @GetMapping
    public List<RentalResponse> getAll() {
        return service.getAll();
    }

    @GetMapping("/{id}")
    public RentalResponse getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @PutMapping("/{id}")
    public RentalResponse update(@PathVariable Long id, @Valid @RequestBody RentalCreateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @GetMapping("/{id}/details")
    public RentalDetailsResponse getDetails(@PathVariable Long id) {
        return service.getDetails(id);
    }

    @GetMapping("/user/{userEmail}")
    public List<RentalResponse> getByUser(@PathVariable String userEmail) {
        return service.getByUser(userEmail);
    }

    @PostMapping("/{id}/start")
    public RentalResponse start(@PathVariable Long id) {
        return service.demarrer(id);
    }

    @PostMapping("/{id}/finish")
    public RentalResponse finish(@PathVariable Long id, @Valid @RequestBody RentalFinishRequest request) {
        return service.terminer(id, request);
    }

    @PatchMapping("/{id}/status")
    public RentalResponse updateStatus(@PathVariable Long id, @Valid @RequestBody RentalStatusUpdateRequest request) {
        return service.updateStatus(id, request);
    }
}
