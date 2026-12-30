package com.ecom.servicelocations.messaging;

import com.ecom.contratevenement.RentalCancelled;
import com.ecom.contratevenement.RentalPayload;
import com.ecom.contratevenement.UserRejected;
import com.ecom.contratevenement.UserValidated;
import com.ecom.contratevenement.VehicleRejected;
import com.ecom.contratevenement.VehicleReserved;
import com.ecom.servicelocations.model.RentalStatus;
import com.ecom.servicelocations.read.RentalView;
import com.ecom.servicelocations.read.RentalViewRepository;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RentalProjectionConsumer {

    private final RentalViewRepository viewRepository;

    public RentalProjectionConsumer(RentalViewRepository viewRepository) {
        this.viewRepository = viewRepository;
    }

    private RentalView loadOrCreate(RentalPayload payload) {
        RentalView view = viewRepository.findById(payload.rentalId()).orElse(null);
        if (view == null) {
            view = new RentalView(payload.rentalId());
            view.setUserEmail(payload.userEmail());
            view.setVehicleId(payload.vehicleId());
            view.setStationDepart(payload.stationDepart());
            view.setStationArrive(payload.stationArrive());
        }
        return view;
    }

    @RabbitListener(queues = "saga.service-locations-projection.user.validated")
    @Transactional
    public void onUserValidated(UserValidated event) {
        RentalView view = loadOrCreate(event.payload());
        view.setUserId(event.payload().userId());
        view.setUserName(event.clientName());
        view.setUserEmail(event.payload().userEmail());
        view.setStatut(RentalStatus.EN_ATTENTE_VEHICULE);
        viewRepository.save(view);
    }

    @RabbitListener(queues = "saga.service-locations-projection.user.rejected")
    @Transactional
    public void onUserRejected(UserRejected event) {
        RentalView view = loadOrCreate(event.payload());
        view.setStatut(RentalStatus.ANNULEE);
        viewRepository.save(view);
    }

    @RabbitListener(queues = "saga.service-locations-projection.vehicle.reserved")
    @Transactional
    public void onVehicleReserved(VehicleReserved event) {
        RentalView view = loadOrCreate(event.payload());
        view.setVehicleType(event.vehicleType());
        view.setVehicleImmatriculation(event.vehicleImmatriculation());
        view.setVehicleStatut("EN_LOCATION");
        view.setStatut(RentalStatus.CONFIRMEE);
        viewRepository.save(view);
    }

    @RabbitListener(queues = "saga.service-locations-projection.vehicle.rejected")
    @Transactional
    public void onVehicleRejected(VehicleRejected event) {
        RentalView view = loadOrCreate(event.payload());
        view.setVehicleType(event.vehicleType());
        view.setVehicleImmatriculation(event.vehicleImmatriculation());
        view.setStatut(RentalStatus.ANNULEE);
        viewRepository.save(view);
    }

    @RabbitListener(queues = "saga.service-locations-projection.rental.cancelled")
    @Transactional
    public void onRentalCancelled(RentalCancelled event) {
        RentalView view = loadOrCreate(event.payload());
        view.setStatut(RentalStatus.ANNULEE);
        viewRepository.save(view);
    }
}
