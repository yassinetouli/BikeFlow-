# service-locations (service principal) — V1 à V4

Gère le cycle de vie des locations : `RESERVEE → EN_COURS → TERMINEE` (ou `EN_RETARD`).
Port **8082** · Base **bikeflow_locations** (MySQL, Database per Service) · Nom Eureka : **service-locations**

## Rôle dans l'architecture
- **Eureka** : le service s'enregistre sous `service-locations` ; la Gateway le joint via `lb://service-locations`.
- **Config Server (V3)** : `application.properties` ne contient que le nom et `spring.config.import=configserver:http://localhost:8888` ;
  le reste vient de `Depot_config/service-locations.properties`. Sans Config Server, le service refuse de démarrer (fail fast).
- **OpenFeign (V4)** : appels synchrones typés vers
  - `service-flotte` : `GET /api/vehicles/{id}`, `GET /api/stations/{id}`
  - `service-utilisateurs` : `GET /api/users` (recherche par email), `GET /api/users/{id}/eligibilite`, `GET /api/users/{id}/invoices`

## Règles appliquées avant enregistrement (V4)
| Opération | Vérifications distantes | Échec |
|---|---|---|
| Réserver (POST) | véhicule existe et `DISPONIBLE`, station de départ existe, utilisateur existe **et éligible** (compte non suspendu, moyen de paiement valide, aucun impayé) | 404 / 409 / 503 |
| Démarrer (start) | éligibilité revérifiée au départ (elle a pu changer depuis la réservation) | 409 / 503 (reste RESERVEE) |
| Terminer (finish) | station d'arrivée existe | 404 / 503 |
| Modifier (PUT) | mêmes vérifications que la réservation | 404 / 409 / 503 |

Codes : **404** ressource absente · **409** refus métier · **503** service distant indisponible.

## Idempotence
`POST /api/rentals` accepte l'en-tête `Idempotency-Key`. Même clé = même location renvoyée (**201** + en-tête `Idempotent-Replay: true`,
convention commune aux services BikeFlow), aucun doublon créé (clé unique en base).

## Consultation enrichie
`GET /api/rentals/{id}/details` renvoie un DTO composé : la location + le véhicule + les stations (service-flotte)
+ l'utilisateur + sa **facture** (service-utilisateurs, `GET /api/users/{id}/invoices` filtré sur la location ; `null` tant que la location n'est pas facturée).

## Démarrage (ordre)
1. MySQL : `docker compose up -d` (racine du dépôt)
2. Eureka (8761) → 3. Config Server (8888) → 4. service-utilisateurs (8081) → 5. service-flotte (8083)
6. **service-locations** (`./mvnw spring-boot:run`) → 7. Gateway (8080) — accès par routage dynamique : `http://localhost:8080/service-locations/api/rentals`

Variable d'environnement MySQL : `DB_PASSWORD` (défaut `123456`).

## Tests
- `./mvnw test` : 39 tests MockMvc (H2 en mémoire, clients Feign simulés, Eureka et Config Server désactivés).
- Postman : `postman/service-locations.postman_collection.json` — Runner dans l'ordre 0, A à G, Z (66 requêtes avec tests : préparation, dossiers A à G, nettoyage).

## Endpoints
| Méthode | URL | Description | Codes |
|---|---|---|---|
| POST | /api/rentals | Réserver (en-tête `Idempotency-Key` optionnel) | 201 (y compris rejeu), 400, 404, 409, 503 |
| GET | /api/rentals | Lister | 200 |
| GET | /api/rentals/{id} | Consulter | 200, 400, 404 |
| GET | /api/rentals/{id}/details | Consultation enrichie (Feign) | 200, 404, 503 |
| GET | /api/rentals/user/{userEmail} | Historique d'un utilisateur | 200 |
| PUT | /api/rentals/{id} | Modifier une réservation | 200, 400, 404, 409, 503 |
| DELETE | /api/rentals/{id} | Annuler une réservation | 204, 404, 409 |
| POST | /api/rentals/{id}/start | Démarrer | 200, 404, 409, 503 |
| POST | /api/rentals/{id}/finish | Terminer (montant = km × tarif) | 200, 400, 404, 409, 503 |
| PATCH | /api/rentals/{id}/status | RESERVEE→EN_COURS, EN_COURS→EN_RETARD | 200, 400, 404, 409, 503 |
