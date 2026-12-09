# Use Case: Publish Event

## Overview

**Use Case ID:** UC-002  
**Use Case Name:** Publish Event  
**Primary Actor:** Event Producer  
**Goal:** Place an event in the event log of its event type so that a subscriber can read it at any later time  
**Trigger:** Event Producer sends an event  
**Status:** Draft  

**Requirements:** [FR-001, FR-003, FR-004, FR-006, FR-011, FR-012, FR-013, FR-014, FR-016, FR-017, FR-018, FR-019, FR-020, FR-028, FR-091, FR-096, FR-106, FR-126, FR-128, NFR-004, NFR-009, NFR-011, C-008, C-009, C-010, C-020](../requirements.md)

## Preconditions

- The service has loaded the registry of event types at its start (UC-001)
- The topic of every registered event type exists, because the system creates it at registration or at application start (UC-001)

## Main Success Scenario

1. Event Producer sends an event with its event type, its producer, its properties and its payload, and optionally its correlation identity and its occurred time. The correlation identity is not required. The system checks the authentication of the Event Producer before it handles the event.
2. System finds the topic and the current version of the event type in the registry. It compares the field `producer` of the event with the owner of the event type, and it accepts the event only when they are the same (BR-012).
3. System checks that the event holds every required field, that no property has a reserved name, and that every property value is a string.
4. System gives the event a unique and permanent event identity. It sets the occurred time to the time of receipt when the Event Producer sent none. It gives the event identity as the correlation identity when the Event Producer sent none. It records the version of the event type on the event.
5. System sets the publish time of the event.
6. System places the event in the event log of the topic, with the correlation identity as the key of the message. The correlation identity is the one the Event Producer sent, or the event identity when it sent none.
7. System adds the event to the map of the last events of its topic (UC-008 BR-008).
8. System confirms to Event Producer that the event log has acknowledged the event, and returns the event identity.

## Alternative Flows

### A1: Event Type Is Unknown

**Trigger:** The registry holds no valid entry for the event type (step 2)  
**Flow:**

1. System rejects the event and names the event type.
2. Use case ends.

### A2: Required Field Is Missing

**Trigger:** The event lacks its event type or its producer, the required fields; a missing correlation identity is not a lack, because the system gives the event identity (step 3)  
**Flow:**

1. System rejects the event and names the missing field.
2. Use case ends.

### A3: Property Is Not a String

**Trigger:** A property value is not a string (step 3)  
**Flow:**

1. System rejects the event and names the property.
2. Use case ends.

### A4: Property Name Is Reserved

**Trigger:** A property has the name of an event field (step 3)  
**Flow:**

1. System rejects the event and names the property.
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
2. System places the event when space is free, and the use case continues at step 7.
3. System rejects the event with an error when the hold time passes before space is free. The hold time is a global configuration value (BR-007).
4. Use case ends if the system rejects the event.

### A7: Event Log Does Not Acknowledge

**Trigger:** The event log does not acknowledge the event within the acknowledgement timeout (step 6, BR-014)  
**Flow:**

1. System tells Event Producer that the placement of the event is not confirmed.
2. Event Producer sends the event again, which is a new event with a new event identity, or gives up.
3. Use case ends.

### A8: Event Producer Is Not Permitted

**Trigger:** The connection of Event Producer is not authenticated (step 1)  
**Flow:**

1. System refuses the event.
2. Use case ends.

### A9: Event Producer Is Not the Owner

**Trigger:** The field `producer` of the event is not the owner of the event type (step 2)  
**Flow:**

1. System refuses the event and names the event type.
2. Use case ends.

## Postconditions

### Success Postconditions

- The event log of the topic holds the event with all its fields, including the version of its event type, in the order of publication within its partition
- The event log keeps the event for the retention of its topic, which the global maximum retention and the override of the event type give, and no application can change or delete it
- The system has published one observability record for this execution (BR-015)
- The map of the last events of the topic holds the event, and it holds no more than the last 2 events of the topic (UC-008 BR-008)
- Event Producer holds the event identity from the confirmation

### Failure Postconditions

- The event log holds no partial event
- No event that the event log acknowledged is lost
- The event log holds no event with an unregistered event type
- The event log holds no event from a producer that is not the owner of its event type
- The event log holds no event in a topic other than the topic that the registry gives for its event type
- The map of the last events holds no event that the event log did not acknowledge
- A rejected or failed execution has an observability record with the outcome FAILED (BR-015)

## Business Rules

### BR-001: Event Identity

The system creates the event identity. It is unique and permanent, and it sorts by time. The event identity never changes. The Event Producer can set the correlation identity and the properties in advance. The correlation identity is optional: when the Event Producer gives none, the system gives the event identity as the correlation identity, so every event has a correlation identity.

### BR-002: Two Times

Each event carries an occurred time and a publish time. The occurred time is optional, and the system sets it when the Event Producer sends none. The system determines the publish time.

### BR-003: Properties Are Strings

Each property value is a string. A comparison of a property value is an exact comparison.

### BR-004: Order Within a Topic

The event log gives the order of publication within one topic partition only. No order across topics is defined.

### BR-005: Message Size

An event larger than the message size limit of the event log, with its properties counted, is rejected. No other path for a large payload exists.

### BR-006: No Business Key From the Log Position

The log position of the event is not a business key. The event identity is the key.

### BR-007: Delivery Guarantee

The event log keeps each event at least once. An event is never lost after the event log acknowledges it. The Event Producer gets a confirmation only when the event log has acknowledged the event. When the event log is full, the system holds the Event Producer for the hold time. A global configuration gives the hold time. The system then rejects the event with an error. It never discards the event.

### BR-008: Required Fields

An event carries its event type and its producer. The correlation identity is optional: when the event has none, the system gives the event identity as the correlation identity. The event does not carry a topic: the event type gives the topic. The event type holds the schema and the schema version. The system records the version of the event type on the event (OQ-178).

### BR-009: Reserved Property Names

A property must not have the name of an event field; the reserved property names are the names of the event fields. The event has no field `subject`, and a subject is a property.

### BR-010: No Deduplication

The system does not deduplicate events. An event sent again is a new event with a new event identity, and a subscriber drops a duplicate by what its subscription provides.

### BR-011: Registry Held From Start

The system reads the registry when it starts and does not start when it cannot read the registry. A change through UC-001 updates the registry that the system holds.

### BR-012: Produce Permission

Produce permission is implied for the owner of the event type. Only the owner of an event type produces events of that type (UC-001 BR-014). The system compares the field `producer` of the event with the owner of the event type (OQ-224). The permission of an owner is wider than publishing (FR-091), but this use case checks publishing only. The permission follows from the ownership of the event type, and no separate permission on a topic or a namespace applies (OQ-177).

### BR-013: Map of Last Events

The system adds an event to the map of its topic after the event log acknowledges the event. The map keeps the last 2 events of each topic. UC-008 BR-008 defines the map. The map is in memory, and the event log stays the only record of the event.

### BR-014: Acknowledgement Timeout

A global configuration gives the acknowledgement timeout. An event type can override it (OQ-227). The system waits for the acknowledgement of the event log for this time only.

### BR-015: Observability Record

The system publishes one observability record for each execution of this use case (FR-128, C-020). The record holds the timestamp, the duration and the outcome. The system uses Micrometer to publish it. The outcome is SUCCESS when the use case ends normally. The outcome is FAILED when a method catches an exception or the use case ends in an alternative flow.
