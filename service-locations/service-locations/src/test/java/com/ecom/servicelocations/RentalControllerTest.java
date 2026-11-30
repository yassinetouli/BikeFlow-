package com.ecom.servicelocations;

import com.ecom.servicelocations.client.FlotteClient;
import com.ecom.servicelocations.client.UtilisateurClient;
import com.ecom.servicelocations.client.dto.InvoiceDto;
import com.ecom.servicelocations.client.dto.StationDto;
import com.ecom.servicelocations.client.dto.UserDto;
import com.ecom.servicelocations.client.dto.UserEligibilityDto;
import com.ecom.servicelocations.client.dto.VehicleDto;
import com.ecom.servicelocations.exception.RemoteResourceNotFoundException;
import com.ecom.servicelocations.exception.RemoteServiceException;
import com.ecom.servicelocations.repository.RentalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests d'API de service-locations. Les clients OpenFeign (service-flotte, service-utilisateurs)
 * sont simulés : les tests ne dépendent ni d'Eureka, ni des autres services, ni de MySQL (H2 en mémoire).
 */
@SpringBootTest
@AutoConfigureMockMvc
class RentalControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    RentalRepository repository;

    @MockitoBean
    FlotteClient flotteClient;

    @MockitoBean
    UtilisateurClient utilisateurClient;

    private static final String EMAIL = "salma@bikeflow.com";

    private static final String CREATE_BODY = """
            {"vehicleId": 1, "userEmail": "salma@bikeflow.com", "stationDepart": 100}""";

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        // Par défaut : tout existe et tout est disponible / éligible
        when(flotteClient.getVehicle(anyLong())).thenAnswer(inv ->
                new VehicleDto(inv.getArgument(0), "VELO", "V-001", 40, "DISPONIBLE"));
        when(flotteClient.getStation(anyLong())).thenAnswer(inv ->
                new StationDto(inv.getArgument(0), "Station Test", "1 rue du Test", 10, 5));
        when(utilisateurClient.getAllUsers()).thenReturn(List.of(
                new UserDto(7L, "Salma", EMAIL, "CB_VISA_4242", false, true),
                new UserDto(8L, "Ali", "ali@bikeflow.com", "CB_VISA_4242", false, true)));
        when(utilisateurClient.getEligibility(anyLong())).thenReturn(
                new UserEligibilityDto(7L, true, false, true, false, "Utilisateur éligible"));
        when(utilisateurClient.getInvoices(anyLong())).thenReturn(List.of());
    }

    private long idOf(String json) {
        return Long.parseLong(json.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private long createRental() throws Exception {
        String json = mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return idOf(json);
    }

    // ---------- cas valides ----------

    @Test
    void create_returns201_andStatusReservee() throws Exception {
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.statut").value("RESERVEE"))
                .andExpect(jsonPath("$.vehicleId").value(1))
                .andExpect(jsonPath("$.userEmail").value(EMAIL));
    }

    @Test
    void fullLifecycle_reservee_to_terminee_withAmount() throws Exception {
        long id = createRental();

        mvc.perform(post("/api/rentals/{id}/start", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_COURS"))
                .andExpect(jsonPath("$.dateDebut").exists());

        mvc.perform(post("/api/rentals/{id}/finish", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stationArrive\": 200, \"kmParcourus\": 12.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.montant").value(25.0))
                .andExpect(jsonPath("$.stationArrive").value(200));
    }

    @Test
    void getByUser_returnsHistory() throws Exception {
        createRental();
        mvc.perform(get("/api/rentals/user/{userEmail}", "Salma@BikeFlow.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    // ---------- erreurs de validation (400) ----------

    @Test
    void create_withMissingFields_returns400() throws Exception {
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details", hasSize(3)));
    }

    @Test
    void create_withInvalidEmail_returns400() throws Exception {
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\": 1, \"userEmail\": \"pas-un-email\", \"stationDepart\": 100}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void finish_withNegativeKm_returns400() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        mvc.perform(post("/api/rentals/{id}/finish", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stationArrive\": 200, \"kmParcourus\": -3}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getById_withNonNumericId_returns400() throws Exception {
        mvc.perform(get("/api/rentals/abc")).andExpect(status().isBadRequest());
    }

    @Test
    void patchStatus_invalidValue_returns400() throws Exception {
        long id = createRental();
        mvc.perform(patch("/api/rentals/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\": \"BIDON\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- ressources inexistantes (404) ----------

    @Test
    void getById_unknown_returns404() throws Exception {
        mvc.perform(get("/api/rentals/{id}", 9999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Location introuvable : id=9999"));
    }

    @Test
    void start_unknown_returns404() throws Exception {
        mvc.perform(post("/api/rentals/{id}/start", 9999)).andExpect(status().isNotFound());
    }

    // ---------- règles de gestion (409) ----------

    @Test
    void create_sameVehicleTwice_returns409() throws Exception {
        createRental();
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void finish_beforeStart_returns409() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/finish", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stationArrive\": 200, \"kmParcourus\": 5}"))
                .andExpect(status().isConflict());
    }

    @Test
    void start_twice_returns409() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isConflict());
    }

    @Test
    void patchStatus_toTerminee_returns409() throws Exception {
        long id = createRental();
        mvc.perform(patch("/api/rentals/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\": \"TERMINEE\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void patchStatus_enCoursToEnRetard_ok() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        mvc.perform(patch("/api/rentals/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\": \"EN_RETARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_RETARD"));
    }

    // ---------- CRUD : PUT et DELETE ----------

    @Test
    void put_reservation_updatesFields() throws Exception {
        long id = createRental();
        mvc.perform(put("/api/rentals/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\": 2, \"userEmail\": \"ali@bikeflow.com\", \"stationDepart\": 101}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vehicleId").value(2))
                .andExpect(jsonPath("$.userEmail").value("ali@bikeflow.com"))
                .andExpect(jsonPath("$.stationDepart").value(101))
                .andExpect(jsonPath("$.statut").value("RESERVEE"));
    }

    @Test
    void put_unknown_returns404() throws Exception {
        mvc.perform(put("/api/rentals/{id}", 9999).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void put_invalidBody_returns400() throws Exception {
        long id = createRental();
        mvc.perform(put("/api/rentals/{id}", id).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void put_afterStart_returns409() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        mvc.perform(put("/api/rentals/{id}", id).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void delete_reservation_returns204_thenGetReturns404() throws Exception {
        long id = createRental();
        mvc.perform(delete("/api/rentals/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/rentals/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void delete_unknown_returns404() throws Exception {
        mvc.perform(delete("/api/rentals/{id}", 9999)).andExpect(status().isNotFound());
    }

    @Test
    void delete_afterStart_returns409() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        mvc.perform(delete("/api/rentals/{id}", id)).andExpect(status().isConflict());
    }

    // ---------- V4 : références distantes (OpenFeign) ----------

    @Test
    void create_vehicleNotFoundInFlotte_returns404() throws Exception {
        when(flotteClient.getVehicle(anyLong())).thenThrow(new RemoteResourceNotFoundException("absent"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Véhicule introuvable dans service-flotte : id=1"));
        assertEquals(0, repository.count());
    }

    @Test
    void create_vehicleNotAvailable_returns409() throws Exception {
        when(flotteClient.getVehicle(anyLong())).thenAnswer(inv ->
                new VehicleDto(inv.getArgument(0), "VELO", "V-001", 40, "EN_MAINTENANCE"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict());
        assertEquals(0, repository.count());
    }

    @Test
    void create_stationNotFound_returns404() throws Exception {
        when(flotteClient.getStation(anyLong())).thenThrow(new RemoteResourceNotFoundException("absente"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Station introuvable dans service-flotte : id=100"));
    }

    @Test
    void create_userNotFound_returns404() throws Exception {
        when(utilisateurClient.getAllUsers()).thenReturn(List.of());
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound());
        assertEquals(0, repository.count());
    }

    @Test
    void create_flotteUnavailable_returns503() throws Exception {
        when(flotteClient.getVehicle(anyLong())).thenThrow(new RemoteServiceException("service-flotte indisponible"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isServiceUnavailable());
        assertEquals(0, repository.count());
    }

    @Test
    void create_userNotEligible_returns409_withReason() throws Exception {
        when(utilisateurClient.getEligibility(anyLong())).thenReturn(
                new UserEligibilityDto(7L, false, true, true, false, "Compte suspendu"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Utilisateur non éligible à la location : Compte suspendu"));
        assertEquals(0, repository.count());
    }

    @Test
    void create_userWithUnpaidInvoice_returns409() throws Exception {
        when(utilisateurClient.getEligibility(anyLong())).thenReturn(
                new UserEligibilityDto(7L, false, false, true, true, "Facture impayee detectee"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict());
        assertEquals(0, repository.count());
    }

    @Test
    void create_eligibilityCheckUnavailable_returns503() throws Exception {
        when(utilisateurClient.getEligibility(anyLong())).thenThrow(new RemoteServiceException("service-utilisateurs indisponible"));
        mvc.perform(post("/api/rentals").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isServiceUnavailable());
        assertEquals(0, repository.count());
    }

    @Test
    void put_userNotEligible_returns409() throws Exception {
        long id = createRental();
        when(utilisateurClient.getEligibility(anyLong())).thenReturn(
                new UserEligibilityDto(8L, false, true, true, false, "Compte suspendu"));
        mvc.perform(put("/api/rentals/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\": 2, \"userEmail\": \"ali@bikeflow.com\", \"stationDepart\": 101}"))
                .andExpect(status().isConflict());
    }

    @Test
    void start_userNotEligible_returns409_andStaysReservee() throws Exception {
        long id = createRental();
        when(utilisateurClient.getEligibility(anyLong())).thenReturn(
                new UserEligibilityDto(7L, false, true, true, true, "Facture impayée"));
        mvc.perform(post("/api/rentals/{id}/start", id))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/rentals/{id}", id))
                .andExpect(jsonPath("$.statut").value("RESERVEE"));
    }

    @Test
    void start_utilisateursUnavailable_returns503_andStaysReservee() throws Exception {
        long id = createRental();
        when(utilisateurClient.getAllUsers()).thenThrow(new RemoteServiceException("service-utilisateurs indisponible"));
        mvc.perform(post("/api/rentals/{id}/start", id))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/rentals/{id}", id))
                .andExpect(jsonPath("$.statut").value("RESERVEE"));
    }

    @Test
    void finish_arrivalStationNotFound_returns404() throws Exception {
        long id = createRental();
        mvc.perform(post("/api/rentals/{id}/start", id)).andExpect(status().isOk());
        when(flotteClient.getStation(anyLong())).thenThrow(new RemoteResourceNotFoundException("absente"));
        mvc.perform(post("/api/rentals/{id}/finish", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stationArrive\": 200, \"kmParcourus\": 5}"))
                .andExpect(status().isNotFound());
    }

    // ---------- V4 : consultation enrichie ----------

    @Test
    void details_aggregatesDataFromOtherServices() throws Exception {
        long id = createRental();
        mvc.perform(get("/api/rentals/{id}/details", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rental.id").value(id))
                .andExpect(jsonPath("$.vehicle.statut").value("DISPONIBLE"))
                .andExpect(jsonPath("$.vehicle.immatriculation").value("V-001"))
                .andExpect(jsonPath("$.stationDepart.nom").value("Station Test"))
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andExpect(jsonPath("$.user.nom").value("Salma"))
                .andExpect(jsonPath("$.invoice").doesNotExist());   // pas encore facturée
    }

    @Test
    void details_includesInvoice_whenRentalIsInvoiced() throws Exception {
        long id = createRental();
        when(utilisateurClient.getInvoices(anyLong())).thenReturn(List.of(
                new InvoiceDto(3L, 999L, 7L, 10.0, "2026-11-01", "2026-12-01", "PAYEE"),     // autre location
                new InvoiceDto(5L, id, 7L, 25.0, "2026-11-29", "2026-12-29", "EN_ATTENTE")));
        mvc.perform(get("/api/rentals/{id}/details", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.id").value(5))
                .andExpect(jsonPath("$.invoice.rentalId").value(id))
                .andExpect(jsonPath("$.invoice.montant").value(25.0))
                .andExpect(jsonPath("$.invoice.statut").value("EN_ATTENTE"));
    }

    @Test
    void details_invoicesUnavailable_returns503() throws Exception {
        long id = createRental();
        when(utilisateurClient.getInvoices(anyLong())).thenThrow(new RemoteServiceException("service-utilisateurs indisponible"));
        mvc.perform(get("/api/rentals/{id}/details", id))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void details_unknownRental_returns404() throws Exception {
        mvc.perform(get("/api/rentals/{id}/details", 9999)).andExpect(status().isNotFound());
    }

    // ---------- V4 : idempotence des créations ----------

    @Test
    void create_sameIdempotencyKeyTwice_createsOnlyOneRental() throws Exception {
        String first = mvc.perform(post("/api/rentals").header("Idempotency-Key", "cle-001")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replay"))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/rentals").header("Idempotency-Key", "cle-001")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.id").value(idOf(first)));

        assertEquals(1, repository.count());
    }
}
