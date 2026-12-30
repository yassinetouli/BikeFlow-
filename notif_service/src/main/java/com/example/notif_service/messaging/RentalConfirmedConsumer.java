package com.example.notif_service.messaging;

import com.ecom.contratevenement.RentalConfirmed;
import com.example.notif_service.dto.Notif_EmailDTO;
import com.example.notif_service.model.NotificationDelivery;
import com.example.notif_service.repository.NotificationDeliveryRepository;
import com.example.notif_service.service.NotificationService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class RentalConfirmedConsumer {
    private final NotificationDeliveryRepository repository;
    private final NotificationService notificationService;

    public RentalConfirmedConsumer(NotificationDeliveryRepository repository,
                                   NotificationService notificationService) {
        this.repository = repository;
        this.notificationService = notificationService;
    }

    @RabbitListener(queues = "saga.notif-service.rental.confirmed")
    @Transactional
    public void receive(RentalConfirmed event) {
        String eventId = event.envelope().eventId();
        var existing = repository.findById(eventId).orElse(null);
        if (existing != null && existing.isSent()) {
            return;
        }

        NotificationDelivery delivery = existing == null
                ? repository.save(new NotificationDelivery(eventId))
                : existing;

        Notif_EmailDTO.NotificationEmailDto notification =
                new Notif_EmailDTO.NotificationEmailDto(
                        event.payload().userEmail(),
                        "Location BikeFlow confirme",
                        "Votre location " + event.payload().rentalId()
                                + " a été confirmée.");

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        notificationService.envoyerEmail(notification);
                        delivery.markSent();
                        repository.save(delivery);
                    }
                });
    }
}
