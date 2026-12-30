package com.ecom.servicelocations.client.dto;

/**
 * Facture telle que renvoyée par service-utilisateurs (GET /api/users/{id}/invoices).
 * statut : EN_ATTENTE, PAYEE ou IMPAYEE.
 */
public record InvoiceDto(Long id, Long rentalId, Long userId, Double montant,
                         String date, String echeance, String statut) {
}
