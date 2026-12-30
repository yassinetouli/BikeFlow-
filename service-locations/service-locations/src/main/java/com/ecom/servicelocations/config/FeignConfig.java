package com.ecom.servicelocations.config;

import com.ecom.servicelocations.exception.RemoteResourceNotFoundException;
import com.ecom.servicelocations.exception.RemoteServiceException;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Traduit les réponses d'erreur HTTP des autres services en exceptions métier typées. */
@Configuration
public class FeignConfig {

    @Bean
    public ErrorDecoder feignErrorDecoder() {
        return (methodKey, response) -> {
            String cible = methodKey.contains("#") ? methodKey.substring(0, methodKey.indexOf('#')) : methodKey;
            if (response.status() == 404) {
                return new RemoteResourceNotFoundException("Ressource introuvable (" + cible + ")");
            }
            return new RemoteServiceException(
                    "Erreur de communication avec " + cible + " (HTTP " + response.status() + ")");
        };
    }
}
