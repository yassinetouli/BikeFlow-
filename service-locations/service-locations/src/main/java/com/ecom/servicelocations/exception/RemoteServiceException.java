package com.ecom.servicelocations.exception;

/** Erreur de communication avec un autre service (indisponible, timeout, erreur 5xx) -> HTTP 503. */
public class RemoteServiceException extends RuntimeException {
    public RemoteServiceException(String message) {
        super(message);
    }

    public RemoteServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
