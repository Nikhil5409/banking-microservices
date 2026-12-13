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
| auth-service | 8081 | Register / login, issues JWTs | ⏳ |
| account-service | 8082 | Bank accounts, balances | ⏳ |
| transaction-service | 8083 | Deposit, withdraw, transfer | ⏳ |
| notification-service | 8084 | Kafka consumer for transaction events | ⏳ |

## Running locally

Requirements: Java 21. Maven is not needed; the project ships with the Maven wrapper.

```bash
./mvnw clean package
```

Start the services in this order, each in its own terminal:

```bash
./mvnw -pl discovery-server spring-boot:run
./mvnw -pl config-server spring-boot:run
```

- Eureka dashboard: http://localhost:8761
- Config for a service: http://localhost:8888/{service-name}/default

## Roadmap

- [x] Project setup, Eureka, Config Server
- [ ] Auth service with JWT
- [ ] API Gateway
- [ ] Account service (with ownership checks)
- [ ] Transaction service + circuit breaker
- [ ] Kafka notifications
- [ ] Tests and CI (GitHub Actions)
- [ ] Docker Compose
- [ ] React frontend
