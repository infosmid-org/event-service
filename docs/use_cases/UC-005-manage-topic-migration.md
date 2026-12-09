# Use Case: Manage Topic Migration

## Overview

**Use Case ID:** UC-005  
**Use Case Name:** Manage Topic Migration  
**Primary Actor:** Platform Operator  
**Goal:** Change the topic of a registered event type, so that new events go to the new topic and the history stays readable  
**Trigger:** Platform Operator requests that an event type uses another topic  
**Status:** Draft  

**Requirements:** [FR-024, FR-025, FR-031, FR-032, FR-034, FR-104, FR-105, FR-123, FR-124, FR-128, C-013, C-020](../requirements.md)  
**Layers:** Service

This use case is a placeholder for a separate mechanism that the project adds later (FR-105, Deferred). Platform Operator is the only actor: Event Owner takes no part in a topic migration (OQ-090). The steps below hold the minimum that the registry rules need.

## Preconditions

- Platform Operator is authenticated

## Main Success Scenario

1. Platform Operator requests that an event type uses a target topic.
2. System checks that the registry accepts changes. It checks that the event type has a registry entry, current or retired. It checks that the target topic is not the topic of that entry. It checks that every event type of the target topic has the same indicator 'regulated-payload' as this event type. It loads the latest version of this event type and of the event types of the target topic.
3. System calculates the retention and the maximum age of the target topic with the rule of UC-001 BR-010. This event type counts with the event types that already use the topic (BR-004).
4. System creates the target topic and its status topic when they do not exist, in the namespace that the indicator gives. It raises the retention of an existing target topic when the calculated value is larger. It configures the sinks of a topic that it creates, and a regulated topic listener for a topic of the 'regulated' namespace (UC-001 BR-007).
5. System ends the valid period of the current registry entry. At the same time, it starts the valid period of a new registry entry for the target topic (UC-001 BR-005). A retired event type stays retired (BR-008).
6. System checks that no other change was written to this event type or to an event type of the target topic since it loaded them (BR-009). It writes the new registry entry as a new version with the new topic. The new version keeps the owner and the other fields of the event type, with the overrides of retention, maximum age, maximum retry, maximum response size and stale period. The system keeps every earlier version (UC-001 BR-003). It makes the new version current for producers and the query service. It sends the audit record with the change type MIGRATE (UC-001 BR-016).
7. System publishes a status event that names the event type, the old topic, the target topic and the time of the change.
8. System confirms the change to Platform Operator and gives the new version and its valid period.

## Alternative Flows

### A1: Event Type Is Unknown

**Trigger:** The event type has no registry entry (step 2)  
**Flow:**

1. System rejects the request and names the event type.
2. Use case ends.

### A2: Target Topic Is the Current Topic

**Trigger:** The target topic is the topic of the current registry entry (step 2)  
**Flow:**

1. System rejects the request and names the topic.
2. Use case ends.

### A3: Another Change Was Written

**Trigger:** Another change of this event type or of an event type of the target topic was written since the system loaded them (step 6)  
**Flow:**

1. System rejects the request, writes nothing and names the event type that changed.
2. Use case ends.

### A4: Topic Cannot Be Created or Raised

**Trigger:** The system cannot create the target topic or its status topic, cannot raise the retention of the target topic, or cannot configure their sinks (step 4)  
**Flow:**

1. System rejects the request and names the topic or the sink that it cannot create or raise.
2. Use case ends.

### A5: Registry Is Not Available

**Trigger:** The system cannot write the new registry entry (step 6)  
**Flow:**

1. System tells Platform Operator that the change was not made.
2. Use case ends.

### A6: Registry Is Read-Only

**Trigger:** The registry is read-only (step 2)  
**Flow:**

1. System rejects the request and tells Platform Operator that the registry accepts no change (UC-001 BR-008).
2. Use case ends.

### A7: Status Event Cannot Be Published

**Trigger:** The system cannot publish the status event (step 7)  
**Flow:**

1. System tells Platform Operator that the change is in force and that the status event was not published. The system does not undo the change (BR-006).
2. Use case ends.

### A8: Indicator Differs on the Target Topic

**Trigger:** An event type of the target topic has another indicator 'regulated-payload' than this event type (step 2)  
**Flow:**

1. System rejects the request and names the target topic and the event types with the other indicator.
2. Use case ends.

### A9: Audit Record Cannot Be Sent

**Trigger:** The system cannot send the audit record (step 6)  
**Flow:**

1. System rolls back the write of the new version. The current registry entry stays in force.
2. System tells Platform Operator that the change was not made.
3. Use case ends.

## Postconditions

### Success Postconditions

- The registry holds a new version of the registry entry for the target topic, and every earlier version remains readable
- The events that the old topic holds stay on the old topic, unchanged
- The target topic and its status topic exist in the namespace that the indicator gives, they have sinks, the retention of the target topic covers every event type that uses it, and the system publishes the event deliveries of new events to the status topic of the target topic
- Producers and the query service resolve the event type to the target topic from the time of the change
- A status event records the change, unless the system could not publish it (A7); the change stays in force in that case (BR-006)

### Failure Postconditions

- The registry holds no partial registry entry
- The current registration of the event type stays in force, unless the registry entry for the target topic and its audit record were written (A7, BR-006)
- The system deletes no event and no topic, and it shortens the retention of no topic
- A target topic and a status topic that step 4 created stay, and a later request for the same target topic reuses them (BR-005)

## Business Rules

### BR-001: One Topic per Event Type

UC-001 BR-001 applies: one event type belongs to one topic at one time. This use case is the way to change that topic.

### BR-002: History Stays

The system never copies, changes or deletes an event of the old topic. A migration moves the registry entry only. The old status topic keeps the event deliveries of the old events.

### BR-003: Valid Periods

UC-001 BR-005 applies to the old and the new version. The valid period of the old version ends when the valid period of the new version starts.

### BR-004: Retention of the Target Topic

The retention and the maximum age of the target topic are the largest values that the event types of the topic set, this event type included (UC-001 BR-010). The global maximum is the upper limit (UC-001 BR-002). The system can raise the retention of an existing target topic and never shortens it. The topic of the old events keeps its retention. An event type that sets no value counts as the global maximum (OQ-190, OQ-216).

### BR-005: Created Topic Stays

The system never deletes a topic (UC-001 BR-007). A target topic and a status topic that step 4 created stay when a later step fails, and a later request for the same target topic reuses them.

### BR-006: Status Event Does Not Undo the Change

The change is in force when the new version is current (step 6). A failure to publish the status event at step 7 does not undo the change and does not remove the new version. The system tells Platform Operator that the status event was not published.

### BR-007: Query on the Old Topic

A query that names the old topic reads the old topic. A query that names an event type reads the topic that the registry gives. The system gives no warning that an event type moved.

### BR-008: Retired Event Type

A retired event type can migrate. The new version has the new topic and stays retired. Its valid period starts and ends at the time of the change. The audit record has the change type MIGRATE (OQ-193, OQ-215).

### BR-009: Concurrent Change

The migration uses an optimistic lock on this event type and on the event types of the target topic. A change at the same time fails (A3). A later change of the event type needs the owner of the version that the system read after the lock (OQ-192).

### BR-010: Owner and Namespace

A migration by Platform Operator needs no consent of the owner. The check of the owner in UC-001 BR-014 does not apply to it (OQ-214). The new version keeps the owner of the current entry. An event type always has an owner. When an owner names a new owner in a change (UC-001 BR-014), only the new owner changes the event type afterwards (OQ-191). The namespace of a topic follows the indicator 'regulated-payload' of its event types, so all event types of one topic have the same indicator (OQ-194).

### BR-011: Observability Record

The system publishes one observability record for each execution of this use case (FR-128). The record holds the timestamp, the duration and the outcome. The outcome is SUCCESS when the use case ends normally. The outcome is FAILED when a method catches an exception. The system publishes the record with Micrometer (C-020).
