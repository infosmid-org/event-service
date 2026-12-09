# Use Case: Examine Events and Deliveries

## Overview

**Use Case ID:** UC-007  
**Use Case Name:** Examine Events and Deliveries  
**Primary Actor:** Auditor  
**Goal:** Examine an event, the history of its deliveries, and the changes of event types and subscriptions, as evidence of what happened  
**Trigger:** Auditor queries the index for events, for the deliveries of an event, or for changes  
**Status:** Draft  

**Requirements:** [FR-015, FR-035, FR-036, FR-037, FR-038, FR-090, FR-124, FR-125, FR-127, FR-128, NFR-003, NFR-008, C-018, C-020](../requirements.md)

Elasticsearch is an external system with its own API and its own user interface. The Auditor uses them to query the indexes. The service has no entry point for this use case (BR-006).

## Preconditions

- Auditor has a read-only user on the indexes
- The indexes hold the copies of the events and of the event deliveries (UC-008) and the audit records of the changes of event types and subscriptions (UC-001 BR-016, UC-003 BR-015)

## Main Success Scenario

1. Auditor queries the index directly for events by event identity, event type, correlation identity, property value or a period of time.
2. Elasticsearch checks that the user of Auditor has read permission on the index.
3. Elasticsearch selects the events that match from the index.
4. Elasticsearch shows the metadata of each event, with its payload when the event type is not regulated (BR-004).
5. Auditor queries the index for the event deliveries of one event.
6. Elasticsearch shows the event deliveries of the event in the order of their status time. Each one has its status, its subscriber, its subscription, its attempt and its reason.
7. Auditor queries the event type change index or the subscription change index for the changes of an event type or of a subscription.
8. Elasticsearch shows the records in the order of their timestamp. Each one has its identity, its timestamp, its change type and the event type or the subscription as JSON.

## Alternative Flows

### A1: Auditor Is Not Permitted

**Trigger:** The user of Auditor has no read permission on the index (step 2)  
**Flow:**

1. Elasticsearch refuses the query.
2. Use case ends.

### A2: No Event Matches

**Trigger:** The index holds no event that matches (step 3)  
**Flow:**

1. Elasticsearch shows an empty answer.
2. Use case ends.

### A3: Event Is Not Yet in the Index

**Trigger:** Auditor asks for an event that the log accepted within the freshness limit of 5 seconds and the index does not hold yet (step 3, BR-010)  
**Flow:**

1. Elasticsearch shows an empty answer.
2. Auditor asks again after the freshness limit.
3. Use case ends.

### A4: Event Has No Deliveries

**Trigger:** The index holds no event delivery for the event (step 6)  
**Flow:**

1. Elasticsearch shows that the event has no delivery yet.
2. Use case ends.

### A5: No Change Record Matches

**Trigger:** The audit index holds no record for the event type or the subscription (step 8)  
**Flow:**

1. Elasticsearch shows that the audit trail holds no change for it.
2. Use case ends.

## Postconditions

### Success Postconditions

- Auditor has seen the metadata of the matching events, the history of the deliveries of the chosen event, and the changes of the chosen event type or subscription
- The event log, the index and the event deliveries are not changed

### Failure Postconditions

- _None — the use case changes no data._

## Business Rules

### BR-001: Index for Audit Only

The index serves the examination of events and deliveries. The query service does not read it to determine the state of an event (C-018).

### BR-002: One Document per Event

The index holds one document for each event identity. A second copy of an event overwrites its document.

### BR-003: Payload Not Selected

The index keeps the payload and does not select on it. A property comparison is an exact comparison on the flattened property set. The Auditor provides the criteria of the search. Nothing but the read-only user limits them, so the criteria of step 1 are a convention and not a control (OQ-200).

### BR-004: Regulated Payload Never in the Index

The index holds no payload for an event of an event type with the indicator 'regulated-payload'. The payload exists only in the event log. The Auditor cannot query it (OQ-203). The index shows the replication status of such an event in the same way as for any other event (UC-008).

### BR-005: Read Only

Auditor reads the indexes and changes nothing in them or in the event log.

### BR-006: Direct Read Access

The Auditor sends each query to the configured Elasticsearch with a read-only user. The service serves no query on the index and has no interface for the examination. Elasticsearch is an external system with an API and a user interface, and the Auditor uses them (OQ-235). The service builds no layer for this use case. The index status of UC-008 reports the URL of Elasticsearch, the topics and the latest ingestion time (OQ-202).

### BR-007: Permission Is Checked by Elasticsearch

Elasticsearch checks the read permission of the user of Auditor and refuses a query without it. The service does not check it (OQ-201).

### BR-008: Audit Indexes

The event type change index and the subscription change index hold one record for each change (FR-124, FR-125). Each record has an `id` that is a UUIDv7, a `timestamp` and a `change-type`. Auditor reads them like the other indexes.

### BR-009: Observability Record

Each execution of a use case gives one observability record with its timestamp, its duration and its outcome (FR-128). The outcome is SUCCESS when the execution ends normally. It is FAILED when a method catches an exception. The system publishes the record with Micrometer and OpenTelemetry (C-020). Elasticsearch runs the queries of this use case, so the service publishes no record for them (OQ-246). The index status of UC-008 reports the ingestion time of the index (FR-127).

### BR-010: Freshness Limit

An event is in the index within 5 seconds at the 95th percentile (NFR-003). Before that time, an empty answer is not a problem of the index. The ingestion time is the time from the publish time to the field `ingested_at` (FR-127).
