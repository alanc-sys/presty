# Presty Backend

Personal lending tracking backend built with **Java 21**, **Spring Boot 3**, **Spring Modulith**, **PostgreSQL**, and **Flyway**.

## Tech Stack
- **Language / Framework:** Java 21, Spring Boot 3.4, Maven
- **Architecture:** Modular Monolith (`Spring Modulith` + `ArchUnit`) + Domain Knowledge Graph (`docs/domain-graph/`)
- **Database:** PostgreSQL 16 + Flyway versioned migrations
- **Auth & Docs:** Spring Security (JWT) + SpringDoc OpenAPI (Swagger UI)
- **Testing:** JUnit 5, ArchUnit, Spring Modulith Test, Testcontainers (PostgreSQL)

## Local Development

1. Start PostgreSQL:
   ```bash
   docker compose up -d
   ```
2. Run verification suite (unit, architecture, domain-graph integrity & integration tests):
   ```bash
   ./mvnw verify
   ```
3. Run the application locally:
   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```
4. Swagger UI will be available at `http://localhost:8080/swagger-ui.html`.

## Domain Graph
See [`docs/domain-graph/README.md`](docs/domain-graph/README.md) and [`AGENTS.md`](AGENTS.md) for the domain graph conventions and architecture invariants.
