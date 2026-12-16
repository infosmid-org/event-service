# Stack

**For the agent:** read before writing code. This file is the AI Unified Process record of the technical layers,
independent of how the team documents its architecture. The Layers table says which layer skill builds and tests
each technical layer: `/use-case-implement` runs the Skill column bottom-up, `/use-case-test` runs the Test skill
column from the integration layer up, and `/use-case-coverage` searches for the markers in the last table.

**Last updated:** 2026-12-16

## Layers

| Layer       | Technology | Skill | Test skill | Location |
|-------------|------------|-------|------------|----------|
| Migration   | – (the MVP has no database) | – | – | – |
| Persistence | Event registry loaded from an application resource and kept in memory. Apache Pulsar client for the event log (durable subscriptions), the status topics and the audit topic | – | – | `core`: `org.infosmid.event.core.registry`; `service`: `org.infosmid.event.pulsar` |
| Service     | Spring Boot services. The service and the library keep the whole registry in memory. The listener of UC-004 uses the Pulsar client consumer | `spring-service` | `spring-service-test` | `service`: `org.infosmid.event.service`; `core`: `org.infosmid.event.listener` (the listener of UC-004) |
| API         | Spring Boot web (REST): publish an event (UC-002), list the event types (UC-001) and read the index status (UC-008). UC-004 is a library and has no REST layer | `spring-rest` | `spring-rest-test` | `service`: `org.infosmid.event.api` |
| UI          | – | – | – | – |
| E2E         | – | – | – | – |

**Observability:** The service and the library of UC-004 use Micrometer with OpenTelemetry. Micrometer records the metrics and the timers of each operation. The OpenTelemetry bridge exports them with the traces. This applies to all layers above and to FR-128, FR-129 and NFR-019. No layer skill covers observability, so `/use-case-implement` builds it from its own knowledge.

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

**Testcontainers:** A test that uses Testcontainers is an integration test. This includes indirect use, for example through `TestcontainersConfiguration`.

- End the name of the test class with `IT`, for example `UC001<Name>ApiIT` or `UC001<Name>ServiceIT`.
- Do not end the name with `Test` or `Tests`, because Maven Surefire then runs the class as a unit test.
- This rule replaces the class names of the test skills and of the Markers table.
- Maven Failsafe runs the class in `./mvnw verify`.
- Make sure that the `pom.xml` of the module declares `maven-failsafe-plugin`. At this time, `client`, `core` and `service` declare it.

## Event registry

The MVP has one registry implementation. The service and the library each load the event types from an application resource at start. Each keeps them in memory, and a publish or a listener reads memory only (FR-029).

- The module `core` holds the code that loads the resource, because the client and the service share it.
- The service and the library use the resource of the same release (OQ-287).
- The library does not call the service to read the event types.
- Each entry has the version 1.

A database registry is deferred (FR-130).

## Module layout

Maven multi-module build with the parent `org.infosmid:event-service-parent`, Spring Boot 4.0.x and Java 25.
The artifact name of the `service` module is `event-service-api`.
Each other artifact name is `event-service-` and the directory name.

| Module    | Contents | Depends on | Root package |
|-----------|----------|------------|--------------|
| `model`   | The interfaces that the client, the core and the service share | – | `org.infosmid.event.model` |
| `core`    | All functions that the client and the service share, for example the load of the event registry. It also holds the listener of UC-004 in `org.infosmid.event.listener` | `model` | `org.infosmid.event.core` |
| `client`  | The library of the Subscriber. It has no code of its own yet. The listener of UC-004 is in `core` | `core` | `org.infosmid.event.client` |
| `service` | The Spring Boot application. It accepts events with HTTP and publishes them with Spring Pulsar | `core` | `org.infosmid.event` |

The `service` module has these packages:

- `api`: REST controllers and DTOs.
- `service`: registry service with the in-memory registry and publish logic.
- `registry`: not used in the MVP.
- `pulsar`: access to the event log, its durable subscriptions and the status topics.

The integration tests are the `*IT` classes. Maven Failsafe runs them in `./mvnw verify`.
They use Testcontainers with these images:

- Apache Pulsar 5.0.1, in `client`, `core` and `service`.
- Elasticsearch 9.2, in `core` and `service`.
- Toxiproxy 2.12, in `core`, for the broker failures of UC-004.

## API contract

REST over JSON for these operations:

- publish an event (UC-002)
- list the event types (UC-001)
- read the index status (UC-008)

The base path and the error format (RFC 9457 Problem Details) are not fixed yet.
The operations of UC-003 are deferred.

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
| Service | spring-service | Code | `// UC-XXX BR-YYY:` directly above the service method or guard clause that enforces the rule         |
| Service | spring-service | Code | `UC-XXX` in the Javadoc of the public service method that realizes a step or an alternative flow     |
| Service | spring-service | Name | `<Entity>Service` classes annotated `@Service`; domain exceptions `<Reason>Exception`                 |
| Service | spring-service-test | Test | `@UseCase(id = "UC-XXX", scenario = "…", businessRules = {"BR-YYY"}, requirements = {"NFR-XXX"})` on every service test method   |
| Service | spring-service-test | Name | `UC<id><Name>ServiceIT` (Testcontainers; see the rule above), for example `UC004EstablishAsynchEventListenerServiceIT` |
| API   | spring-rest | Code | `UC-XXX` in the Javadoc of the `@RestController` handler method that realizes a step or an alternative flow |
| API   | spring-rest | Code | `// UC-XXX BR-YYY:` directly above a request DTO constraint that repeats a rule the service enforces        |
| API   | spring-rest | Name | `<Entity>Controller` classes annotated `@RestController`; `<Entity>Request` / `<Entity>Response` records     |
| API   | spring-rest-test | Test | `@UseCase(id = "UC-XXX", scenario = "…", businessRules = {"BR-YYY"}, requirements = {"NFR-XXX"})` on every API test method     |
| API   | spring-rest-test | Name | `UC<id><Name>ApiTest`, or `UC<id><Name>ApiIT` for live-server tests run by Failsafe                |
