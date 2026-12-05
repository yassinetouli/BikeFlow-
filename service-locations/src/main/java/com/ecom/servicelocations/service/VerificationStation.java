package com.ecom.servicelocations.service;

import com.ecom.servicelocations.client.FlotteClient;
import com.ecom.servicelocations.exception.BusinessException;
import com.ecom.servicelocations.exception.ResourceNotFoundException;
import com.ecom.servicelocations.exception.ServiceIndisponibleException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Validation inter-services des stations de depart et d'arrivee via service-flotte (V4).
 */
@Service
public class VerificationStation {

    private static final Logger log = LoggerFactory.getLogger(VerificationStation.class);

    private final FlotteClient flotteClient;

    public VerificationStation(FlotteClient flotteClient) {
        this.flotteClient = flotteClient;
    }

    public Map<String, Object> verifierStationDepart(Long stationId) {
        return getStation(stationId, "Station de depart");
    }

    public Map<String, Object> verifierStationArrivee(Long stationId) {
        Map<String, Object> station = getStation(stationId, "Station d'arrivee");
        Object placesLibresObj = station.get("placesLibres");
        if (placesLibresObj instanceof Number places && places.intValue() <= 0) {
            throw new BusinessException("Impossible de restituer : la station " + stationId + " n'a plus de place libre");
        }
        return station;
    }

    private Map<String, Object> getStation(Long stationId, String libelle) {
        try {
            return flotteClient.getStationById(stationId);
        } catch (FeignException ex) {
            if (ex.status() == 404) {
                throw new ResourceNotFoundException(libelle + " " + stationId + " introuvable dans service-flotte");
            }
            log.warn("service-flotte injoignable pour station {} : {}", stationId, ex.getMessage());
            throw new ServiceIndisponibleException("Validation inter-services impossible : service-flotte ne repond pas");
        } catch (Exception ex) {
            log.warn("service-flotte injoignable pour station {} : {}", stationId, ex.getMessage());
            throw new ServiceIndisponibleException("Validation inter-services impossible : service-flotte ne repond pas");
        }
    }
}
