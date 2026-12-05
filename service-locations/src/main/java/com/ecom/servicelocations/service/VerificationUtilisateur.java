package com.ecom.servicelocations.service;

import com.ecom.servicelocations.client.UserClient;
import com.ecom.servicelocations.exception.BusinessException;
import com.ecom.servicelocations.exception.ResourceNotFoundException;
import com.ecom.servicelocations.exception.ServiceIndisponibleException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Validation inter-services (V4) : verifie aupres de service-utilisateurs que
 * l'utilisateur existe, que son compte n'est pas suspendu, qu'il a un moyen de
 * paiement et aucun impaye.
 */
@Service
public class VerificationUtilisateur {

    private static final Logger log = LoggerFactory.getLogger(VerificationUtilisateur.class);

    private final UserClient userClient;

    public VerificationUtilisateur(UserClient userClient) {
        this.userClient = userClient;
    }

    public Map<String, Object> verifierEligibilite(String email) {
        Map<String, Object> eligibilite;
        try {
            eligibilite = userClient.checkEligibilityByEmail(email);
        } catch (FeignException ex) {
            if (ex.status() == 404) {
                throw new ResourceNotFoundException("Utilisateur avec l'email " + email + " introuvable");
            }
            log.warn("service-utilisateurs injoignable : {}", ex.getMessage());
            throw new ServiceIndisponibleException("Validation inter-services impossible : service-utilisateurs ne repond pas");
        } catch (Exception ex) {
            log.warn("service-utilisateurs injoignable : {}", ex.getMessage());
            throw new ServiceIndisponibleException("Validation inter-services impossible : service-utilisateurs ne repond pas");
        }

        Object eligible = eligibilite.get("eligible");
        if (!Boolean.TRUE.equals(eligible)) {
            Object motif = eligibilite.get("motif");
            throw new BusinessException("Location refusee pour " + email + " : " + (motif != null ? motif : "compte non eligible"));
        }
        return eligibilite;
    }
}
