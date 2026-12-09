# Stack

**For the agent:** read before writing code. This file is the AI Unified Process record of the technical layers,
independent of how the team documents its architecture. The Layers table says which layer skill builds and tests
each technical layer: `/use-case-implement` runs the Skill column bottom-up, `/use-case-test` runs the Test skill
column from the integration layer up, and `/use-case-coverage` searches for the markers in the last table.

**Last updated:** 2026-12-09

## Layers

| Layer       | Technology | Skill | Test skill | Location |
|-------------|------------|-------|------------|----------|
| Migration   | – (JDBC registry profile creates its own table by schema script; no migration skill) | – | – | `src/main/resources` |
| Persistence | Spring Data repositories for the event registry: JDBC, MongoDB or Neo4j (profile), plus a read-only registry loaded from a JSON file. Apache Pulsar client for the event log (durable subscriptions) and the status topics | – | – | `org.infosmid.event.registry`, `org.infosmid.event.pulsar` |
| Service     | Spring Boot services; the whole registry is loaded and kept in memory | `spring-service` | `spring-service-test` | `org.infosmid.event.service` |
| API         | Spring Boot web (REST), used by UC-002 (publish) and UC-003 (subscribe, receive, acknowledge, discard or fail events). UC-004 is a library in the service of the Subscriber and has no REST layer | `spring-rest` | `spring-rest-test` | `org.infosmid.event.api` |
| UI          | – | – | – | – |
| E2E         | – | – | – | – |

**Observability:** The service and the library of UC-004 use Micrometer with OpenTelemetry. Micrometer records the metrics and the timers of each operation. The OpenTelemetry bridge exports them with the traces. This applies to all layers above and to FR-128, FR-129 and NFR-019. The place where the observability record is published is open (OQ-239). No layer skill covers observability, so `/use-case-implement` builds it from its own knowledge.

**Integration layer:**

| Use case offered through | Tested in | Test skill |
|--------------------------|-----------|------------|
| API                      | API       | `spring-rest-test` |
| Service                  | Service   | `spring-service-test` |

A layer the project does not have is marked `–` in every column. The Integration layer table keeps only the rows of
the entry layers the project has, and its Test skill column names what the Layers table names for that layer. A use
case is tested in the first row its `**Layers:**` line names, or in the first row when it has no such line. That
layer's tests run in process and exercise every layer below it, so `/use-case-test` runs its test skill and the ones
above it and writes no tests of their own for the layers below unless a run names them
(`/use-case-test UC-001 persistence`).

## Registry implementations

Chosen by Spring profile. One profile is active at a time. Each loads the whole registry into memory at start and
keeps it current on every write; a query or a send reads memory only.

| Profile    | Backing store | Writable | Notes |
|------------|---------------|----------|-------|
| `jdbc`     | Relational database, Spring Data JDBC | Yes | Simple CRUD repository |
| `mongodb`  | MongoDB, Spring Data MongoDB | Yes | Simple CRUD repository |
| `neo4j`    | Neo4j, Spring Data Neo4j | Yes | Simple CRUD repository |
| `readonly` | None. Loads from a JSON file that the configuration names before start | No | Registry changes are rejected; no backing store is used |

## Module layout

Flat single Maven module `org.infosmid:event-service`, Java 25, root package `org.infosmid.event`.

- `api`: REST controllers and DTOs.
- `service`: registry service with the in-memory registry, query planning, publish and query logic.
- `registry`: the registry store port and one adapter per profile.
- `pulsar`: access to the event log, its durable subscriptions and the status topics.

## API contract

REST over JSON for UC-002 and UC-003. UC-003 has operations to subscribe and receive events, to acknowledge them, and to discard or fail them. Base path and the error format (RFC 9457 Problem Details) are not fixed yet;
see `docs/open_questions.md` OQ-040.

## Commands

| Purpose            | Command |
|--------------------|---------|
| Build              | `./mvnw verify` |
| Unit tests         | `./mvnw test` |
| Integration tests  | `./mvnw verify` |
| End-to-end tests   | – |

## Markers

Each layer skill keeps its own rows here: on every run it checks that the rows for its layer match its marker
reference and corrects them. Do not edit the rows by hand; rerun the layer skill instead.

| Layer | Skill | Kind | Marker to grep for |
|-------|-------|------|--------------------|
| All   | –     | Code | `// UC-XXX BR-YYY:` directly above the method, query condition, or validator that enforces the rule |
