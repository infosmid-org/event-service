# Use Case: Load Event Registry

## Overview

**Use Case ID:** UC-001  
**Use Case Name:** Load Event Registry  
**Primary Actor:** Event Owner  
**Goal:** Put the declared event types into force with their topics, and see what the registry holds  
**Trigger:** The application starts with the event types of the application resource  
**Status:** Approved  

**Requirements:** [FR-002, FR-009, FR-015, FR-022, FR-023, FR-026, FR-027, FR-028, FR-029, FR-031, FR-036, FR-037, FR-038, FR-039, FR-082, FR-094, FR-095, FR-104, FR-119, FR-121, FR-122, FR-123, FR-127, FR-128, FR-131, FR-133, NFR-014, NFR-016, C-005, C-006, C-013, C-019, C-020](../requirements.md)  
**Layers:** API

The API gives the list of event types. The service layer below it also loads the registry and creates the topics at start.

## Preconditions

- Event Owner has declared the event types in the application resource (BR-019)
- A global configuration gives the maximum retention and the maximum age of the event log namespace (BR-023)
- A global configuration gives the defaults of a new topic and the global values that an event type can override (BR-023)

## Main Success Scenario

1. The application starts with the application resource of its release.
2. System loads the event types from the resource into memory, each with the version 1.
3. System checks the name, the owner, the topic, the override values, the schema and the prefix of each event type (BR-004, BR-014, BR-015, BR-019). It reads each schema that an entry gives as a URI, and it keeps the parsed schemas in a map by event type.
4. System checks the retention and the maximum age of each event type, and applies the global values (BR-002, BR-012).
5. System determines the topic of each event type (BR-004).
6. When all event types are valid, system creates each missing index, topic, status topic, dead-letter topic and sink (BR-007, BR-022).
7. System raises the retention of an existing topic when its value is longer (BR-010).
8. System creates the audit topic of the subscriptions and its sink, when they do not exist (BR-020).
9. Event Owner asks for the list of event types.
10. System shows each event type with its version, its topic and its owner (BR-013).

## Alternative Flows

### A1: Entry Is Not Valid

**Trigger:** An entry has a name, owner, topic, override value or schema that is missing or not valid (step 3)  
**Flow:**

1. System does not start, and reports each entry, each field that is not valid and the reason. The name of another entry, an unknown property (BR-019), a property that the entry gives two times and the indicator 'regulated-payload' (BR-009) are also not valid.
2. System publishes the observability record with the outcome INVALID_INPUT (BR-018).
3. Use case ends.

### A2: Retention or Age Longer Than the Maximum

**Trigger:** An event type sets a retention or a maximum age that is larger than the global maximum (step 4)  
**Flow:**

1. System does not start, and reports the event type, the value and the global maximum.
2. System publishes the observability record with the outcome INVALID_INPUT (BR-018).
3. Use case ends.

### A4: Prefix Overlaps the Prefix of Another Owner

**Trigger:** The prefixes of two event types overlap and their owners differ (step 3)  
**Flow:**

1. System does not start, and reports the prefixes, the event types and their owners.
2. System publishes the observability record with the outcome INVALID_INPUT (BR-018).
3. Use case ends.

### A5: Topic or Sink Cannot Be Set Up

**Trigger:** The system cannot create an index, a topic, a sink or the ingest pipeline, or cannot raise a retention (step 6, step 7 or step 8)  
**Flow:**

1. System does not start, and reports the index, the topic, the sink or the ingest pipeline and the reason.
2. System publishes the observability record with the outcome FAILED (BR-018).
3. Use case ends.

### A6: Resource Cannot Be Read

**Trigger:** The system cannot read the application resource, or the resource is not a JSON array (step 2)  
**Flow:**

1. System does not start, and reports the reason.
2. System publishes the observability record with the outcome FAILED (BR-018).
3. Use case ends.

## Postconditions

### Success Postconditions

- The registry in memory holds each event type of the application resource, with the version 1
- The system holds the parsed schema of each event type that has a schema, in a map by event type
- The topic, the status topic and the dead-letter topic of each event type exist
- Each topic and each status topic has a sink
- The ingest pipeline of Elasticsearch is configured
- The event index, the event delivery index and the subscription change index exist, each with a strict mapping
- The audit topic of the subscriptions exists and has a sink
- Producers and the query service resolve each event type to its topic
- Event Owner has the list of the event types
- The system has published the observability records of the start and of the request

### Failure Postconditions

- The system does not accept a request or an event with a partial registry
- The system deletes no topic and no index, and shortens no retention
- A topic that the system created before the failure stays

## Business Rules

### BR-001: One Topic per Event Type

One event type belongs to one topic at one time.

### BR-002: Retention Within the Global Maximum

An event type can set a retention and a maximum age that are not larger than the global maximum of the event log namespace. An event type that sets no value gets the global maximum.

### BR-003: Versions Are Never Edited

Deferred after the MVP. A change never edits a registry entry. Each change is a new version. The registry keeps every version that a valid period can select.

### BR-004: Default Topic

When an entry names no topic, the event type name is the topic. An entry that names a topic gives a short name, without a tenant and a namespace. A topic name has the same form as an event type name (BR-015). Each topic of an event type is in the event log namespace.

### BR-005: Valid Periods Are Set by the System

Deferred after the MVP. The system sets the start of the valid period to the time of the change. The valid periods of the versions of one event type do not overlap.

### BR-006: Registry Keeps Its Records

Deferred after the MVP. The system deletes no registry entry. The name of a retired event type stays with that event type and its owner.

### BR-007: Topic Creation

The system creates topics only after all event types pass the checks. It takes the set of topics of those event types. At each start, it creates what is missing for each topic of the set:

- the topic
- the status topic, with the name of the topic followed by `:status`
- the dead-letter topic, with the name of the topic followed by `:dlq`
- a Pulsar IO Elasticsearch sink for the topic and for the status topic (FR-123)

These topics are in the namespace of the topic. No name in an entry can contain `:` (BR-015). So the name of a status topic or a dead-letter topic is never the topic of an event type. A dead-letter topic has no sink. The system also configures the ingest pipeline of Elasticsearch that adds `ingested_at` (FR-127).

The operator configures the index user and the TLS version at deployment. The index user has write permission on the indexes only (FR-094, NFR-016). Each connection uses TLS 1.2 or later (NFR-014). The system gives the configured index user to each sink. It does not check the index user or the TLS version.

The system never deletes a topic and never compacts an event topic. The system never sets an unlimited retention (BR-010).

### BR-008: Read-Only Registry

Deferred after the MVP. A read-only registry rejects every registration, change and retirement.

### BR-009: Regulated Payload

Deferred after the MVP. An event type with the indicator 'regulated-payload' has its topic in the 'regulated' namespace. In the MVP, an entry that sets this indicator is not valid, so the system does not start (A1).

### BR-010: Shared Topic Retention

A topic that several event types share has the largest retention of those event types, within the global maximum. A status topic and a dead-letter topic get the retention of their topic. The audit topic of the subscriptions gets the global maximum. At start, the system raises the retention of each of these topics to its value when the retention is shorter. The system never shortens the retention of a topic. A topic that already has an unlimited retention keeps it, and the system does not change it. The event log keeps a retention in whole minutes, so the system rounds a retention up to whole minutes.

### BR-011: File Is Applied Once

Deferred after the MVP. The system applies a registry file only when the event type log does not hold the fingerprint of the file.

### BR-012: Overrides of the Event Type

An event type can override these global values:

- the retry limit of the registered function
- the acknowledgement timeout of a listener (UC-004 BR-015)
- the retention and the maximum age, with a value that is not larger than the global maximum

### BR-013: Reading the Registry

The API gives the list of event types. No operation of the API changes an event type. A request for the list changes nothing.

### BR-014: Owner

Each entry names an owner. The name of an owner contains no `:`, no `/` and no whitespace. The system does not authenticate the owner.

### BR-015: Event Type Name and Prefix

An event type name is a series of words that dots separate. A word has one or more of the letters A to Z and a to z, digits, `_` and `-`. So a name contains no `:`, no `/` and no whitespace. The portion before the last dot is the prefix. A name of one word has no prefix. Event types whose prefixes overlap belong to one owner. The system checks this when it loads the registry.

### BR-016: Audit Trail of the Event Type

Deferred after the MVP. The system sends one audit record to the event type change index for each change of a registry entry (FR-124).

### BR-017: Change Is All or Nothing

Deferred after the MVP. The write of the registry entry, the status event and the audit record succeed together.

### BR-018: Observability Record

Each start and each request for the list publishes one observability record (FR-128). The record holds the timestamp, the duration and the outcome. The system uses Micrometer with OpenTelemetry (C-020). The outcome is SUCCESS when the operation ends normally. It is INVALID_INPUT when an entry is not valid, and FAILED when a method catches an exception.

### BR-019: Application Resource

The application resource is the file `event-types.json` of the application. It holds a JSON array with one entry for each event type. An entry gives these values:

- `name` and `owner`
- optionally `topic`
- optionally `schema`, which holds the JSON Schema of the event payload as a JSON object, as a URI, or as the text of a JSON Schema
- optionally the overrides of BR-012: `retention`, `max_age`, `max_retry` and `ack_timeout`

An entry with a different property, or with a property that it gives two times, is not valid. A period is an ISO 8601 duration, for example `P7D`. It can have years, months, weeks, days and a time. The system counts a year as 365 days, a month as 30 days and a week as 7 days.

The system reads the value of `schema` in this way:

- A JSON object is the complete JSON Schema.
- A JSON string is first a URI. The URI has the scheme `classpath`, `file` or `https`. The system reads the document at the URI once, at start.
- A JSON string that is not a URI is the text of a JSON Schema. The system parses the text.

The system checks that the schema is a valid JSON Schema. An entry is not valid when the system cannot read the document at the URI, or when the document is not a valid JSON Schema. The system never reads a URI again after the start. It keeps the parsed schema of each event type in a map by event type, and a publish uses this map (UC-002 BR-017). A schema that refers to a document outside itself is not valid. A schema without `$schema` uses the draft 2020-12. An entry has no property for a schema name or a schema version. A retry limit is a whole number of 0 or more. A timeout, a retention and a maximum age are periods above zero. A change of an event type needs a new release of the application.

A name and an owner have a maximum of 100 characters. A full topic name has a maximum of 300 characters. A schema has a maximum of 65,535 characters. This limit applies to the text of the schema, also to the document that a URI gives.

### BR-020: Audit Topic of the Subscriptions

The audit topic of the subscriptions has the name `subscription:audit` and is in the event log namespace. No topic of an event type can have this name (BR-015). The service creates the topic and its sink at start. The sink copies the topic to the subscription change index (FR-123).

### BR-021: Change of Topic in a New Release

The system does not detect that a new release changes the topic of an event type. The system uses the topic that the new entry gives. The old topic keeps its events.

### BR-022: Index Creation

At each start, the system creates each missing index in Elasticsearch, before it creates a sink:

- the event index
- the event delivery index
- the subscription change index

Each index has a strict mapping, so it refuses a document with an unknown field (FR-039). The fields are those of its entity in the entity model, with `ingested_at`. The metadata has typed fields (FR-036). The properties of an event are one flattened field (FR-037). The index keeps the payload and does not index it (FR-038). The event identity is the document identity of an event (FR-015). The system never deletes an existing index and never changes its mapping.

The property `event-subscription` of a subscription change is a JSON object, and its mapping type is `object`. The object has typed fields for the fields that UC-004 BR-023 names. A property name of a criterion is a value of the field `name` in `properties`, so a new property name needs no mapping change.

### BR-023: Global Values

The global configuration has these defaults:

- the event log namespace `public/default`
- a maximum retention of 30 days
- a maximum age of 30 days
- a retry limit of 3
- an acknowledgement timeout of 30 s
- topics without partitions

An operator can change each of these values. The name of the audit topic is fixed (BR-020).
