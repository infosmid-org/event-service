# Use Case: Establish Asynch Event Listener

## Overview

**Use Case ID:** UC-004  
**Use Case Name:** Establish Asynch Event Listener  
**Primary Actor:** Subscriber  
**Goal:** Pass the matching events of one topic to a registered function as they arrive, with no gap  
**Trigger:** Subscriber registers a listener for a subscriber name and a query  
**Status:** Approved  

**Requirements:** [FR-029, FR-033, FR-045, FR-046, FR-047, FR-048, FR-049, FR-050, FR-051, FR-052, FR-054, FR-055, FR-060, FR-061, FR-062, FR-064, FR-068, FR-069, FR-071, FR-072, FR-078, FR-080, FR-081, FR-082, FR-083, FR-084, FR-085, FR-086, FR-090, FR-092, FR-093, FR-099, FR-100, FR-101, FR-102, FR-108, FR-109, FR-110, FR-111, FR-112, FR-125, FR-128, FR-132, FR-135, NFR-002, NFR-010, NFR-012, NFR-014, NFR-021, C-009, C-010, C-011, C-012, C-019, C-020](../requirements.md)  
**Layers:** Service

## Preconditions

- The library has loaded its own copy of the event registry from the application resource (BR-025)
- Each topic of a registered event type has its status topic and its dead-letter topic (UC-001 BR-007)
- The subscription audit topic exists (UC-001 BR-020)

## Main Success Scenario

1. Subscriber registers a listener with a subscriber name, a function, a query and, when needed, the indication to recreate the subscription (BR-004, BR-018, BR-027, BR-028, BR-029).
2. System checks the subscriber name, that the query is complete, and that each criterion and expression is valid (BR-018, BR-019).
3. System determines the one topic of the query from its registry copy and checks the age (BR-020, BR-021).
4. System creates the durable subscription of the query, with its start at the age, and sends the audit record (BR-003, BR-023). When the subscription exists, the system uses it (A9), or recreates it when the registration asks for this (A12).
5. System retrieves the next message of the subscription, in the order that the subscription gives.
6. System checks the event type and the other criteria of the query on the received message (BR-006).
7. System creates an event delivery with the status IGNORED for a message that does not pass, and then acknowledges it (BR-012).
8. System passes the event that passes to the registered function, and waits for its result before it retrieves the next message (BR-007).
9. The registered function processes the event and confirms it.
10. System creates an event delivery with the status DELIVERED for the confirmed event, and then acknowledges the message (BR-012). It repeats steps 5 to 10 while the listener is registered.
11. Subscriber unregisters the listener.
12. System stops the listener and keeps the durable subscription with its position.

## Alternative Flows

### A1: Query Is Not Valid

**Trigger:** The registration lacks a part, has a part that is not permitted, or has a listener identity that is already registered (step 2 or step 3, BR-029)  
**Flow:**

1. System rejects the registration and names the part that is not permitted.
2. System publishes the observability record with the outcome INVALID_INPUT (BR-017).
3. Use case ends.

### A2: Subscription Cannot Be Created

**Trigger:** The system cannot create the durable subscription or send its audit record (step 4)  
**Flow:**

1. System removes a subscription that it created.
2. System rejects the registration with an error that names the topic and permits a new attempt.
3. System publishes the observability record with the outcome FAILED (BR-017).
4. Use case ends.

### A3: Registered Function Fails

**Trigger:** The registered function reports a failure, or does not answer within the acknowledgement timeout (step 9)  
**Flow:**

1. System creates an event delivery with the status FAILED for the event.
2. System passes the event to the function again, until a confirmation or the retry limit of its event type (BR-008).
3. At the retry limit, the system moves the message to the dead-letter queue.
4. System creates an event delivery with the status DEAD_LETTERED for the event, and then acknowledges the message.
5. System logs an error and publishes the observability record of the delivery failure (BR-024).
6. Use case continues at step 5.

### A4: Registered Function Discards a Message

**Trigger:** The registered function discards a message (step 9)  
**Flow:**

1. System creates an event delivery with the status DISCARDED for the event.
2. System then acknowledges the message in the subscription.
3. Use case continues at step 5.

### A5: Registered Function Is Slow

**Trigger:** The registered function still processes the earlier event (step 8)  
**Flow:**

1. System retrieves no more messages until the function gives the result of the earlier event (BR-007).
2. Use case continues at step 8.

### A6: Pulsar Fails or Is Not Reachable

**Trigger:** The system cannot reach Pulsar, or Pulsar refuses a retrieval, an acknowledgement, an event delivery or a dead letter (step 5, 7, 9 or 10)  
**Flow:**

1. System tries again with a delay that increases after each attempt (BR-016).
2. System reports the problem after the permitted number of retries. It then starts the count and the delay again, and continues to try (BR-016).
3. System continues from the position of the subscription when Pulsar answers again.
4. Use case continues at step 5.

### A7: Subscriber Does Not Unregister

**Trigger:** The Subscriber Application stops and does not unregister the listener (step 11)  
**Flow:**

1. System keeps the durable subscription and its position.
2. Use case ends.

### A9: Subscription Exists

**Trigger:** The subscription of the query exists already, for example after a restart, and the registration does not ask to recreate it (step 4)  
**Flow:**

1. System uses the subscription at its position and does not apply the age again.
2. System sends the audit record with the change type RE-ESTABLISH (BR-023).
3. Use case continues at step 5.

### A10: Expression Cannot Be Evaluated

**Trigger:** An expression of the query gives an error on a received message (step 6)  
**Flow:**

1. System creates an event delivery with the status FAILED and the error as its reason.
2. System logs the expression, the message as JSON and the error, and publishes the error to observability (BR-026).
3. System tries the message again, up to the retry limit of its event type (BR-008).
4. At the limit, the system moves the message to the dead-letter queue, creates an event delivery with the status DEAD_LETTERED, and then acknowledges the message.
5. System logs an error and publishes the observability record of the delivery failure (BR-024).
6. Use case continues at step 5.

### A11: Event Type Is Unknown

**Trigger:** The registry copy does not hold the event type of a received message (step 6)  
**Flow:**

1. System creates an event delivery with the status UNKNOWN for the event.
2. System then acknowledges the message and does not check the criteria of the query.
3. Use case continues at step 5.

### A12: Subscriber Asks to Recreate the Subscription

**Trigger:** The registration asks to recreate the subscription, and the subscription of the query exists already (step 4)  
**Flow:**

1. System deletes the subscription (BR-004).
2. After the deletion completes, system sends the audit record with the change type DELETE (BR-023).
3. System creates the subscription again, with its start at the age (BR-021).
4. System sends the audit record with the change type CREATE (BR-023).
5. Use case continues at step 5.

### A13: Message Is Not an Event

**Trigger:** A received message holds no event that the system can read, for example a message that another program published (step 6)  
**Flow:**

1. System moves the message to the dead-letter queue and acknowledges it.
2. System logs an error and publishes the observability record of the delivery failure (BR-024).
3. System creates no event delivery, because the message has no event identity.
4. Use case continues at step 5.

## Postconditions

### Success Postconditions

- A listener of the subscription has received each matching event at least once, or its message is in the dead-letter queue
- No event is missing between the events before the registration and the events after it, unless the registration asks to recreate the subscription
- The durable subscription holds the position of the query
- The status topic of the topic holds an event delivery for each event that the system handled
- The system has published the observability records of the execution

### Failure Postconditions

- The system never skips a matching event without an event delivery or an error
- The system acknowledges a message that passes the criteria only after a confirmation, a discard or its move to the dead-letter queue
- A listener with another subscription name does not move the position of this subscription
- The system creates no subscription without its audit record
- The event log is not changed

## Business Rules

### BR-001: Subscription First

The system creates the subscription before it retrieves any message of the query.

### BR-002: One Stream

One durable subscription gives the events before the registration and the events after it. So no event falls between them.

### BR-003: One Subscription

One query has one subscription on one topic. The subscriber name and a fingerprint of the query give its name. The fingerprint includes these parts:

- the topic and the event types
- the correlation identity
- the property criteria with their operators
- the expressions

The fingerprint does not include the age. The order of the event types, the criteria and the expressions does not change the fingerprint. The subscription name contains no `:`, no `/` and no whitespace. Listeners with the same subscriber name and the same parts share this subscription. These listeners can be in the same Subscriber Application or in different ones. The subscription is shared: it splits the events between its listeners, and each event goes to one of them. BR-005 gives the order of the events. The system accepts each listener with a different listener identity (BR-029), and makes no other check.

### BR-004: Recreation of the Subscription

The registration can ask the system to recreate the subscription. Without this indication, the system uses an existing subscription as it is. It never moves the subscription, and the query resumes at its position.

When the registration asks for the recreation and the subscription exists, the system deletes the subscription. It then creates the subscription again, with its start at the age (BR-021). A listener with the same subscription name continues on the new subscription (BR-003). When the subscription does not exist, the indication has no effect. The system never deletes an event.

### BR-005: Order From the Subscription

The system does not sort the events. A listener that is alone on its subscription receives the events in the order that the durable subscription gives. When several listeners share the subscription (BR-003), the system does not keep an order between the events of the different listeners.

### BR-006: Query as Subscription

The subscription applies the age only. The system checks all other criteria on each received message, before it calls the function:

- the event type, when the query names event types
- the correlation identity
- the property criteria
- the expressions

A message passes when it meets all the criteria of the query (BR-019).

### BR-007: One Event at a Time

The listener passes one event at a time to the registered function. It retrieves the next message only after the function gives the result of the earlier event, or after the timeout of that event. A result is a confirmation, a discard or a failure. After a timeout, the earlier call can still run while the next call starts. The listener does not group events in batches, and a registration gives no batch size.

### BR-008: Retry and Dead Letter

The event type of each message gives its retry limit. An event type without a value uses the global configuration property. The retry limit counts the retries after the first call. So a retry limit of 3 gives 4 calls, and the event delivery with the status DEAD_LETTERED has the attempt number 4. A message that reaches the limit goes to the dead-letter topic of its topic (UC-001 BR-007). One message does not block the listener.

### BR-009: Time to the Registered Function

A matching event that arrives while the listener is registered reaches the function within 2,000 ms at the 95th percentile. The system passes older events at the rate at which the function takes them. This time is not the Ingestion Time of the index.

### BR-010: At-Least-Once

A listener of the subscription receives each matching event one time or more (BR-003). The Subscriber uses the event identity to drop a repeat.

### BR-011: Own Queries Only

The function receives the events of its own subscription only. The system accepts the subscriber name as the Subscriber gives it, and does not authenticate it. Each event delivery carries this name.

### BR-012: Event Delivery

The system creates an event delivery for each event that it handles. It has the event identity, the subscriber name, the attempt number, a status, a status time and a message. The system publishes it to the status topic of the topic. All listeners of a topic share that status topic. The system publishes the event delivery before it acknowledges the message. So a delivery that Pulsar refuses does not go missing (A6). After a restart, the system can publish the event delivery of a message again (BR-010).

### BR-013: Push to the Library

The library of the Subscriber receives the events that the Pulsar client pushes. So the registered function does not poll (FR-084).

### BR-014: Permission on Own Subscription

The library consumes the event log through the durable subscription of its own query only (FR-093). The Subscriber can publish to the status topics, the dead-letter topics and the subscription audit topic. The library publishes its event deliveries, dead letters and audit records there.

### BR-015: Result of the Registered Function

The listener calls the registered function and controls the state of each message. A confirmation acknowledges the message. A discard acknowledges it with the status DISCARDED. A failure or a timeout starts a retry (BR-008). The event type of each message gives its acknowledgement timeout. An event type without a value uses the global configuration property.

### BR-016: Broker Failures

The configuration property `message-bus-max-retries` gives the permitted number of retries, with a default of 5. The delay before the first retry is 5 s. The delay doubles after each retry, up to a maximum of 60 s. A global configuration can change these two delays. It applies to each operation on Pulsar that the library tries again. After these retries, the library logs the problem and publishes an observability record with the outcome FAILED. The library continues to try while the listener is registered.

The library counts the failed retries of each operation. The count goes back to zero in each of these cases:

- the listener receives a message
- the connection to Pulsar comes back after a failure
- the library reports the problem

After a reset, the next delay is the first delay again, and it doubles as before. So the library reports the problem again after each further set of permitted retries.

### BR-017: Observability Record

The library publishes a separate observability record for each of these operations (FR-128):

- the registration of the listener
- the processing of an event that passes the criteria and goes to the registered function
- each call of the registered function

A message that does not pass (step 7), an unknown event type (A11), an expression error (A10) and a message that is not an event (A13) give no processing record. Each expression error (BR-026) and each delivery failure (BR-024) gives its own record with the outcome FAILED. Each record holds the timestamp, the duration and the outcome. The outcome is SUCCESS when the operation ends normally. The outcome is FAILED when a delivery fails (BR-024) or a method catches an exception. The outcome is INVALID_INPUT when the system rejects a query that is not valid. The library uses Micrometer with OpenTelemetry (C-020).

### BR-018: Parts of the Query

A registration has a subscriber name and a function. A subscriber name contains no `:`, no `/` and no whitespace, and has a maximum of 100 characters. Its query has a topic, event types, or both. The query can also have these parts:

- an age, as a duration
- a correlation identity
- property criteria, each with a name, a value and an optional operator
- expressions

A registration without an age has an age of zero. A registration can also have the indication to recreate the subscription (BR-004). Without this indication, the system does not recreate it.

### BR-019: Criteria Evaluation

The operator of a property criterion is one of `==`, `!=`, `<`, `<=`, `>`, `>=` and `matches`. The default is `==`. A property value is a string, so an ordering operator compares text. The operator `matches` compares the value as a regular expression, which must match the whole value. The system rejects a pattern that is not valid. A message without the property does not meet the criterion.

A name of an event type is compared with the event type of the message. The correlation identity compares equality.

Each expression is a SpEL expression that gives true or false. It has a maximum of 1,024 characters. The system rejects a longer expression. The system evaluates it against the loaded event. An expression can read each attribute of the event, for example `eventType` or `correlationId`. In an expression, `properties` is a map and `payload` is the parsed JSON. The system rejects an expression with a syntax that is not valid.

An OR condition joins the event types, and the `==` criteria of one property name. An AND condition joins all other criteria and all expressions.

### BR-020: One Topic per Query

The event types determine the topic, as the registry gives it. All event types of one query must share that topic. A query can name a topic without event types, when a registered event type uses it. A query with a topic and event types is valid only when each event type is on that topic. The system rejects an unknown event type and names it.

### BR-021: Age on Publish Time

The age uses the publish time. The system applies the age of the registration only when it creates the subscription. This happens the first time, and when the registration asks to recreate the subscription (BR-004). A global configuration gives the permitted age, and an event type can lower it. A query with several event types takes the largest permitted age of those types. A query with a topic only uses all event types of the topic. The system rejects a longer age and names the permitted age. It never shortens an age.

### BR-022: Continue After a Restart

A listener that the Subscriber registers again continues at the position of its subscription. It continues within 60 seconds after the restart (NFR-012).

### BR-023: Audit Record of the Subscription

The system publishes one audit record to the subscription audit topic for each start of a listener (FR-125). When the registration asks to recreate the subscription, the system publishes two records: DELETE, then CREATE (A12). It sends the DELETE record after the deletion completes. A sink copies it to the subscription change index. The change type is CREATE when the system creates the subscription, also when it recreates it (BR-004). It is DELETE when the system deletes the subscription to recreate it (A12). It is RE-ESTABLISH when the subscription exists already. The record has an `id` that is a UUIDv7, a `timestamp`, a `change_type` and the property `event_subscription`. All field names of the record are in snake_case. This property is a JSON object with these fields:

- `name`, the subscription name
- optionally `topic`, `event_types`, `age` and `correlation_id`
- optionally `properties`, a list of criteria with `name`, `operator` and `value`
- optionally `expressions`, a list of SpEL expressions

The record has no length limit of its own. When Pulsar rejects the record, the system cannot send it (A2).

### BR-024: Delivery Failure

A delivery fails when the registered function reports a failure, does not answer in time, or a message goes to the dead-letter queue. For each failure, the library logs an error and publishes an observability record with the outcome FAILED. Monitoring raises the alert of NFR-021 from these records.

### BR-025: Registry Copy of the Library

The library loads the event registry from its own copy of the application resource at start, and keeps it in memory (FR-029). It does not read the registry from the service. Each entry has the version 1. The copy of the library and the copy of the service come from the same release. When the copy holds the event type of a message but not its version, the library uses the latest version of that event type.

The library checks the entries with the rules of UC-001, and the Subscriber Application does not start when one fails. The library has the global values of UC-001 BR-023, with the same defaults. The operator gives the library and the event service the same values.

The library does not create topics, indexes, ingest pipelines or sinks, unless the Subscriber Application includes the setup of UC-001 steps 6 to 8 explicitly. The event service includes this setup and does it at its start. A Subscriber Application without the setup needs only the permissions of BR-014.

### BR-026: Expression Error

When an expression gives an error on a message, the delivery fails (A10). The library logs the expression, the message as JSON and the error. It also publishes the error to observability, with the outcome FAILED. It does this at each attempt.

### BR-027: Registration by Marker

The Subscriber can mark a function as a listener, instead of it giving all the parts in code. The system then registers the function with the query that the marker gives. The marker has these values:

- the subscriber name, which is the main value of the marker and is required. The marker can also give it as the named value `subscriber`
- optionally the topic
- optionally the event types, as a list of names
- optionally the age, as text
- optionally the indication to recreate the subscription (BR-004)

The age is text in one of two forms. The simple form is a number and a unit, for example `30s`, `5m`, `2h` or `1d`. A number without a unit is in ms. The second form is an ISO-8601 duration, for example `PT30S`. The system rejects an age that has neither form (A1).

The subscriber name is the main value of the marker, and it is always required. The marker can give it as the main value, as the named value `subscriber`, or as both with the same name. A marker that gives two different names is not valid (A1). The marker names each other value when it gives it. A marker without a topic and without an event type is not valid (BR-018), so the start of the application stops (BR-028).

The marker is valid only on a function that has the same parameter and result as the function of a listener: it takes one event and gives one result. The system rejects a marked function with another parameter or result, and names it (A1). The marker is also valid only on a function of the component itself. A marked function that belongs to the type of the component and not to the component is not valid, and the system names it (A1).

A marker has no correlation identity, property criteria or expressions. So the query has none of these. The system passes one event at a time to the marked function (BR-007). A value that the marker does not give has the default of BR-018. The system applies BR-018, BR-019, BR-020 and BR-021 to the values of a marker in the same way as to any other registration.

### BR-028: Registration at Start

The application can give listeners in two ways. The system finds both ways when the application starts, and registers each listener that it finds:

- Each component of the application that is a listener is registered as it is.
- Each function with the marker (BR-027) in a component of the application is registered with the query of its marker. The system calls this function for each event that passes the query.

The system looks only at the components that the application creates one time for its full life. It ignores, without an error, a component that the application creates again for each use or for each scope. It also ignores the components of the application framework.

The system applies the rules of this use case to each registration in the same way (BR-018). A registration that is not valid stops the start of the application, and the system names the component and the function (A1).

### BR-029: Listener Identity

Each registered listener has a listener identity. The system uses it to find a listener that is registered two times in one Subscriber Application. It does not compare the listeners of different applications, so each instance of an application can register the same listener (BR-003). The subscriber name alone does not identify a listener, because several listeners can share a subscription (BR-003). The listener identity has two parts:

- the subscriber name
- the identity of the listener

For a marked function (BR-027), the identity of the listener is the component and the function that has the marker. A listener component can give its own identity of the listener. When it gives none, the component itself is the identity of the listener.

The system rejects a registration with a listener identity that is already registered in the Subscriber Application (A1), and names the listener identity. The listener that is already registered continues. After the Subscriber unregisters a listener (step 11), its listener identity is free again.
