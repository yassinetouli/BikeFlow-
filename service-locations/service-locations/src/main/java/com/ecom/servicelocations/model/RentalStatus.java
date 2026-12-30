package com.ecom.servicelocations.model;

/** Cycle de vie d'une location : RESERVEE -> EN_COURS -> TERMINEE (ou EN_RETARD). */
public enum RentalStatus {
    EN_ATTENTE_UTILISATEUR,
    EN_ATTENTE_VEHICULE,
    ANNULEE,
    CONFIRMEE,
    RESERVEE,
    EN_COURS,
    TERMINEE,
    EN_RETARD
}
