package com.ecom.serviceutilisateurs.resilience;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation de circuit breaker (jalon resilience, inspiree de Resilience4J).
 *
 * Elle marque la methode qui appelle un service distant (ici service-flotte) :
 * si le circuit est ouvert, l'appel est refuse immediatement (fail fast) et la
 * methode de secours ({@code fallbackMethod}) est invoquee.
 *
 * Attributs calques sur le PDF du cours (page 11) :
 *   name           : nom de l'instance de circuit breaker
 *   fallbackMethod : nom de la methode de secours dans la meme classe
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CircuitBreaker {

    String name() default "";

    String fallbackMethod() default "";
}
