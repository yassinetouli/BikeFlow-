package com.ecom.servicelocations.exception;

/** Ressource référencée introuvable dans un autre service -> HTTP 404. */
public class RemoteResourceNotFoundException extends RuntimeException {
    public RemoteResourceNotFoundException(String message) {
        super(message);
    }
}
