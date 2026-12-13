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
| api-gateway | 8080 | Single entry point, JWT validation, routing | ✅ |
| auth-service | 8081 | Register / login, issues JWTs | ✅ |
| account-service | 8082 | Bank accounts, balances, ledger | ✅ |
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
./mvnw -pl api-gateway spring-boot:run
./mvnw -pl account-service spring-boot:run
```

- Eureka dashboard: http://localhost:8761
- Config for a service: http://localhost:8888/{service-name}/default
- All API calls go through the gateway: http://localhost:8080

## API Gateway

Every client request enters through the gateway on port 8080, which routes it to the right service through Eureka (`lb://SERVICE-NAME`).

| Path | Service |
|---|---|
| `/api/auth/**` | auth-service |
| `/api/accounts/**` | account-service |
| `/api/transactions/**` | transaction-service |
| `/api/notifications/**` | notification-service |

**Authentication at the edge.** A global filter checks the JWT once, here, so services don't each need to:

1. Any `X-User-*` headers sent by the client are removed, so identity can't be spoofed.
2. Paths containing `/internal/` return `403`; they are for service-to-service calls only.
3. `POST /api/auth/register` and `POST /api/auth/login` are public.
4. Everything else needs `Authorization: Bearer <token>`. The signature, expiry and issuer are checked, then the verified user is passed to the service as `X-User-Id`, `X-User-Name` and `X-User-Role`.

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"nikhil","password":"Secret123"}' | jq -r .accessToken)

curl localhost:8080/api/accounts -H "Authorization: Bearer $TOKEN"
```

CORS is configured once at the gateway; allowed origins come from `CORS_ALLOWED_ORIGINS` (default `http://localhost:5173`).

## Auth API

| Method | Path | Body | Success |
|---|---|---|---|
| POST | `/api/auth/register` | `{ "username", "email", "password" }` | `201` + JWT |
| POST | `/api/auth/login` | `{ "username", "password" }` | `200` + JWT |

```bash
curl -X POST localhost:8080/api/auth/register \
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

## Account API

Customer endpoints (through the gateway, Bearer token required). The owner always comes from the token, never from the request body.

| Method | Path | Body | Success |
|---|---|---|---|
| POST | `/api/accounts` | `{ "type": "SAVINGS" \| "CURRENT" }` | `201` new account, balance 0 |
| GET | `/api/accounts` | | `200` your accounts |
| GET | `/api/accounts/{number}` | | `200` one of your accounts |
| POST | `/api/accounts/{number}/freeze` | | `200` status `FROZEN` |
| POST | `/api/accounts/{number}/unfreeze` | | `200` status `ACTIVE` |

Internal endpoints, for other services only. They need `X-Internal-Api-Key` and are blocked at the gateway.

| Method | Path | Body |
|---|---|---|
| GET | `/api/accounts/internal/{number}` | — returns owner, status, currency |
| POST | `/api/accounts/internal/{number}/debit` | `{ "amount", "reference" }` |
| POST | `/api/accounts/internal/{number}/credit` | `{ "amount", "reference" }` |

**How money is kept correct**
- **Ownership:** every customer lookup is scoped to the caller. Another user's account returns `404`, the same as a missing one, so account numbers can't be probed.
- **Optimistic locking:** `accounts.version` (`@Version`) makes concurrent updates to one account conflict instead of overwriting each other. Debits and credits retry up to 3 times with random jitter, re-reading the balance, then return `409`. A test fires 20 simultaneous debits at one account and checks no money is lost or created.
- **Idempotency:** each debit/credit carries a caller-chosen `reference`. Repeating a request returns the original result with `replayed: true` and changes nothing; reusing a reference for a different change returns `409`.
- **Ledger:** every balance change is a row in `ledger_entries` with the balance after it, giving a full audit trail.
- **Rules on the entity:** no overdraft (`422`), only `ACTIVE` accounts move money (`409`), amounts are positive with at most 2 decimals, and the database itself rejects negative balances.

**Defense in depth**
- The gateway validates the JWT, and this service validates it **again**. A request that bypasses the gateway with forged `X-User-*` headers gets `401`, and an `X-User-Id` that disagrees with the token is rejected.
- Internal endpoints accept only the API key (compared in constant time); user tokens can't reach them, and the API key can't reach user endpoints.

## Roadmap

- [x] Project setup, Eureka, Config Server
- [x] Auth service with JWT
- [x] API Gateway
- [x] Account service (ownership checks, optimistic locking, idempotent ledger)
- [ ] Transaction service + circuit breaker
- [ ] Kafka notifications
- [ ] Tests and CI (GitHub Actions)
- [ ] Docker Compose
- [ ] React frontend
