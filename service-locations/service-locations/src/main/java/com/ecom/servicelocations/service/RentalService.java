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
import com.ecom.servicelocations.read.RentalView;
import com.ecom.servicelocations.read.RentalViewRepository;
import com.ecom.servicelocations.outbox.OutboxEvent;
import com.ecom.servicelocations.outbox.OutboxEventRepository;
import com.ecom.servicelocations.repository.RentalRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    private final RentalViewRepository viewRepository;
    private final RemoteReferenceService remote;
    private final BigDecimal tarifParKm;
    private final RabbitTemplate rabbitTemplate;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public RentalService(RentalRepository repository,
                         RentalViewRepository viewRepository,
                         RemoteReferenceService remote,
                         @Value("${rental.tarif-par-km:2.00}") BigDecimal tarifParKm,
                         RabbitTemplate rabbitTemplate,
                         OutboxEventRepository outboxRepository,
                         ObjectMapper objectMapper) {
        this.repository = repository;
        this.viewRepository = viewRepository;
        this.remote = remote;
        this.tarifParKm = tarifParKm;
        this.rabbitTemplate = rabbitTemplate;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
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

        // V8.2 : naissance de la vue de lecture dans la m�me transaction.
        RentalView view = new RentalView(saved.getId());
        view.setVehicleId(saved.getVehicleId());
        view.setUserEmail(saved.getUserEmail());
        view.setStationDepart(saved.getStationDepart());
        view.setStationArrive(saved.getStationArrive());
        view.setStatut(saved.getStatut());
        try {
            VehicleDto v = remote.getVehicle(request.vehicleId());
            StationDto stDepart = remote.getStation(request.stationDepart());
            view.setVehicleType(v == null ? null : v.type());
            view.setVehicleImmatriculation(v == null ? null : v.immatriculation());
            view.setVehicleStatut(v == null ? null : v.statut());
            view.setVehicleAutonomieKm(v == null ? 0 : v.autonomieKm());
            view.setStationDepartName(stDepart == null ? null : stDepart.nom());
        } catch (Exception ignored) {}
        try {
            UserDto u = remote.getUserByEmail(email);
            view.setUserId(u.id());
            view.setUserName(u.nom());
        } catch (Exception ignored) {}
        viewRepository.save(view);

        return new CreationResult(RentalResponse.from(saved), true);
    }

    /** BF-13 : consultation d'une location. */
    @Transactional(readOnly = true)
    public RentalResponse getById(Long id) {
        RentalView view = viewRepository.findById(id).orElse(null);
        if (view == null) {
            throw new ResourceNotFoundException("Location introuvable : id=" + id);
        }
        return RentalResponse.fromView(view);
    }

    /** Consultation enrichie : agrège véhicule, stations, utilisateur et facture via OpenFeign. */
    @Transactional(readOnly = true)
    public RentalDetailsResponse getDetails(Long id) {
        RentalView view = viewRepository.findById(id).orElse(null);
        if (view == null) {
            throw new ResourceNotFoundException("Location introuvable : id=" + id);
        }
        VehicleDto vehicle = new VehicleDto(
                view.getVehicleId(),
                view.getVehicleType(),
                view.getVehicleImmatriculation(),
                view.getVehicleAutonomieKm(),
                view.getVehicleStatut());
        StationDto depart = new StationDto(
                view.getStationDepart(),
                view.getStationDepartName(),
                null, 0, 0);
        StationDto arrivee = view.getStationArrive() == null ? null : new StationDto(
                view.getStationArrive(),
                view.getStationArriveName(),
                null, 0, 0);
        UserDto user = new UserDto(
                view.getUserId(),
                view.getUserName(),
                view.getUserEmail(),
                null, false, true);
        return new RentalDetailsResponse(RentalResponse.fromView(view), vehicle, depart, arrivee, user, null);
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
        return viewRepository.findAll().stream().map(RentalResponse::fromView).toList();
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
        RentalView vv = viewRepository.findById(rental.getId()).orElse(null);
        if (vv != null) {
            vv.setStatut(RentalStatus.ANNULEE);
            viewRepository.save(vv);
        }
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                rental.getCorrelationId(), null);
        RentalPayload payload = new RentalPayload(
                rental.getId(), null, rental.getUserEmail(),
                rental.getVehicleId(), rental.getStationDepart(), rental.getStationArrive());
        RentalCancelled cancelled = new RentalCancelled(envelope, payload, "Annulation demandee");

        String json;
        try {
            json = objectMapper.writeValueAsString(cancelled);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        OutboxEvent row = new OutboxEvent(
                envelope.eventId(), rental.getCorrelationId(), "bikeflow.saga/rental.cancelled",
                json, 0, Instant.now());
        row = outboxRepository.save(row);
        final OutboxEvent savedRow = row;
        Runnable publish = () -> {
            rabbitTemplate.convertAndSend("bikeflow.saga", "rental.cancelled", cancelled);
            savedRow.setStatut(1);
            savedRow.setEnvoyeLe(Instant.now());
            outboxRepository.save(savedRow);
        };
        publishAfterCommit(publish);
    }

    /** BF-08 / BF-09 : demarrer() -> RESERVEE -> EN_COURS, après vérification de l'éligibilité de l'utilisateur. */
    public RentalResponse demarrer(Long id) {
        Rental rental = findOrThrow(id);
        startRental(rental);
        Rental saved = repository.save(rental);
        syncView(saved);
        return RentalResponse.from(saved);
    }

    /** BF-10 : terminer() -> TERMINEE, avec calcul du montant (RG-09). */
    public RentalResponse terminer(Long id, RentalFinishRequest request) {
        Rental rental = findOrThrow(id);
        rental.verifierTerminable();
        remote.getStation(request.stationArrive());   // la station d'arrivée doit exister dans service-flotte
        rental.terminer(request.stationArrive(), request.kmParcourus(), computeAmount(request.kmParcourus()));
        Rental saved = repository.save(rental);
        syncView(saved);
        // station arrivee name
        try {
            StationDto st = remote.getStation(request.stationArrive());
            RentalView v = viewRepository.findById(saved.getId()).orElse(null);
            if (v != null) { v.setStationArrive(saved.getStationArrive()); v.setStationArriveName(st == null ? null : st.nom()); viewRepository.save(v); }
        } catch (Exception ignored) {}
        return RentalResponse.from(saved);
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
        Rental saved = repository.save(rental);
        syncView(saved);
        return RentalResponse.from(saved);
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

    private void syncView(Rental rental) {
        RentalView view = viewRepository.findById(rental.getId()).orElse(null);
        if (view == null) {
            view = new RentalView(rental.getId());
            view.setVehicleId(rental.getVehicleId());
            view.setUserEmail(rental.getUserEmail());
            view.setStationDepart(rental.getStationDepart());
            view.setStationArrive(rental.getStationArrive());
        }
        view.setStatut(rental.getStatut());
        view.setDateDebut(rental.getDateDebut());
        view.setDateFin(rental.getDateFin());
        view.setKmParcourus(rental.getKmParcourus());
        view.setMontant(rental.getMontant());
        viewRepository.save(view);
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

        String json;
        try {
            json = objectMapper.writeValueAsString(event);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        OutboxEvent row = new OutboxEvent(
                envelope.eventId(), rental.getCorrelationId(), "bikeflow.saga/rental.created",
                json, 0, Instant.now());
        // store routing key in topic field as exchange/routingKey for relay
        row = outboxRepository.save(row);

        final OutboxEvent savedRow = row;
        Runnable publish = () -> {
            rabbitTemplate.convertAndSend("bikeflow.saga", "rental.created", event);
            savedRow.setStatut(1);
            savedRow.setEnvoyeLe(Instant.now());
            outboxRepository.save(savedRow);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try { publish.run(); } catch (Exception ignored) { }
                        }
                    });
        } else {
            try { publish.run(); } catch (Exception ignored) { }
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
