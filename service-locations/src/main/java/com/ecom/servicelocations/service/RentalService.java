package com.ecom.servicelocations.service;

import com.ecom.servicelocations.client.FlotteClient;
import com.ecom.servicelocations.client.InvoiceClient;
import com.ecom.servicelocations.client.UserClient;
import com.ecom.servicelocations.dto.RentalCreateRequest;
import com.ecom.servicelocations.dto.RentalEnrichedResponse;
import com.ecom.servicelocations.dto.RentalFinishRequest;
import com.ecom.servicelocations.dto.RentalResponse;
import com.ecom.servicelocations.dto.RentalStatusUpdateRequest;
import com.ecom.servicelocations.exception.BusinessException;
import com.ecom.servicelocations.exception.ResourceNotFoundException;
import com.ecom.servicelocations.model.Rental;
import com.ecom.servicelocations.model.RentalStatus;
import com.ecom.servicelocations.repository.RentalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@Transactional
public class RentalService {

    private static final Logger log = LoggerFactory.getLogger(RentalService.class);

    /** Statuts pour lesquels le véhicule est considéré comme occupé (RG-04). */
    private static final Set<RentalStatus> ACTIVE = EnumSet.of(
            RentalStatus.RESERVEE, RentalStatus.EN_COURS, RentalStatus.EN_RETARD);

    private final RentalRepository repository;
    private final VerificationVehicule verificationVehicule;
    private final VerificationUtilisateur verificationUtilisateur;
    private final VerificationStation verificationStation;
    private final FlotteClient flotteClient;
    private final UserClient userClient;
    private final InvoiceClient invoiceClient;
    private final BigDecimal tarifParKm;

    public RentalService(RentalRepository repository,
                         VerificationVehicule verificationVehicule,
                         VerificationUtilisateur verificationUtilisateur,
                         VerificationStation verificationStation,
                         FlotteClient flotteClient,
                         UserClient userClient,
                         InvoiceClient invoiceClient,
                         @Value("${rental.tarif-par-km:2.00}") BigDecimal tarifParKm) {
        this.repository = repository;
        this.verificationVehicule = verificationVehicule;
        this.verificationUtilisateur = verificationUtilisateur;
        this.verificationStation = verificationStation;
        this.flotteClient = flotteClient;
        this.userClient = userClient;
        this.invoiceClient = invoiceClient;
        this.tarifParKm = tarifParKm;
    }

    /** BF-07 : réserver() -> location au statut RESERVEE. */
    public RentalResponse reserver(RentalCreateRequest request) {
        // 1. Validation inter-services véhicule (service-flotte)
        verificationVehicule.verifierDisponibilite(request.vehicleId());

        // 2. Validation inter-services utilisateur (service-utilisateurs) : compte actif, moyen de paiement, pas d'impayés
        verificationUtilisateur.verifierEligibilite(request.userEmail());

        // 3. Validation inter-services station départ (service-flotte)
        verificationStation.verifierStationDepart(request.stationDepart());

        // 4. Vérification d'unicité de location active
        if (repository.existsByVehicleIdAndStatutIn(request.vehicleId(), ACTIVE)) {
            throw new BusinessException(
                    "Le véhicule " + request.vehicleId() + " est déjà associé à une location active");
        }

        Rental rental = Rental.reserver(request.vehicleId(), normalize(request.userEmail()), request.stationDepart());
        return RentalResponse.from(repository.save(rental));
    }

    /** BF-13 : consultation d'une location. */
    @Transactional(readOnly = true)
    public RentalResponse getById(Long id) {
        return RentalResponse.from(findOrThrow(id));
    }

    /** BF-13 : historique des locations d'un utilisateur (identifié par son email). */
    @Transactional(readOnly = true)
    public List<RentalResponse> getByUser(String userEmail) {
        return repository.findByUserEmailOrderByIdDesc(normalize(userEmail)).stream()
                .map(RentalResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RentalResponse> getAll() {
        return repository.findAll().stream().map(RentalResponse::from).toList();
    }

    /** BF-09 : demarrer() -> RESERVEE -> EN_COURS. */
    public RentalResponse demarrer(Long id) {
        Rental rental = findOrThrow(id);
        rental.demarrer();
        return RentalResponse.from(repository.save(rental));
    }

    /** BF-10 : terminer() -> TERMINEE, avec calcul du montant (RG-09) et génération de facture. */
    public RentalResponse terminer(Long id, RentalFinishRequest request) {
        Rental rental = findOrThrow(id);

        // Validation station d'arrivée (service-flotte) : vérifie existence et places libres
        verificationStation.verifierStationArrivee(request.stationArrive());

        BigDecimal montant = computeAmount(request.kmParcourus());
        rental.terminer(request.stationArrive(), request.kmParcourus(), montant);
        Rental saved = repository.save(rental);

        // Facturation automatique (service-utilisateurs)
        genererFactureAutomatique(saved, montant);

        return RentalResponse.from(saved);
    }

    /**
     * BF-13 enrichi : Consultation complète agrégeant la location, l'utilisateur (service-utilisateurs),
     * le véhicule et les stations (service-flotte), et la facture (service-utilisateurs).
     */
    @Transactional(readOnly = true)
    public RentalEnrichedResponse getEnriched(Long id) {
        Rental rental = findOrThrow(id);
        RentalResponse rentalDto = RentalResponse.from(rental);

        Map<String, Object> user = safeCall(() -> userClient.getUserByEmail(rental.getUserEmail()));
        Map<String, Object> vehicle = safeCall(() -> flotteClient.getVehicleById(rental.getVehicleId()));
        Map<String, Object> stationDepart = safeCall(() -> flotteClient.getStationById(rental.getStationDepart()));
        Map<String, Object> stationArrive = rental.getStationArrive() != null
                ? safeCall(() -> flotteClient.getStationById(rental.getStationArrive()))
                : null;
        Map<String, Object> invoice = safeCall(() -> invoiceClient.getInvoiceByRentalId(rental.getId()));

        return new RentalEnrichedResponse(rentalDto, user, vehicle, stationDepart, stationArrive, invoice);
    }

    /**
     * Mise à jour manuelle du statut (PATCH). Transitions autorisées :
     * RESERVEE -> EN_COURS, EN_COURS -> EN_RETARD.
     * TERMINEE doit passer par /finish (stationArrive + km obligatoires).
     */
    public RentalResponse updateStatus(Long id, RentalStatusUpdateRequest request) {
        Rental rental = findOrThrow(id);
        RentalStatus target = request.statut();
        switch (target) {
            case EN_COURS -> rental.demarrer();
            case EN_RETARD -> rental.marquerEnRetard();
            case TERMINEE -> throw new BusinessException(
                    "Utiliser POST /api/rentals/{id}/finish pour terminer une location");
            default -> throw new BusinessException(
                    "Transition interdite : " + rental.getStatut() + " -> " + target);
        }
        return RentalResponse.from(repository.save(rental));
    }

    private void genererFactureAutomatique(Rental rental, BigDecimal montant) {
        try {
            Map<String, Object> user = userClient.getUserByEmail(rental.getUserEmail());
            if (user != null && user.get("id") != null) {
                Long userId = Long.valueOf(user.get("id").toString());
                Map<String, Object> invoiceReq = new LinkedHashMap<>();
                invoiceReq.put("rentalId", rental.getId());
                invoiceReq.put("userId", userId);
                invoiceReq.put("montant", montant.doubleValue());
                invoiceReq.put("date", LocalDate.now().toString());
                invoiceReq.put("echeance", LocalDate.now().plusDays(30).toString());
                invoiceReq.put("statut", "NON_PAYEE");
                invoiceClient.createInvoice(invoiceReq);
                log.info("Facture generee avec succes pour la location {}", rental.getId());
            }
        } catch (Exception ex) {
            log.warn("Impossible de generer automatiquement la facture pour la location {} : {}", rental.getId(), ex.getMessage());
        }
    }

    private <T> T safeCall(FeignSupplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception ex) {
            log.debug("Appel Feign non bloquant echoue : {}", ex.getMessage());
            return null;
        }
    }

    @FunctionalInterface
    private interface FeignSupplier<T> {
        T get();
    }

    /** Grille tarifaire simple : km parcourus x tarif par km. */
    private BigDecimal computeAmount(Double km) {
        return tarifParKm.multiply(BigDecimal.valueOf(km)).setScale(2, RoundingMode.HALF_UP);
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private Rental findOrThrow(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Location introuvable : id=" + id));
    }
}
