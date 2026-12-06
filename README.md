# E-commerce backend: event-driven microservices

[![user-service](https://github.com/TawheedJR/ecommerce-event-driven-microservices/actions/workflows/user-service.yml/badge.svg)](https://github.com/TawheedJR/ecommerce-event-driven-microservices/actions/workflows/user-service.yml)

An Amazon-style shop backend split into five Spring Boot services behind an API gateway. The services keep their own data, call each other over HTTP (OpenFeign) where an answer is needed now, and publish events on RabbitMQ for everything else. An order runs as a saga: payment and shipping each report back, and a failure in either step rolls the order back.

This is a fork of [yoyo12tech/14-ENGAZ-Amazon](https://github.com/yoyo12tech/14-ENGAZ-Amazon), a team project from my studies at the German University in Cairo (spring 2026). I owned the **user service**. The [fixes in this fork](#changes-in-this-fork) are listed below.

## Architecture

```
                         ┌──────────────┐
          client ──────► │ API gateway  │  :8080  checks the JWT, routes by path
                         └──────┬───────┘
        ┌──────────────┬────────┼─────────────┬──────────────┐
        ▼              ▼        ▼             ▼              ▼
   user-service  product-service  order-service  shipping-service  billing-service
     :8081          :8082           :8083          :8084              :8085
        │              │              │              │                  │
        └──────────────┴──── RabbitMQ events (saga, notifications) ─────┘
```

| Service | Path | Own data | Also uses |
|---|---|---|---|
| user | `/api/users`, `/api/auth` | PostgreSQL (users, addresses) | MongoDB (login and account activity), Redis (cache) |
| product | `/api/products` | PostgreSQL | Elasticsearch (search), MongoDB, Redis |
| order | `/api/orders` | PostgreSQL | Neo4j (recommendations), MongoDB, Redis |
| shipping | `/api/shipments` | PostgreSQL | Cassandra (tracking history), MongoDB, Redis |
| billing | `/api/transactions` | PostgreSQL | MongoDB, Redis |

- **Contracts.** `contracts/` holds the event classes, the DTOs and the Feign clients that the services share. There are 16 events, such as `OrderPlacedEvent`, `PaymentFailedEvent`, `ShipmentCreatedEvent` and `UserDeactivatedEvent`.
- **Design patterns.**
  - Chain of Responsibility for the authentication steps: extract the token, check the signature, load the user, check the role.
  - Observer for audit logging to MongoDB and Redis.
  - Strategy for refunds.
  - A singleton for the JWT configuration.
- **Running it.**
  - Docker Compose for local runs.
  - Kubernetes manifests in `k8s/`.
  - Prometheus, Loki and Grafana for metrics and logs (`k8s/monitoring/`).

Stack: Java 25, Spring Boot 4, Spring Cloud OpenFeign and Gateway, Spring Data (JPA, MongoDB, Redis, Neo4j, Cassandra, Elasticsearch), RabbitMQ, JJWT, Maven.

## My part: the user service

- **Registration and login.** Passwords are hashed with BCrypt, and the service issues JWTs. Login answers 401 for both an unknown email and a wrong password, so it doesn't reveal which accounts exist.
- **Profiles and shipping addresses.** The profile endpoint shows a user's addresses. Setting a default address unsets the others.
- **Calls to the order service.** These replace the old SQL joins across service databases:
  - order summary
  - active-order check before deactivation
  - "users who speak X with at least N delivered orders"
- **RabbitMQ events.** The service publishes `UserRegistered` and `UserDeactivated`.
- **Activity feed.** It's paged from MongoDB and cached in Redis for 5 minutes.

## Running it

You need Docker. To build and run the tests without Docker, you need JDK 25 and Maven.

```bash
cp .env.example .env        # then put real values in .env
docker compose up -d --build
```

The gateway listens on http://localhost:8080. Every service also has its own port (8081 to 8085) and a `/health` endpoint.

```bash
curl -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
     -d '{"name":"Test","email":"test@example.com","password":"Passw0rd!"}'
```

### Configuration

No passwords or keys are stored in the code. Every service reads them from environment variables, and `docker compose` loads them from `.env`, which git ignores. [.env.example](.env.example) lists them all.

The services refuse to start without `JWT_SECRET`. A default signing key in the source would let anyone forge tokens.

### Kubernetes

Replace every `CHANGE_ME` in `k8s/secrets/` first. For example:

```bash
kubectl create secret generic jwt-secret -n amazon --from-literal=jwt-secret="$(openssl rand -base64 32)"
```

Then apply the namespace, secrets, configmaps, statefulsets, services, deployments and the gateway.

## Tests

```bash
mvn test
```

- **Unit tests** run anywhere and need no database:
  - `UserServiceTest`: login, updates, the language and minimum-orders search, and 404s
  - `UserAccessRulesTest`: who may call which user endpoint
  - `OrderReadServiceTest`: the batch order count
- **Start-up tests.** Each service's `*ApplicationTests` starts the whole service, so it needs the databases. Start the stack, then run `INTEGRATION_TESTS=true mvn test`.

## Changes in this fork

Compared with the team repository at the end of the course:

**Security**
- **Admin self-promotion.** `PUT /api/users/{id}` copied `role` and `status` from the request body, so any user could make themselves an admin or undo their own deactivation. Those fields now change only through the admin-only role endpoint and the deactivate endpoint.
- **Deactivated accounts.** They could still log in and use their tokens. They're now refused at login and by the user service's token filter.
- **Listing other users.** Any logged-in user could list or search all users, including emails and phones. Those endpoints and the top-buyers report are now admin-only.
- **Hardcoded secrets.** The JWT signing key and every database and broker password were written into the source, `application.yml`, docker-compose and the Kubernetes files. They now come from `.env` or Kubernetes secrets.
- **Kubernetes Redis.** In Kubernetes, Redis ran without a password while the services sent one. Redis now requires the same password the services use.
- **Automatic repository endpoints.** Every service includes Spring Data REST, which by default publishes each database repository as a web endpoint (`/users`, `/orders`, ...). Through `/users`, any logged-in customer could list all users, give themselves the ADMIN role, and delete other accounts, which went around every check in the controllers. Repositories are now published only when marked with `@RepositoryRestResource`, and none are.
- **Duplicate JWT filter.** The user service's JWT filter was registered twice: inside Spring Security and again as a plain servlet filter. It now runs only inside Spring Security.

**Correctness**
- **Language and minimum-orders search.** It loaded every user and called the order service once per user. It now filters by language in PostgreSQL and asks order-service for all counts in one call (`POST /api/orders/users/delivered-counts`).
- **Users without a phone.** Creating one could fail with "phone already in use", and updating one could crash with a NullPointerException.
- **404s.** Two "user not found" cases returned 500 instead of 404.

**Repository**
- Added this README, `.env.example` and the unit tests above.
- Removed the course grader's cache files and script.

### Known limitations

- **Top-buyers report.** It still makes two billing calls per user. A proper fix needs a batch endpoint in the billing service.
- **Other services and deactivated users.** The other services check tokens on their own, so a deactivated user's existing token keeps working there until it expires (24 hours).

## Team

Built by Team 14 (ENGAZ). The service owners are listed in [team.json](team.json), and the full history is in the [original repository](https://github.com/yoyo12tech/14-ENGAZ-Amazon).
