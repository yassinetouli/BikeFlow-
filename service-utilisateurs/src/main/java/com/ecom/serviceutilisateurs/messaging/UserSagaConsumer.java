package com.ecom.serviceutilisateurs.messaging;

import com.ecom.contratevenement.EnvelopeEvenement;
import com.ecom.contratevenement.RentalCreated;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.UserRejected;
import com.ecom.contratevenement.UserValidated;
import com.ecom.serviceutilisateurs.dto.UserEligibilityDTO;
import com.ecom.serviceutilisateurs.entity.User;
import com.ecom.serviceutilisateurs.repository.UserRepository;
import com.ecom.serviceutilisateurs.service.UserService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
public class UserSagaConsumer {
    private final UserRepository userRepository;
    private final UserService userService;
    private final RabbitTemplate rabbitTemplate;

    public UserSagaConsumer(UserRepository userRepository,
                            UserService userService,
                            RabbitTemplate rabbitTemplate) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = "saga.service-utilisateurs.rental.created")
    public void validate(RentalCreated event) {
        RentalPayload source = event.payload();
        User user = userRepository.findByEmail(source.userEmail()).orElse(null);
        if (user == null) {
            publishRejected(event.envelope(), source, "Utilisateur introuvable");
            return;
        }

        UserEligibilityDTO eligibility = userService.checkEligibility(user.getId());
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(),
                1,
                Instant.now(),
                event.envelope().correlationId(),
                event.envelope().eventId());
        RentalPayload payload = new RentalPayload(
                source.rentalId(),
                user.getId(),
                user.getEmail(),
                source.vehicleId(),
                source.stationDepart(),
                source.stationArrive());

        if (!eligibility.isEligible()) {
            rabbitTemplate.convertAndSend("bikeflow.saga", "user.rejected",
                    new UserRejected(envelope, payload, eligibility.getMotif()));
        } else {
            rabbitTemplate.convertAndSend("bikeflow.saga", "user.validated",
                    new UserValidated(envelope, payload));
        }
    }

    private void publishRejected(EnvelopeEvenement sourceEnvelope,
                                 RentalPayload source,
                                 String reason) {
        EnvelopeEvenement envelope = new EnvelopeEvenement(
                UUID.randomUUID().toString(), 1, Instant.now(),
                sourceEnvelope.correlationId(), sourceEnvelope.eventId());
        rabbitTemplate.convertAndSend("bikeflow.saga", "user.rejected",
                new UserRejected(envelope, source, reason));
    }
}
