# Banking Microservices

A banking backend built with **Spring Boot 3.5**, **Spring Cloud 2025** and **Java 21**, split into independently deployable services.

> 🚧 Work in progress. Services are added one at a time; see the roadmap below.

## Architecture

```
                ┌──────────────────┐
  client ─────► │   API Gateway    │  (JWT validation, routing)
                └────────┬─────────┘
                         │
     ┌───────────┬───────┴──────┬───────────────┐
     ▼           ▼              ▼               ▼
  auth-service  account-service  transaction-service  notification-service
                         │
        ┌────────────────┴────────────────┐
        ▼                                 ▼
  discovery-server (Eureka)        config-server (central config)
```

## Services

| Service | Port | Purpose | Status |
|---|---|---|---|
| discovery-server | 8761 | Eureka service registry | ✅ |
| config-server | 8888 | Centralised configuration for all services | ✅ |
| api-gateway | 8080 | Single entry point, JWT validation, routing | ⏳ |
| auth-service | 8081 | Register / login, issues JWTs | ✅ |
| account-service | 8082 | Bank accounts, balances | ⏳ |
| transaction-service | 8083 | Deposit, withdraw, transfer | ⏳ |
| notification-service | 8084 | Kafka consumer for transaction events | ⏳ |

## Running locally

Requirements: Java 21 and MySQL 8+. Maven is not needed; the project ships with the Maven wrapper.

```bash
./mvnw clean verify      # builds everything and runs all tests (tests use in-memory H2)
```

Secrets are never committed. Copy `.env.example` to `.env`, fill it in, and load it into your shell:

```bash
cp .env.example .env
export $(grep -v '^#' .env | xargs)
```

Start the services in this order, each in its own terminal:

```bash
./mvnw -pl discovery-server spring-boot:run
./mvnw -pl config-server spring-boot:run
./mvnw -pl auth-service spring-boot:run
```

- Eureka dashboard: http://localhost:8761
- Config for a service: http://localhost:8888/{service-name}/default

## Auth API

| Method | Path | Body | Success |
|---|---|---|---|
| POST | `/api/auth/register` | `{ "username", "email", "password" }` | `201` + JWT |
| POST | `/api/auth/login` | `{ "username", "password" }` | `200` + JWT |

```bash
curl -X POST localhost:8081/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"nikhil","email":"nikhil@example.com","password":"Secret123"}'
```

```json
{ "accessToken": "eyJhbGciOi...", "tokenType": "Bearer", "expiresIn": 3600, "username": "nikhil", "role": "CUSTOMER" }
```

Errors use RFC 9457 problem details: `400` with per-field messages, `409` for a taken username or email, and `401` with the same message for a wrong password or an unknown user.

**Security notes**
- Passwords are hashed with BCrypt; plain-text passwords are never stored or logged.
- Public sign-up can only create `CUSTOMER` accounts.
- The JWT signing key comes from `JWT_SECRET` and the service refuses to start without a key of at least 256 bits.
- The schema is managed by Flyway migrations; Hibernate only validates it.

## Roadmap

- [x] Project setup, Eureka, Config Server
- [x] Auth service with JWT
- [ ] API Gateway
- [ ] Account service (with ownership checks)
- [ ] Transaction service + circuit breaker
- [ ] Kafka notifications
- [ ] Tests and CI (GitHub Actions)
- [ ] Docker Compose
- [ ] React frontend
