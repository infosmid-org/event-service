# Use Case: Establish Asynch Event Listener

## Overview

**Use Case ID:** UC-004  
**Use Case Name:** Establish Asynch Event Listener  
**Primary Actor:** Subscriber  
**Goal:** Pass the matching events of one topic to a registered function as they arrive, in the order of a durable subscription, with no gap  
**Trigger:** Subscriber registers a listener for a subscriber name and a query  
**Status:** Draft  

**Requirements:** [FR-045, FR-046, FR-047, FR-051, FR-060, FR-061, FR-062, FR-068, FR-069, FR-071, FR-072, FR-078, FR-080, FR-081, FR-082, FR-083, FR-084, FR-085, FR-086, FR-090, FR-092, FR-093, FR-099, FR-100, FR-101, FR-108, FR-109, FR-110, FR-111, FR-112, FR-125, FR-128, NFR-002, NFR-006, NFR-010, NFR-012, NFR-021, C-009, C-010, C-012, C-019, C-020](../requirements.md)  
**Layers:** Service

## Preconditions

- Subscriber is authenticated
- The event registry holds the event types that the query can name (UC-001)

## Main Success Scenario

1. Subscriber registers a listener. The registration has a subscriber name, a function, a topic or event types that share a topic, and an age. It has criteria that compare equality of the correlation identity or of property values.
2. System makes the query plan and checks the age and the criteria as UC-003 BR-001 to BR-004 say.
3. System derives the name of the durable subscription from the subscriber name and a fingerprint of the criteria, without the age. It finds or creates the subscription as UC-003 BR-006 says, and it sends the audit record of a new subscription (UC-003 BR-015). It keeps the subscription open.
4. System retrieves the next messages of the subscription, in the order that the subscription gives.
5. System applies to each retrieved message the criteria that the subscription cannot apply.
6. System creates an event delivery with the status IGNORED for each message that does not pass, and acknowledges the message in the subscription.
7. System passes the passing events to the registered function in batches, as the batching policy of each event type says. Each batch keeps the order of the subscription.
8. The registered function processes the events. It confirms them, discards them or reports a failure.
9. System acknowledges the confirmed messages in the subscription. It creates an event delivery with the status DELIVERED for each confirmed event. It repeats steps 4 to 9 while the listener is registered.
10. Subscriber unregisters the listener.
11. System stops passing events and keeps the durable subscription with its position.

## Alternative Flows

### A1: Query Is Not Valid

**Trigger:** The check of the query plan fails (step 2)  
**Flow:**

1. System rejects the registration with the error that UC-003 names for the failure.
2. Use case ends.

### A2: Subscription Cannot Be Created

**Trigger:** The system cannot create the durable subscription or send its audit record (step 3)  
**Flow:**

1. System removes a subscription that it created. It rejects the registration with a retryable error that names the topic.
2. Use case ends.

### A3: Registered Function Fails

**Trigger:** The registered function reports a failure, or does not confirm the events within the acknowledgement timeout (step 8)  
**Flow:**

1. System creates an event delivery with the status FAILED for each event of the failed attempt.
2. System passes the events to the registered function again with a higher attempt number.
3. Use case continues at step 9 when the registered function confirms the events.
4. System moves the messages to the dead-letter queue when the retry limit is reached. It acknowledges them. It creates an event delivery with the status DEAD_LETTERED for each event.
5. Use case continues at step 4.

### A4: Registered Function Discards a Message

**Trigger:** The registered function discards a message (step 8)  
**Flow:**

1. System acknowledges the message in the subscription.
2. System creates an event delivery with the status DISCARDED for the event of the message.
3. Use case continues at step 9.

### A5: Registered Function Is Slow

**Trigger:** The registered function is still processing earlier events (step 7)  
**Flow:**

1. System stops retrieving messages until the registered function can take more events.
2. Use case continues at step 7.

### A6: Query Service Restarts

**Trigger:** The query service restarts while the listener is registered (step 9)  
**Flow:**

1. System finds the durable subscription of the query.
2. System continues from the position of the subscription and does not move it to the newest position.
3. Use case continues at step 4.

### A7: Subscriber Does Not Unregister

**Trigger:** Subscriber never unregisters the listener (step 10)  
**Flow:**

1. System keeps the durable subscription and its position.
2. The system removes the subscription when it is stale (UC-006).
3. Use case ends.

### A8: Subscriber Has No Permission on the Subscription

**Trigger:** Subscriber has no permission on its own durable subscription (step 3)  
**Flow:**

1. System rejects the registration and names the subscription.
2. Use case ends.

### A9: Broker Fails at Retrieval or Acknowledgement

**Trigger:** The broker fails when the system retrieves or acknowledges messages (step 4 or step 9)  
**Flow:**

1. System handles the failure as UC-003 A13 and A14 say. A failed retrieval is retried and then reported as a retryable error. A failed acknowledgement is retried up to the configured number of retries and then reported as a failure.
2. Use case continues at step 4 while the listener is registered.

## Postconditions

### Success Postconditions

- The registered function has received each matching event at least once, or its message went to the dead-letter queue after the retry limit
- No event is missing between the events that the log received before the registration and those that it received after
- The durable subscription holds the position of the query
- The status topic of the topic holds an event delivery for each event that the system handled. The event delivery has a status, a status time and a message

### Failure Postconditions

- No matching event is silently skipped
- A message that the registered function has not confirmed is not acknowledged in the subscription, until it goes to the dead-letter queue
- The registered function of another Subscriber does not receive an event of this query
- The event log is not changed

## Business Rules

### BR-001: Subscription First

The system creates the subscription before it retrieves any message of the query.

### BR-002: One Stream

The events that were published before the registration and those published after it are read from one durable subscription. The subscription keeps the progress of the query, so no event falls between them.

### BR-003: One Subscription

One query has one subscription on one topic: the subscriber name and a fingerprint of the criteria, without the age, give its name. The topic is the topic that the registry gives for the event types of the query.

### BR-004: No Reset to Newest

The system never moves an existing subscription to the newest position. A subscription that exists means that the query resumes.

### BR-005: Order From the Subscription

UC-003 BR-005 applies. A batch keeps the order of the subscription (OQ-186, OQ-189).

### BR-006: Query as Subscription

The criteria of the query create the durable subscription. The system applies the criteria that the subscription cannot apply when it retrieves the message. It passes only the events that pass the criteria to the registered function (UC-003 BR-006).

### BR-007: Batching Policy

UC-003 BR-007 applies to the batches that the registered function receives (OQ-189).

### BR-008: Retry and Dead Letter

The system retries a failed call. A message that reaches the retry limit goes to the dead-letter queue, and one message does not block the listener. A global configuration gives the retry limit, and an event type can override it.

### BR-009: Time to the Registered Function

A matching event that arrives while the listener is registered reaches the registered function within 2 seconds at the 95th percentile. The system passes the events of the age at registration at the rate at which the registered function takes them. This time is not the Ingestion Time of the index.

### BR-010: At-Least-Once

UC-003 BR-008 applies (OQ-189).

### BR-011: Own Queries Only

UC-003 BR-009 applies. Each event delivery carries the Subscriber identity (OQ-189).

### BR-012: Event Delivery

The system creates an event delivery for each event that it handles, as UC-003 BR-010 says. All listeners of a topic share its status topic.

### BR-013: Push to the Library

The library of the Subscriber receives the events that the Pulsar client pushes, so that the registered function does not poll (FR-084). The push is part of the solution and not a responsibility of the query service.

### BR-014: Permission on Own Subscription

The library of the Subscriber attaches to the durable subscription of its own query only. The Subscriber has permission on that subscription and has no consume permission on the event log (FR-093, UC-003 BR-009, OQ-164).

### BR-015: Result of the Registered Function

The listener calls the registered function and controls the state of each message. A confirmation acknowledges the message. A discard discards it (UC-003 A9). A failure is retried (A3). A message that fails or times out is retried until the retry limit, and then goes to the dead-letter queue. A global configuration gives the retry limit, and an event type can override it (OQ-185, OQ-188).

### BR-016: Broker Failures

UC-003 BR-014 applies to a failure of the retrieval or of the acknowledgement (A9). A Subscriber without permission on its subscription cannot register the listener (A8, OQ-217).

### BR-017: Observability Record

The library of the Subscriber publishes one observability record for each execution of this use case (FR-128). The record holds the timestamp, the duration and the outcome. The library uses Micrometer with OpenTelemetry (C-020). The outcome is SUCCESS when the operation ends normally. The outcome is FAILED when a method catches an exception (OQ-240, OQ-241).
