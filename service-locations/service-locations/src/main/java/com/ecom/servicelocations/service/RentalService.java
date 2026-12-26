package com.ecom.servicelocations.service;

import com.ecom.servicelocations.client.dto.InvoiceDto;
import com.ecom.servicelocations.client.dto.StationDto;
import com.ecom.servicelocations.client.dto.UserDto;
import com.ecom.servicelocations.client.dto.UserEligibilityDto;
import com.ecom.servicelocations.client.dto.VehicleDto;
import com.ecom.servicelocations.dto.RentalCreateRequest;
import com.ecom.servicelocations.dto.RentalDetailsResponse;
import com.ecom.servicelocations.dto.RentalFinishRequest;
import com.ecom.servicelocations.dto.RentalResponse;
import com.ecom.servicelocations.dto.RentalStatusUpdateRequest;
import com.ecom.servicelocations.exception.BusinessException;
import com.ecom.servicelocations.exception.ResourceNotFoundException;
import com.ecom.servicelocations.model.Rental;
import com.ecom.servicelocations.model.RentalStatus;
import com.ecom.servicelocations.repository.RentalRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.ecom.contratevenement.EnvelopeEvenement;
import com.ecom.contratevenement.RentalCreated;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.RentalCancelled;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;

@Service
@Transactional
public class RentalService {

    /** Statuts pour lesquels le véhicule est considéré comme occupé (RG-04). */
    private static final Set<RentalStatus> ACTIVE = EnumSet.of(
            RentalStatus.EN_ATTENTE_UTILISATEUR,
            RentalStatus.EN_ATTENTE_VEHICULE,
            RentalStatus.RESERVEE,
            RentalStatus.CONFIRMEE,
            RentalStatus.EN_COURS,
            RentalStatus.EN_RETARD);

    private final RentalRepository repository;
    private final RemoteReferenceService remote;
    private final BigDecimal tarifParKm;
    private final RabbitTemplate rabbitTemplate;

    public RentalService(RentalRepository repository,
                         RemoteReferenceService remote,
                         @Value("${rental.tarif-par-km:2.00}") BigDecimal tarifParKm,
                         RabbitTemplate rabbitTemplate) {
        this.repository = repository;
        this.remote = remote;
        this.tarifParKm = tarifParKm;
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * BF-07 : réserver() -> location RESERVEE, après vérification des références distantes
     * (véhicule disponible, stations, utilisateur existant ET éligible).
     * Idempotence : avec la même clé (en-tête Idempotency-Key), la location déjà créée est renvoyée.
     */
    public CreationResult reserver(RentalCreateRequest request, String idempotencyKey) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (key != null) {
            Optional<Rental> existing = repository.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return new CreationResult(RentalResponse.from(existing.get()), false);
            }
        }
        String email = normalize(request.userEmail());
        Rental rental = Rental.reserver(request.vehicleId(), email, request.stationDepart());
        rental.setIdempotencyKey(key);
        rental.setCorrelationId(UUID.randomUUID().toString());
        Rental saved = repository.save(rental);
        publishRentalCreated(saved);
        return new CreationResult(RentalResponse.from(saved), true);
    }

    /** BF-13 : consultation d'une location. */
    @Transactional(readOnly = true)
    public RentalResponse getById(Long id) {
        return RentalResponse.from(findOrThrow(id));
    }

    /** Consultation enrichie : agrège véhicule, stations, utilisateur et facture via OpenFeign. */
    @Transactional(readOnly = true)
    public RentalDetailsResponse getDetails(Long id) {
        Rental rental = findOrThrow(id);
        VehicleDto vehicle = remote.getVehicle(rental.getVehicleId());
        StationDto depart = remote.getStation(rental.getStationDepart());
        StationDto arrivee = rental.getStationArrive() == null ? null : remote.getStation(rental.getStationArrive());
        UserDto user = remote.getUserByEmail(rental.getUserEmail());
        InvoiceDto invoice = remote.findInvoiceForRental(user.id(), rental.getId());
        return new RentalDetailsResponse(RentalResponse.from(rental), vehicle, depart, arrivee, user, invoice);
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

    /** PUT : modification d'une réservation (RESERVEE uniquement), références revérifiées. */
    public RentalResponse update(Long id, RentalCreateRequest request) {
        Rental rental = findOrThrow(id);
        rental.verifierModifiable();
        String email = normalize(request.userEmail());
        if (!rental.getVehicleId().equals(request.vehicleId())
                && repository.existsByVehicleIdAndStatutIn(request.vehicleId(), ACTIVE)) {
            throw new BusinessException(
                    "Le véhicule " + request.vehicleId() + " est déjà associé à une location active");
        }
        validerReferences(request.vehicleId(), request.stationDepart(), email);
        rental.modifier(request.vehicleId(), email, request.stationDepart());
        return RentalResponse.from(repository.save(rental));
    }

    /**
     * DELETE : suppression = annulation d'une réservation.
     * Une location démarrée ou terminée est conservée (historique, facturation) : 409.
     */
    public void delete(Long id) {
        Rental rental = findOrThrow(id);
        if (!rental.estAnnulable()) {
            throw new BusinessException(
                    "Impossible de supprimer une location au statut " + rental.getStatut()
                            + " : seule une réservation (RESERVEE) peut être annulée");
        }
        int updated = repository.transition(
                rental.getId(),
                EnumSet.of(RentalStatus.EN_ATTENTE_UTILISATEUR,
                        RentalStatus.EN_ATTENTE_VEHICULE,
                        RentalStatus.CONFIRMEE,
                        RentalStatus.RESERVEE),
                RentalStatus.ANNULEE);
        if (updated == 0) {
            throw new BusinessException("Impossible d'annuler cette location");
        }
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                rental.getCorrelationId(), null);
        RentalPayload payload = new RentalPayload(
                rental.getId(), null, rental.getUserEmail(),
                rental.getVehicleId(), rental.getStationDepart(), rental.getStationArrive());
        RentalCancelled cancelled = new RentalCancelled(envelope, payload, "Annulation demandee");
        publishAfterCommit(() -> rabbitTemplate.convertAndSend(
                "bikeflow.saga", "rental.cancelled", cancelled));
    }

    /** BF-08 / BF-09 : demarrer() -> RESERVEE -> EN_COURS, après vérification de l'éligibilité de l'utilisateur. */
    public RentalResponse demarrer(Long id) {
        Rental rental = findOrThrow(id);
        startRental(rental);
        return RentalResponse.from(repository.save(rental));
    }

    /** BF-10 : terminer() -> TERMINEE, avec calcul du montant (RG-09). */
    public RentalResponse terminer(Long id, RentalFinishRequest request) {
        Rental rental = findOrThrow(id);
        rental.verifierTerminable();
        remote.getStation(request.stationArrive());   // la station d'arrivée doit exister dans service-flotte
        rental.terminer(request.stationArrive(), request.kmParcourus(), computeAmount(request.kmParcourus()));
        return RentalResponse.from(repository.save(rental));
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
            case EN_COURS -> startRental(rental);
            case EN_RETARD -> rental.marquerEnRetard();
            case TERMINEE -> throw new BusinessException(
                    "Utiliser POST /api/rentals/{id}/finish pour terminer une location");
            default -> throw new BusinessException(
                    "Transition interdite : " + rental.getStatut() + " -> " + target);
        }
        return RentalResponse.from(repository.save(rental));
    }

    // ------------------------------------------------------------------ helpers

    /** Revérifie l'éligibilité au moment du départ (elle a pu changer depuis la réservation), puis démarre. */
    private void startRental(Rental rental) {
        if (rental.getStatut() == RentalStatus.RESERVEE) {
            verifierEligibilite(remote.getUserByEmail(rental.getUserEmail()));
        }
        rental.demarrer();
    }

    /**
     * RG-03 : l'utilisateur doit avoir un moyen de paiement valide, ne pas être suspendu et n'avoir aucun impayé.
     * Ces trois contrôles sont faits par service-utilisateurs (GET /api/users/{id}/eligibilite).
     */
    private void verifierEligibilite(UserDto user) {
        UserEligibilityDto eligibility = remote.getEligibility(user.id());
        if (!eligibility.eligible()) {
            throw new BusinessException("Utilisateur non éligible à la location : " + eligibility.motif());
        }
    }

    /** Existence des ressources référencées + règles métier associées (RG-02, RG-03). */
    private void validerReferences(Long vehicleId, Long stationDepart, String userEmail) {
        VehicleDto vehicle = remote.getVehicle(vehicleId);
        if (!"DISPONIBLE".equalsIgnoreCase(vehicle.statut())) {
            throw new BusinessException(
                    "Le véhicule " + vehicleId + " n'est pas disponible (statut : " + vehicle.statut() + ")");
        }
        remote.getStation(stationDepart);
        verifierEligibilite(remote.getUserByEmail(userEmail));
    }

    /** Grille tarifaire simple : km parcourus x tarif par km (à valider : point ouvert du cahier des charges). */
    private BigDecimal computeAmount(Double km) {
        return tarifParKm.multiply(BigDecimal.valueOf(km)).setScale(2, RoundingMode.HALF_UP);
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void publishRentalCreated(Rental rental) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(),
                1,
                Instant.now(),
                rental.getCorrelationId(),
                null);
        RentalPayload payload = new RentalPayload(
                rental.getId(),
                null,
                rental.getUserEmail(),
                rental.getVehicleId(),
                rental.getStationDepart(),
                rental.getStationArrive());
        RentalCreated event = new RentalCreated(envelope, payload);

        Runnable publish = () -> rabbitTemplate.convertAndSend(
                "bikeflow.saga", "rental.created", event);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish.run();
                        }
                    });
        } else {
            publish.run();
        }
    }

    private void publishAfterCommit(Runnable publish) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish.run();
                        }
                    });
        } else {
            publish.run();
        }
    }

    private Rental findOrThrow(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Location introuvable : id=" + id));
    }
}
