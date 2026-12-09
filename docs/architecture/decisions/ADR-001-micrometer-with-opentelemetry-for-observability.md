# ADR-001: Use Micrometer for observability with OpenTelemetry as the default delivery

**Status:** Accepted  
**Date:** 2026-12-09  
**Requirements:** C-020, NFR-019, NFR-020  

## Context

C-020 requires that the library of the Subscriber and the service use Micrometer with OpenTelemetry for observability. FR-128 requires an observability record for each execution of a use case. FR-129 requires that UC-008 publishes the ingestion time as observability data. NFR-019 requires the index delay of each topic as a metric with 1-minute resolution. NFR-020 requires an alert within 2 minutes when a sink stops. The deployments of the system differ in the back end that receives metrics and spans.

## Decision

The library and the service use Micrometer as the one interface for metrics and spans. Code does not call a vendor interface for observability.

OpenTelemetry is the default way to deliver metrics and spans. The default configuration exports them with OpenTelemetry.

A Spring profile selects an alternative way to deliver metrics and spans. Each profile changes the configuration only. It does not change the code that records the metrics and spans.

## Consequences

- The code stays the same when a deployment changes the back end. A profile gives the new delivery.
- The default needs no profile. A deployment with an OpenTelemetry collector works without extra configuration.
- A deployment that does not use OpenTelemetry needs a profile for its delivery. The team must test each profile.
- The Micrometer and OpenTelemetry dependencies are in the library of the Subscriber and in the service.
- Alternative considered: a direct use of the OpenTelemetry API. It ties the code to one back end, so the team did not choose it.
- C-020 names OpenTelemetry without a profile for alternatives. The wording of C-020 may need a change (`/requirements`).
