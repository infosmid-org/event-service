# Use Case: Subscribe and Fetch Events

## Overview

**Use Case ID:** UC-003  
**Use Case Name:** Subscribe and Fetch Events  
**Primary Actor:** Subscriber  
**Goal:** Receive the next events of one topic that match the criteria and the age, in the order of the durable subscription of the Subscriber  
**Trigger:** Subscriber asks for events with a subscriber name, a topic or event types, an age and criteria  
**Status:** Draft  

**Requirements:** [FR-033, FR-045, FR-046, FR-047, FR-048, FR-049, FR-050, FR-051, FR-052, FR-053, FR-054, FR-055, FR-060, FR-062, FR-064, FR-069, FR-080, FR-081, FR-082, FR-083, FR-085, FR-086, FR-090, FR-093, FR-096, FR-099, FR-100, FR-101, FR-102, FR-108, FR-109, FR-110, FR-111, FR-112, FR-125, FR-128, NFR-001, NFR-014, C-009, C-010, C-011, C-019, C-020](../requirements.md)  
**Layers:** API

## Preconditions

- Subscriber is authenticated
- The event registry holds the event types that the request can name (UC-001)

## Main Success Scenario

1. Subscriber asks for events. The request has a subscriber name, a topic or event types that share a topic, an age, the number of events wanted and a time limit. It has criteria that compare equality of the correlation identity or of property values.
2. System reads the registry and makes the query plan: one topic, the event types, the permitted age, the retry limit, the size limit and the batching policy of each event type.
3. System checks that the age is not longer than the permitted age.
4. System derives the name of the durable subscription from the subscriber name and a fingerprint of the criteria, without the age. It finds the subscription. When the subscription does not exist, the system creates it with the criteria that the broker can apply and sends the audit record of the subscription (BR-015). The subscription starts at the start of the age on the publish time.
5. System retrieves the next messages of the subscription, in the order that the subscription gives.
6. System applies the criteria that the subscription cannot apply to each retrieved message. For each message that does not pass, it creates an event delivery with the status IGNORED and acknowledges the message in the subscription.
7. System repeats steps 5 and 6 until it holds the number of events wanted, the size limit is reached or the time limit passes.
8. System groups the passing events in batches, as the batching policy of each event type says. It returns the batches and the name of the subscription to Subscriber. It creates an event delivery with the status DELIVERED for each event.
9. Subscriber acknowledges each event that it received, or discards it, or reports that it failed. It names the event identity and the subscription.
10. System acknowledges the confirmed messages in the subscription.

## Alternative Flows

### A1: Event Type Is Unknown

**Trigger:** The request names an event type that the registry does not hold (step 2)  
**Flow:**

1. System rejects the request and names the unknown event type.
2. Use case ends.

### A2: Event Types Are Not on the Topic

**Trigger:** The request names a topic that no registered event type uses, or an event type that is not on the named topic (step 2)  
**Flow:**

1. System rejects the request and names the topic and the event types that do not match.
2. Use case ends.

### A3: Event Types Are on Different Topics

**Trigger:** The event types of the request resolve to more than one topic (step 2)  
**Flow:**

1. System rejects the request and names the topics and the event types of each topic.
2. Subscriber sends a separate request for each topic.
3. Use case ends.

### A4: Age Is Too Long

**Trigger:** The age is longer than the permitted age (step 3)  
**Flow:**

1. System rejects the request and names the topic and the permitted age.
2. Use case ends.

### A5: Criteria Are Not Allowed

**Trigger:** The request names no topic and no event type, or a criterion is not an equality comparison of a permitted field, or the subscriber name is missing, or the number of events wanted is negative (step 1)  
**Flow:**

1. System rejects the request and names the missing or not allowed part.
2. Use case ends.

### A6: Criteria Are New

**Trigger:** The fingerprint of the criteria gives no existing subscription for the subscriber name (step 4)  
**Flow:**

1. System creates the new durable subscription and sends its audit record, as step 4 says (BR-015). It does not create the subscription a second time.
2. The earlier subscriptions of the subscriber name stay as they are.
3. Use case continues at step 5.

### A7: No Event Is Available

**Trigger:** No event passes the criteria before the time limit passes (step 7)  
**Flow:**

1. System returns an empty answer.
2. Use case ends.

### A8: Subscriber Does Not Confirm

**Trigger:** Subscriber does not confirm the events within the acknowledgement timeout (step 9)  
**Flow:**

1. System handles each event that Subscriber did not act on as a reported failure (A12 steps 1 to 3).
2. Use case ends.

### A9: Subscriber Discards a Message

**Trigger:** Subscriber discards a message through the API (step 9)  
**Flow:**

1. System acknowledges the message in the subscription.
2. System creates an event delivery with the status DISCARDED for the event of the message.
3. Use case continues at step 10.

### A10: Subscription Cannot Be Created

**Trigger:** The system cannot create the durable subscription or send its audit record (step 4)  
**Flow:**

1. System removes a subscription that it created. It ends the request with a retryable error that names the topic.
2. Use case ends.

### A11: Subscriber Does Not Return

**Trigger:** Subscriber makes no further request after the answer (step 10)  
**Flow:**

1. System keeps the durable subscription and its position.
2. The system removes the subscription when it is stale, and sends the audit record with the change type TIMEOUT (UC-006 BR-009).
3. Use case ends.

### A12: Subscriber Reports a Failure

**Trigger:** Subscriber reports that it could not process an event (step 9)  
**Flow:**

1. System creates an event delivery with the status FAILED for the event, and does not acknowledge the message.
2. The subscription gives the message again at the next request, with a higher attempt number.
3. System moves the message to the dead-letter queue when the retry limit is reached. It creates an event delivery with the status DEAD_LETTERED for the event.
4. Use case continues at step 10 for the other events.

### A13: Broker Fails at Retrieval

**Trigger:** The broker fails when the system retrieves messages (step 5)  
**Flow:**

1. System retries the retrieval until the time limit passes.
2. System ends the request with a retryable error that names the topic.
3. Use case ends.

### A14: Acknowledgement Fails

**Trigger:** The broker fails when the system acknowledges messages (step 10)  
**Flow:**

1. System retries the acknowledgement up to the configured number of retries.
2. System creates an event delivery with the status FAILED for each event that it could not acknowledge, and tells Subscriber that the acknowledgement failed.
3. Use case ends.

### A15: Subscriber Closes the Subscription

**Trigger:** Subscriber asks to close its subscription by its name after the answer (step 10)  
**Flow:**

1. System checks that the subscription belongs to Subscriber, and rejects the request when it does not.
2. System deletes the subscription with its unacknowledged messages and sends the audit record with the change type DELETE (BR-015).
3. When the audit record cannot be sent, the system tries the send again up to 3 times. After the third failed retry, it reports a failure to Subscriber.
4. Use case ends.

## Postconditions

### Success Postconditions

- Subscriber holds the events that match the request, in the order of the durable subscription
- The durable subscription holds the position of the Subscriber for the criteria, and a new subscription has an audit record
- The status topic of the topic holds an event delivery for each event that the system handled. The event delivery has a status, a status time and a message

### Failure Postconditions

- The system never presents an error as an empty answer
- A message that Subscriber has not confirmed is not acknowledged in the subscription
- Another Subscriber cannot use the subscription of the request
- The event log is not changed
- The system creates no subscription without its audit record

## Business Rules

### BR-001: One Topic per Query

Every request resolves to one topic: the topic that the registry gives for the event types of the request, or a topic that a registered event type uses. Event types share a request only when they share a topic. The request has no topic that no event type uses.

### BR-002: Equality Only

Criteria compare equality only. An AND condition joins fields, and an OR condition joins values of one field.

### BR-003: Empty Answer

The system gives an empty answer only when no event matches the criteria before the time limit. An error never looks like an empty answer.

### BR-004: Age on Publish Time

The age uses the publish time. The system applies the age only when it creates the subscription. The age of the first use gives the start of the subscription. A later request with the same criteria continues at the next message that the Subscriber has not received. The system never shortens an age. It rejects an age that is longer than the permitted age. A global configuration gives the permitted age, and an event type can lower it.

### BR-005: Order From the Subscription

The system returns the events in the order that the durable subscription gives. The system does not sort them. A batch keeps the order of the subscription (OQ-186).

### BR-006: Query as Subscription

The subscriber name and a fingerprint of the criteria, without the age, give the name of the durable subscription. The answer gives that name. Subscriber uses it to acknowledge, discard, fail or close (OQ-184). The criteria that the subscription cannot apply are applied when the system retrieves the message, and only the events that pass are returned. The subscription keeps the position of the query. A Subscriber that changes the criteria gets a new subscription.

### BR-007: Batching Policy and Size

For the batching policy NONE, a batch holds one event. For the batching policy UP_TO, a batch holds up to the maximum batch size of events. The answer holds events up to a size limit in bytes. A global configuration gives it, 5 MB by default, and an event type can override it. An answer holds at least one event. The size limit governs the maximum, so a large number of events wanted adds nothing (OQ-182, OQ-183).

### BR-008: At-Least-Once

The system delivers an event at least once. The Subscriber drops a repeated event by its event identity.

### BR-009: Own Queries Only

A Subscriber receives the events of its own subscriptions only. A Subscriber has no consume permission on the event log. A Subscriber that reads through the library of UC-004 has permission on its own subscription only (FR-093, OQ-164). An Event Owner may also act as a Subscriber to any event (FR-091). For now, each Subscriber may read each topic, and the system does not check a permission to read the topic (FR-099).

### BR-010: Event Delivery

The system creates an event delivery for each event that it handles. The event delivery has the event identity, a status, a status time and a message. The system publishes it to the status topic of the topic of the event. A message that does not pass the criteria has the status IGNORED. A message that the Subscriber discards through the API has the status DISCARDED. The system acknowledges that message.

### BR-011: Retry Limit

A global configuration gives the number of attempts before a message goes to the dead-letter queue, and an event type can override it.

### BR-012: Operations on a Received Event

Subscriber acknowledges, discards or fails each event that it received, by the event identity and the subscription. An event that Subscriber does not act on counts as not confirmed (A8). An operation on an event that the system filtered out (status IGNORED) has no effect and gives no error. The request continues until the time limit passes (OQ-181). An operation exists only on an event of a subscription of the Subscriber. Apart from the creation of the subscription, no operation on an event without a subscription exists (OQ-220). The system rejects an operation on an event of another subscription (BR-009).

### BR-013: Acknowledgement Timeout

A global configuration gives the acknowledgement timeout, and an event type can override it. An event that Subscriber does not confirm within the timeout counts as not confirmed (A8, OQ-179).

### BR-014: Broker Failures

The system retries a retrieval until the time limit passes, and then reports a retryable error (A13). It retries an acknowledgement up to the configured number of retries, and then reports a failure (A14, OQ-180).

### BR-015: Audit Trail of the Subscription

The system sends one audit record to the subscription change index for each change of a subscription (FR-125). The record has an `id` that is a UUIDv7, a `timestamp`, a `change_type` and the property `event_subscription`. All field names of the record are in snake_case (UC-004 BR-023). The property is a JSON object with the subscription name, the event types, the topic, the age and all other criteria. The change type is CREATE for a new subscription and DELETE when Subscriber closes it (A15). The change type RE-ESTABLISH applies when the system creates a new subscription for a query after it deleted the old one (UC-006 A4). The change type TIMEOUT applies to a stale subscription that the system removes (OQ-212).

### BR-016: Request Limits

A request needs a subscriber name. The number of events wanted cannot be negative. A time limit longer than the time that the interface allows for a request ends with the time-out of the interface (OQ-183).

### BR-017: Observability Record

The system publishes one observability record for each execution of an operation of this use case: a request for events, an acknowledgement, a discard, a failure report and the closing of a subscription (FR-128). The record holds the timestamp, the duration and the outcome. The outcome is SUCCESS when the operation ends normally. The outcome is FAILED when a method catches an exception. The system publishes the record with Micrometer, and the library and the service use OpenTelemetry (C-020).
