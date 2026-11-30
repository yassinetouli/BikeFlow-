package com.ecom.servicelocations.service;

import com.ecom.servicelocations.client.FlotteClient;
import com.ecom.servicelocations.client.UtilisateurClient;
import com.ecom.servicelocations.client.dto.InvoiceDto;
import com.ecom.servicelocations.client.dto.StationDto;
import com.ecom.servicelocations.client.dto.UserDto;
import com.ecom.servicelocations.client.dto.UserEligibilityDto;
import com.ecom.servicelocations.client.dto.VehicleDto;
import com.ecom.servicelocations.exception.RemoteResourceNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Point unique d'appel vers les autres services (OpenFeign).
 * Isolé dans son propre bean pour pouvoir y brancher la résilience (Circuit Breaker, Retry) en V6.
 */
@Service
public class RemoteReferenceService {

    private final FlotteClient flotteClient;
    private final UtilisateurClient utilisateurClient;

    public RemoteReferenceService(FlotteClient flotteClient, UtilisateurClient utilisateurClient) {
        this.flotteClient = flotteClient;
        this.utilisateurClient = utilisateurClient;
    }

    public VehicleDto getVehicle(Long id) {
        try {
            return flotteClient.getVehicle(id);
        } catch (RemoteResourceNotFoundException e) {
            throw new RemoteResourceNotFoundException("Véhicule introuvable dans service-flotte : id=" + id);
        }
    }

    public StationDto getStation(Long id) {
        try {
            return flotteClient.getStation(id);
        } catch (RemoteResourceNotFoundException e) {
            throw new RemoteResourceNotFoundException("Station introuvable dans service-flotte : id=" + id);
        }
    }

    /** service-utilisateurs identifie ses utilisateurs par id : on retrouve l'utilisateur à partir de son email. */
    public UserDto getUserByEmail(String email) {
        List<UserDto> users = utilisateurClient.getAllUsers();
        return users.stream()
                .filter(u -> u.email() != null && u.email().equalsIgnoreCase(email))
                .findFirst()
                .orElseThrow(() -> new RemoteResourceNotFoundException(
                        "Utilisateur introuvable dans service-utilisateurs : email=" + email));
    }

    /** Facture émise pour une location, ou null si elle n'est pas (encore) facturée. */
    public InvoiceDto findInvoiceForRental(Long userId, Long rentalId) {
        List<InvoiceDto> invoices = utilisateurClient.getInvoices(userId);
        return invoices.stream()
                .filter(i -> rentalId.equals(i.rentalId()))
                .findFirst()
                .orElse(null);
    }

    public UserEligibilityDto getEligibility(Long userId) {
        try {
            return utilisateurClient.getEligibility(userId);
        } catch (RemoteResourceNotFoundException e) {
            throw new RemoteResourceNotFoundException("Utilisateur introuvable dans service-utilisateurs : id=" + userId);
        }
    }
}
