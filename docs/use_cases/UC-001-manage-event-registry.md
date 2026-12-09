# Use Case: Manage Event Registry

## Overview

**Use Case ID:** UC-001  
**Use Case Name:** Manage Event Registry  
**Primary Actor:** Event Owner  
**Goal:** Register, change, retire or read an event type. Producers and the query service then know its topic, retention and batching policy. Event Owner sees what the registry holds  
**Trigger:** Event Owner submits a registration, a change or a retirement of an event type, or asks to read event types  
**Status:** Draft  

**Requirements:** [FR-022, FR-023, FR-024, FR-025, FR-026, FR-027, FR-028, FR-029, FR-030, FR-031, FR-032, FR-034, FR-104, FR-106, FR-107, FR-123, FR-124, FR-116, FR-118, FR-119, FR-120, FR-121, FR-122, FR-002, FR-009, FR-091, FR-095, FR-096, FR-128, NFR-014, C-005, C-006, C-013, C-020](../requirements.md)
**Layers:** API

## Preconditions

- Event Owner identifies itself as an owner, and the service accepts the identity without verifying it for now
- The global maximum of retention and of maximum age is configured, for the event log namespace and for the 'regulated' namespace
- The global defaults for a topic that the system creates are configured
- The event registry is available and keeps its records with no time limit

## Main Success Scenario

1. Event Owner submits the registration of an event type through the API. The submission gives the event type name, the batching policy with its maximum batch size, and the schema version. It can give a topic, the schema name and the owner. The owner defaults to the owner that Event Owner identified. It can give a retention and a maximum age that are smaller than the global maximum. It can give a maximum retry, a maximum response size and a stale period that override the global values. It can give the indicator 'regulated-payload'.
2. System checks that the event type name is a series of words that dots separate. It checks that Event Owner is the owner of an event type that already has an entry. It checks that every overlapping prefix belongs to the same owner. It loads the latest version of the event type when it has an entry. It gives the type a topic: the topic that Event Owner names, or the event type name when Event Owner names none. It puts the topic in the 'regulated' namespace when the indicator 'regulated-payload' is set, and in the event log namespace otherwise.
3. System checks that the batching policy is NONE, or UP_TO with a maximum batch size.
4. System checks that the requested retention and maximum age are not larger than the global maximum of the namespace of the topic. The type gets the global maximum for each value that Event Owner does not set. The maximum retry, the maximum response size and the stale period that Event Owner sets override the global values. This applies in the 'regulated' namespace and in the event log namespace. The type uses the global value for each one that Event Owner does not set.
5. System sets the valid period of the new registry entry to start at the time of the change, with no end. It ends the valid period of the earlier version at the same time.
6. System creates the topic with the global defaults when the topic does not exist. It also creates the status topic of the topic, which has the name of the topic followed by `-status`, when that does not exist. It configures a sink for each topic that it creates. It configures a regulated topic listener for each topic that it creates in the 'regulated' namespace.
7. System checks that no other change of the event type was written since it loaded the latest version. It writes the registry entry as a new version, with the event type as its key, and keeps every earlier version.
8. System publishes a status event that names the event type, the topic and the new version. It also sends the audit record of the change (BR-016). The write of step 7, the status event and the audit record succeed together (BR-017).
9. System confirms the registration to the Event Owner and shows the version and the valid period.

## Alternative Flows

### A1: Event Type Changes

**Trigger:** The event type already has a current registry entry and the submission keeps its indicator 'regulated-payload' (step 2)  
**Flow:**

1. System shows the current registry entry to the Event Owner.
2. Event Owner confirms that the submission is a change and not a new registration.
3. Use case continues at step 3.

### A2: Retention or Age Longer Than the Maximum

**Trigger:** The requested retention or maximum age is larger than the global maximum of the namespace of the topic (step 4)  
**Flow:**

1. System rejects the submission and names the value and the global maximum.
2. Event Owner changes the value.
3. Use case ends.

### A3: Event Type Shares a Topic

**Trigger:** The topic already holds events of other event types with the same indicator 'regulated-payload' (step 2)  
**Flow:**

1. System shows the other event types of the topic. It also shows the retention and the maximum age that the topic gives them. Each is the largest value that any of the event types sets, and not larger than the global maximum.
2. Event Owner confirms that the event type shares the topic.
3. Use case continues at step 3.

### A4: Event Type Retires

**Trigger:** Event Owner submits the retirement of an event type (step 1)  
**Flow:**

1. System checks that the event type has a current registry entry. It checks that Event Owner is the owner of that entry (A18).
2. System makes the check of step 7. It writes a new version of the entry. The new version ends its valid period at the time of the change. The system keeps the earlier versions. The entry stays in the registry.
3. System publishes a status event that names the retired event type. It sends the audit record with the change type DISABLE (BR-016).
4. Use case continues at step 9.

### A5: Registration Is Not Valid

**Trigger:** The event type name is not a series of words that dots separate. Or the batching policy or the maximum batch size is not valid (step 2 or 3)  
**Flow:**

1. System rejects the submission and names each field that is not valid and the reason.
2. Event Owner corrects the submission.
3. Use case continues at step 1, or ends if Event Owner abandons the submission.

### A6: Topic Cannot Be Created

**Trigger:** The system cannot create the topic or its status topic, or cannot configure their sinks (step 6)  
**Flow:**

1. System rejects the submission and names the topic or the sink that it cannot create.
2. Use case ends.

### A7: Version Conflict

**Trigger:** Another change of the event type was written since the system loaded the latest version (step 7)  
**Flow:**

1. System rejects the submission, writes nothing and shows the current registry entry.
2. Event Owner reviews the current entry and submits the change again.
3. Use case continues at step 1, or ends if Event Owner abandons the submission.

### A8: Registry Is Not Available

**Trigger:** The system cannot write the registry entry (step 7)  
**Flow:**

1. System tells Event Owner that the registration was not written.
2. Use case ends.

### A9: Indicator Changes

**Trigger:** The submission changes the indicator 'regulated-payload' of an event type that has a current registry entry (step 2)  
**Flow:**

1. System rejects the submission. A change of the indicator changes the namespace of the topic, and this is a topic migration (UC-005).
2. Use case ends.

### A10: Event Type Is Retired

**Trigger:** The submission names an event type that is retired (step 2)  
**Flow:**

1. System shows the retired registry entry to Event Owner.
2. Event Owner confirms that the submission enables the event type again. The system writes a new version with no end of its valid period. The audit record has the change type ENABLE (BR-016).
3. Use case continues at step 3.

### A11: Registry Is Read-Only

**Trigger:** The registry is read-only (step 1)  
**Flow:**

1. System rejects the registration, change or retirement and tells that the registry is read-only.
2. Use case ends.

### A12: Application Starts

**Trigger:** The application starts (step 1)  
**Flow:**

1. System reads the whole registry into memory. The source is the database of the active profile, or the registry file that the configuration names for a read-only registry.
2. System calculates the fingerprint of the file that the configuration names to populate or update the registry. It checks the fingerprint against the event type log. The system skips the file when the log holds its fingerprint or the registry is read-only.
3. System applies each event type of the file as a registration or a change from step 2 of the main success scenario. The time of the application is the time of the change. The file counts as the confirmation of a change (A1) and of a shared topic (A3).
4. System writes a record to the event type log with the file name, the fingerprint of the file and the time of the application.
5. System checks the topic and the status topic of each current registry entry. It creates each one that does not exist, with the global defaults, in the namespace that the indicator of the entry gives. It configures each sink and each regulated topic listener that does not exist.
6. System publishes a status event for each topic that it creates, including each status topic.
7. Use case ends.

### A13: Registry Cannot Be Read or File Is Not Valid at Start

**Trigger:** The system cannot read the registry or cannot apply the file. Or the file holds an event type that steps 2 to 4 reject. Or the file holds an event type that names no owner (step 1 or 3 of A12)  
**Flow:**

1. System does not start, writes no record to the event type log, and reports the reason. The system applies a corrected file at the next start.
2. Use case ends.

### A14: Event Owner Reads the Event Types

**Trigger:** Event Owner asks for the list of event types (step 1)  
**Flow:**

1. System shows each event type with its current version, its topic, its owner and whether it is active or retired.
2. Use case ends.

### A15: Event Owner Reads One Event Type

**Trigger:** Event Owner asks for one event type by its name, with or without a version (step 1)  
**Flow:**

1. System finds the registry entry of that version, or the latest version when Event Owner names none.
2. System shows the registry entry with its version, its valid period and all its fields.
3. Use case ends.

### A16: Event Type or Version Is Not Found

**Trigger:** The registry holds no event type of that name, or no entry of that version (step 1)  
**Flow:**

1. System rejects the request and names the event type and the version.
2. Use case ends.

### A17: Prefix Overlaps the Prefix of Another Owner

**Trigger:** The prefix of the event type overlaps the prefix of an event type of another owner (step 2)  
**Flow:**

1. System rejects the submission and names the overlapping prefix, the event type and its owner.
2. Event Owner changes the event type name or the owner.
3. Use case continues at step 1, or ends if Event Owner abandons the submission.

### A18: Event Owner Is Not the Owner

**Trigger:** The event type has an entry with another owner than the owner that Event Owner identified (step 2, or step 1 of A4)  
**Flow:**

1. System rejects the submission and names the event type and its owner.
2. Use case ends.

### A19: Status Event or Audit Record Cannot Be Published

**Trigger:** The system cannot publish the status event or send the audit record (step 8, or step 3 of A4)  
**Flow:**

1. System rolls back the write of the registry entry, so that the registry holds no new version.
2. System tells Event Owner that the change was not made.
3. Use case ends.

### A20: Indicator Differs on the Shared Topic

**Trigger:** An event type of the topic has another indicator 'regulated-payload' than the submission (step 2)  
**Flow:**

1. System rejects the submission and names the topic and the event types with the other indicator (BR-009).
2. Use case ends.

## Postconditions

### Success Postconditions

- The registry holds the new version of the registry entry, and every earlier version remains readable
- The valid period of the new version starts at the time of the change
- The topic of the event type and its status topic exist, and each has a sink. They are in the 'regulated' namespace when the indicator 'regulated-payload' is set. A topic of the 'regulated' namespace also has a regulated topic listener
- Producers and the query service resolve the event type to the topic of the new version
- A status event and an audit record describe the change
- A read of the registry changes nothing
- Every event type with overlapping prefixes belongs to one owner
- After a start that applies a file, the event type log holds a record with the file name, the fingerprint and the time

### Failure Postconditions

- The registry holds no partial or half-valid registry entry
- Every earlier version of every registry entry stays unchanged
- The current registration of the event type stays in force
- The registry holds a new version only when the system published the status event and sent the audit record
- The system changes no existing topic and deletes no topic
- The system does not start with a registry that it could not read
- The event type log holds no record of a file that the system did not apply, and no record changes or disappears

## Business Rules

### BR-001: One Topic per Event Type

One event type belongs to one topic at one time. A change of the topic of an event type is not part of this use case (UC-005).

### BR-002: Retention Within the Global Maximum

The retention and the maximum age of a registry entry are the global maximum of its namespace. An event type can set a smaller value. The system rejects a larger value. An event type that sets no value gets the global maximum. The 'regulated' namespace has its own global maximum (FR-116). An override of the event type applies to it, as to the event log namespace.

### BR-003: Versions Are Never Edited

A change never edits a registry entry. Each change is a new version. The system writes it only when no other change was written since it loaded the latest version. The registry keeps every version that a valid period can select.

### BR-004: Default Topic

When the Event Owner names no topic, the event type name is the topic.

### BR-005: Valid Periods Are Set by the System

The system sets the start of the valid period to the time of the change. It sets the end of a retired entry to the time of its retirement. Event Owner gives no valid period, so no version starts in the past or in the future. The valid periods of the versions of one event type do not overlap.

### BR-006: Registry Keeps Its Records

The registry has no time limit on retention, and each of its records has a key. The system deletes no registry entry. An event type that has events keeps its entry. The name of a retired event type stays with that event type and its owner. Only the owner enables it again, with a new version. No other event type takes the name.

### BR-007: Topic Creation

The system creates the topic of a registry entry, and its status topic, with the global defaults when they do not exist. It does this at registration and at application start (FR-104). The status topic is the topic followed by `-status`, in the same namespace. At the same time, the system configures a sink for the topic and a sink for the status topic (FR-123). It configures a regulated topic listener for a topic of the 'regulated' namespace (FR-107). The system never deletes a topic and never shortens its retention. Only a topic migration raises the retention of an existing topic (UC-005 BR-004). A topic that the system creates follows FR-002 and FR-009. The event log keeps every event for the retention that the registry entry gives. This is the global maximum or a smaller override of the event type. The event log has a configured maximum retention and is never unlimited. The system never compacts an event topic.

### BR-008: Read-Only Registry

A read-only registry loads from its file at start. It uses no database and applies no file. It rejects every registration, change and retirement.

### BR-009: Regulated Payload

An event type with the indicator 'regulated-payload' has its topic in the 'regulated' namespace. The indicator does not change after the first registration. All event types of one topic have the same indicator (UC-005 BR-010). Event Owner names the topic without a namespace. A regulated topic listener removes the payload, and a sink copies the result to the event index (UC-008 BR-003).

### BR-010: Shared Topic Retention

A topic that several event types share keeps the events for the largest retention and maximum age that one of them sets. The global maximum is the upper limit. An event type that sets no value counts as the global maximum.

### BR-011: File Is Applied Once

The system applies a file that populates or updates the registry only when the event type log does not hold the fingerprint of the file. A restart then does not repeat a change. When the system applies a file, it writes a record to the event type log. The record has the file name, the fingerprint of the file and the time of the application. The system never changes or deletes a record of the event type log.

### BR-012: Overrides of the Event Type

An event type can override the global maximum retry, the global maximum response size and the global stale period with its own value. An event type can override the global maximum of the retention and of the maximum age with a smaller value only. The overrides apply to the 'regulated' namespace as well.

### BR-013: Reading the Registry

Event Owner reads the list of event types and any version of one event type. When Event Owner names no version, it reads the latest version. A retired event type stays readable with all its versions. A read changes no registry entry.

### BR-014: Owner Identity and Ownership

Event Owner identifies itself as an owner. The service accepts the identity without verification for now. A registry entry gets the owner that Event Owner identified when the submission names none. Only the owner of an event type changes, retires or enables it again. The owner transfers the ownership when it names a new owner in a change. BR-015 applies to the new owner. Every registry entry has an owner. The application of a file at start is not a submission of an Event Owner. The check of the identity does not apply to it, but each event type of the file must name an owner and BR-015 applies. Only the owner of the current entry makes any change of the event type, including a retirement.

### BR-015: Event Type Name and Prefix

An event type name is a series of words that dots separate. The portion before the last dot is the prefix. Event types whose prefixes overlap belong to one owner. The system checks this when it loads the registry and when an event type is registered or changed.

### BR-016: Audit Trail of the Event Type

The system sends one audit record to the event type change index for each change of a registry entry (FR-124). The record has an `id` that is a UUIDv7, a `timestamp` with the time of the change, a `change-type` and the property `event-type`. The property holds the registry entry as JSON. The change type is CREATE for the first registration and UPDATE for a change. It is DISABLE for a retirement (A4). It is ENABLE for the enabling of a retired event type (A10). A topic migration gives MIGRATE (UC-005). A registration or a change by a file at start gives CREATE or UPDATE in the same way. A read of the registry sends no record (OQ-211).

### BR-017: Change Is All or Nothing

The write of the registry entry, the status event and the audit record succeed together. When the system cannot publish the status event or send the audit record, it rolls back the write of the registry entry (A19).

### BR-018: Observability Record

Each execution of this use case publishes one observability record (FR-128). The record holds the timestamp, the duration and the outcome. The system publishes it with Micrometer and OpenTelemetry as spans and metrics (C-020). The outcome is SUCCESS in the normal path. The outcome is FAILED when a method catches an exception.
