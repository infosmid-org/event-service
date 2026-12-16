# Use Case: Publish Event

## Overview

**Use Case ID:** UC-002  
**Use Case Name:** Publish Event  
**Primary Actor:** Event Producer  
**Goal:** Place an event in the event log of its event type so that a subscriber can read it for the retention of its topic  
**Trigger:** Event Producer sends an event  
**Status:** Approved  

**Requirements:** [FR-001, FR-003, FR-004, FR-006, FR-011, FR-012, FR-013, FR-014, FR-016, FR-017, FR-018, FR-019, FR-020, FR-028, FR-091, FR-126, FR-128, FR-134, NFR-004, NFR-009, NFR-011, NFR-014, C-008, C-009, C-010, C-020](../requirements.md)
**Layers:** API

## Preconditions

- The system has loaded the event registry from the application resource (UC-001)
- The topic of every registered event type exists, because the system creates it at application start (UC-001)

## Main Success Scenario

1. Event Producer sends an event with its payload, and names the event type, itself and the properties in request parameters (BR-016, BR-018).
2. System finds the event type and checks the owner (BR-016, BR-012).
3. System checks the property names and values, and checks the payload against the schema of the event type (BR-017).
4. System gives the event its identity and records the version of the event type (BR-001, BR-008). It sets an absent occurred time and correlation identity (BR-002).
5. System sets the publish time of the event.
6. System places the event in the event log of the topic, with the correlation identity as the key, and waits for the acknowledgement (BR-014).
7. System adds the event to the map of the last events of its topic (UC-008 BR-008).
8. System confirms to Event Producer that the event log has acknowledged the event, and returns the complete event as it published the event (BR-019).

## Alternative Flows

### A1: Event Type Is Unknown

**Trigger:** The registry holds no entry for the event type (step 2)  
**Flow:**

1. System rejects the event and names the event type.
2. Use case ends.

### A2: Required Field Is Missing

**Trigger:** The request names no event type or no producer (step 2)  
**Flow:**

1. System rejects the event and names the missing field.
2. Use case ends.

### A4: Property Name or Request Parameter Is Reserved

**Trigger:** A request parameter names an event field that the producer cannot set, or a property has the name of an event field after the conversion of BR-018 (step 3)  
**Flow:**

1. System rejects the event and names the property or the request parameter.
2. Use case ends.

### A5: Event Is Too Large

**Trigger:** The event log refuses the event because it is larger than the message size limit, and the properties count toward the size (step 6)  
**Flow:**

1. System rejects the event and names the size limit.
2. Use case ends.

### A6: Event Log Is Full

**Trigger:** The backlog quota of the topic is reached (step 6)  
**Flow:**

1. System holds the Event Producer and does not discard the event.
2. System places the event when space is free within the send timeout (BR-014).
3. Use case continues at step 7.

_When the send timeout passes before space is free, A7 applies._

### A7: Event Log Does Not Acknowledge

**Trigger:** The event log does not acknowledge the event within the send timeout (step 6, BR-014)  
**Flow:**

1. System tells Event Producer that the placement of the event is not confirmed.
2. Event Producer sends the event again, which is a new event with a new event identity, or gives up.
3. Use case ends.

### A9: Event Producer Is Not the Owner

**Trigger:** The producer name of the request is not the owner of the event type (step 2)  
**Flow:**

1. System rejects the event immediately with a permission error and names the event type (BR-012).
2. Use case ends.

### A11: Payload Does Not Match the Schema

**Trigger:** The payload is not JSON, gives a member name two times in one object, or does not match the schema of the event type (step 3, BR-017)  
**Flow:**

1. System rejects the event and names the event type and the reason, or each violation of the schema.
2. Use case ends.

### A12: Field Is Not Valid

**Trigger:** A field breaks a rule of its form, the request gives a field two times, or a repeated property has a value with a comma (step 2 or step 3, BR-002, BR-003, BR-016, BR-018)  
**Flow:**

1. System rejects the event as input that is not valid and names the field or the property.
2. Use case ends.

## Postconditions

### Success Postconditions

- The event log of the topic holds the event with all its fields, including the version of its event type, in the order of publication within its partition
- The event log keeps the event for the retention of its topic, and the system offers no way for an Event Producer or a Subscriber to change or delete it
- The system has published one observability record for this execution (BR-015)
- The map of the last events of the topic holds the event, and it holds no more than the last N events of the topic (UC-008 BR-008)
- Event Producer holds the complete event, with its event identity, from the confirmation

### Failure Postconditions

- The event log holds no partial event
- No event that the event log acknowledged is lost
- The event log holds no event with an unregistered event type
- The event log holds no event whose payload is not JSON or does not match the schema of its event type
- The event log holds no event with a producer name other than the owner of its event type
- The event log holds no event in a topic other than the topic that the registry gives for its event type
- The map of the last events holds no event that the event log did not acknowledge
- A rejected or failed execution has an observability record with the outcome INVALID_INPUT or FAILED (BR-015)

## Business Rules

### BR-001: Event Identity

The system creates the event identity. It is unique and permanent, and it sorts by time. The event identity never changes. The Event Producer can set the correlation identity and the properties in advance.

### BR-002: Two Times

Each event carries an occurred time and a publish time. The system determines the publish time. When the Event Producer sends no occurred time, the system uses the time of receipt. When it sends no correlation identity, the system uses the event identity. An occurred time is an ISO 8601 date and time (A12). An occurred time without a time zone is in UTC. The year of an occurred time is from 0 to 9999, because the event index accepts a year of four digits only (A12). A correlation identity has a maximum of 100 characters. An empty correlation identity is not valid (A12).

### BR-003: Properties Are Strings

Each property value is a string. When a request gives a property two times or more, its value is the values separated by commas. The order of the request parameters does not matter, so the order of the values in the property is not defined. Such a property is not valid when one of its values contains a comma (A12). UC-004 BR-019 defines how a query compares a property value.

### BR-004: Order Within a Topic

The event log gives the order of publication within one topic partition only. No order across topics is defined.

### BR-005: Message Size

An event larger than the message size limit of the event log, with its properties counted, is rejected. No other path for a large payload exists.

### BR-006: No Business Key From the Log Position

The log position of the event is not a business key. The event identity is the key.

### BR-007: Delivery Guarantee

The event log keeps each event at least once. An event is never lost after the event log acknowledges it. The Event Producer gets a confirmation only when the event log has acknowledged the event. When the event log is full, the system holds the Event Producer until the send timeout (BR-014). It then gives the Event Producer an error. It never discards an event that the event log acknowledged.

### BR-008: Required Fields

An event carries its event type and its producer. The correlation identity is optional (BR-002). The event does not carry a topic: the event type gives the topic. The event type can hold the schema of the payload (UC-001 BR-019). The system records the version of the event type on the event.

### BR-009: Reserved Property Names

A property must not have the name of an event field. The reserved property names are `event_id`, `event_type`, `event_version`, `producer`, `correlation_id`, `occurred_at`, `published_at`, `ingested_at`, `properties` and `payload`. Their camel case forms are also reserved, for example `eventType`. The event has no field `subject`, and a subject is a property.

### BR-010: No Deduplication

The system does not deduplicate events. An event sent again is a new event with a new event identity. So a subscriber cannot detect this duplicate by the event identity.

### BR-011: Registry Held From Start

The system loads the registry from the application resource when it starts. It does not start when it cannot load the registry. The registry holds one entry with the version 1 for each event type. The MVP has no retired event type and no change at run time.

### BR-012: Produce Permission

Only the owner of an event type publishes events of that type (FR-091). The system compares the producer name of the request with the owner of the event type. This is the only permission check of this use case. The MVP does not authenticate the Event Producer, so the check trusts the name. No separate permission on a topic or a namespace applies. The API returns the status code 403 for this permission error (A9).

### BR-013: Map of Last Events

The system adds an event to the map of its topic after the event log acknowledges the event. The map keeps the last N events of each topic. UC-008 BR-008 defines the map and the value of N, which is 2 by default. The map is in memory, and the event log stays the only record of the event.

### BR-014: Synchronous Publish

The system publishes each event synchronously. The publish succeeds only after the event log has acknowledged the event. The global configuration property `spring.pulsar.producer.send-timeout` gives the longest wait, also while the event log is full. An event type cannot override it.

### BR-015: Observability Record

The system publishes one observability record for each execution of this use case (FR-128, C-020). The record holds the timestamp, the duration and the outcome. The system uses Micrometer to publish it. The outcome is:

- SUCCESS when the event log acknowledges the event, also after a hold (A6)
- INVALID_INPUT when the system rejects input that is missing or not valid (A1, A2, A4, A5, A9, A11 and A12)
- FAILED when the event log does not acknowledge within the send timeout (A7)
- FAILED when a method catches an exception

### BR-016: Producer Name

A publish request must specify a producer in the request parameter `producer`. A request without it is input that is missing (A2). This parameter is the only producer name, and the system records it in the field `producer` of the event. A producer name contains no `:`, no `/` and no whitespace, and has a maximum of 100 characters (A12).

The system reads the request parameters with the standard URL decoder before these checks. The system makes no check of its own for a percent code.

The system checks in this order, and applies the first flow that fails:

1. a missing field (A2)
2. the form of a field (A12)
3. the event type (A1)
4. the owner (A9)
5. a request parameter that the producer cannot set, and the name of a property (A4)
6. the payload (A11)

### BR-017: Payload Schema

A payload is optional. A request with an empty payload or with a null payload has no payload. A payload that an event has is JSON, also when its event type gives no schema (A11). When the event type gives a schema, the system checks the payload against the parsed schema that the registry holds before it places the event (UC-001 BR-019). When the event type gives a schema, an event without a payload does not match. When the event type gives no schema, the system checks only that the payload is JSON. A payload that gives a member name two times in one JSON object is not JSON that the system accepts (A11), because the event index refuses such a document.

### BR-018: Form of the Request

The request is a POST. It carries the payload, and these request parameters give the fields of the event:

- `event-type` gives the event type
- `producer` gives the producer (BR-016)
- `correlation-id` gives the correlation identity (BR-002)
- `occurred-at` gives the occurred time (BR-002)

The name of each event field is in snake_case: `event_id`, `event_type`, `event_version`, `producer`, `correlation_id`, `occurred_at`, `published_at`, `ingested_at`, `properties` and `payload`. The event log and the event index use these names.

The system sets `event_id`, `event_version`, `published_at` and `ingested_at` itself, and the payload is the content of the request. Only the four request parameters above give an event field: `event-type`, `producer`, `correlation-id` and `occurred-at`.

The system converts the name of each other request parameter to lower camel case: it removes each hyphen and writes the letter after it in upper case. The result is the name of a property (BR-003, BR-009). For example, `order-number` gives the property `orderNumber`. A request parameter whose name after the conversion is a reserved property name is not a property (BR-009). Such a request is not valid (A4), for example a request that gives `event-id`, `published-at` or `payload`. Two parameters that give the same name after the conversion are one property (BR-003). A request that gives one of the four parameters above two times is not valid (A12).

### BR-019: Confirmation With the Complete Event

The confirmation holds the event as the system placed it in the event log. It has these fields of the entity EVENT:

- `event_id`
- `event_type`
- `event_version`
- `producer`
- `correlation_id`
- `occurred_at`
- `published_at`
- `properties`
- `payload`

The values are the values that the system placed in the event log. This includes the values that the system set itself (BR-002). The confirmation has no `payload` field when the event has no payload (BR-017). It does not have `ingested_at`, because the ingest pipeline of the index sets it later (FR-127).
