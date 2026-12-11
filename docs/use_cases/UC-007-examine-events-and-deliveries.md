# Use Case: Examine Events and Deliveries

## Overview

**Use Case ID:** UC-007  
**Use Case Name:** Examine Events and Deliveries  
**Primary Actor:** Auditor  
**Secondary Actors:** Elasticsearch  
**Goal:** Examine an event, the history of its deliveries, and the changes of subscriptions, as evidence of what happened  
**Trigger:** Auditor queries the index for events, for the deliveries of an event, or for changes  
**Status:** Draft  

**Requirements:** [FR-015, FR-035, FR-036, FR-037, FR-038, FR-090, FR-125, FR-127, FR-128, FR-129, NFR-003, C-018, C-020](../requirements.md)

Elasticsearch is an external system with its own API and its own user interface. The Auditor uses them to query the indexes. The service has no entry point for this use case (BR-006).

## Preconditions

- Auditor has a read-only user on the indexes
- The system has configured the copy of the events, the event deliveries and the audit records of subscriptions to the indexes (UC-001 BR-007, UC-001 BR-020, UC-001 BR-022, UC-004 BR-023)

## Main Success Scenario

1. Auditor queries the index directly for events by event identity, event type, correlation identity, property value or a period of time.
2. Elasticsearch checks that the user of Auditor has read permission on the index.
3. Elasticsearch selects the events that match from the index.
4. Elasticsearch shows the metadata of each event, with its payload.
5. Auditor queries the index for the event deliveries of one event.
6. Elasticsearch shows the event deliveries of the event in the order of their status time. Each one has its status, its subscriber, its subscription, its attempt and its reason.
7. Auditor queries the subscription change index for the changes of a subscription.
8. Elasticsearch shows the records in the order of their timestamp. Each one has its identity, its timestamp, its change type and the subscription as JSON.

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
3. When the event is still missing, Auditor reads the observability data of the periodic job (BR-010).
4. Use case ends.

### A4: Event Has No Deliveries

**Trigger:** The index holds no event delivery for the event (step 6)  
**Flow:**

1. Elasticsearch shows that the event has no delivery yet.
2. Use case ends.

### A5: No Change Record Matches

**Trigger:** The subscription change index holds no record for the subscription (step 8)  
**Flow:**

1. Elasticsearch shows that the audit trail holds no change for it.
2. Use case ends.

## Postconditions

### Success Postconditions

- Auditor has seen the metadata of the matching events, the history of the deliveries of the chosen event, and the changes of the chosen subscription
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

Deferred after the MVP. The MVP has no regulated event type (UC-001 BR-009).

### BR-005: Read Only

Auditor reads the indexes and changes nothing in them or in the event log.

### BR-006: Direct Read Access

The Auditor sends each query to the configured Elasticsearch with a read-only user. The service serves no query on the index and has no interface for the examination. Elasticsearch is an external system with an API and a user interface, and the Auditor uses them (OQ-235). The service builds no layer for this use case. The index status of UC-008 reports the URL of Elasticsearch, the topics and the latest ingestion time (OQ-202).

### BR-007: Permission Is Checked by Elasticsearch

Elasticsearch checks the read permission of the user of Auditor and refuses a query without it. The service does not check it (OQ-201).

### BR-008: Subscription Change Index

The subscription change index holds one record for each change of a subscription (FR-125, UC-004 BR-023). Each record has an `id` that is a UUIDv7, a `timestamp`, a `change-type` and the property `event-subscription`. Auditor reads it like the other indexes.

### BR-009: Observability Record

Elasticsearch runs the queries of this use case, so the system publishes no record for a query of the Auditor. An asynchronous job calculates the ingestion time of the index and publishes the observability record (FR-129, UC-008 BR-012). The record holds the timestamp, the duration and the outcome (FR-128).

### BR-010: Freshness Limit

An event is in the index within 5 seconds at the 95th percentile (NFR-003). Before that time, an empty answer is not a problem of the index. The ingestion time is the time from the publish time to the field `ingested_at` (FR-127). The periodic job publishes the ingestion times and each missing message that it checks as observability data (UC-008 A5).
