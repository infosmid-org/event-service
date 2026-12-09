# Use Case: Maintain Event Index

## Overview

**Use Case ID:** UC-008  
**Use Case Name:** Maintain Event Index  
**Primary Actor:** Platform Operator  
**Goal:** See if the messages of each topic reached the index, with their ingestion times and problems, so that the Platform Operator knows if the index is synchronized  
**Trigger:** Platform Operator asks for the index status, or the period of the asynchronous job of the system ends (A5)  
**Status:** Draft  

**Requirements:** [FR-015, FR-035, FR-039, FR-040, FR-094, FR-107, FR-113, FR-123, FR-124, FR-125, FR-126, FR-127, FR-128, FR-129, NFR-003, NFR-009, NFR-016, NFR-019, NFR-020, C-002, C-003, C-017, C-018, C-020](../requirements.md)  
**Layers:** API

The replication to the index needs no maintenance. Pulsar IO copies the topics of the event types, and the system configures it when it creates the topic (UC-001 BR-007). This use case checks the result.

## Preconditions

- Platform Operator is authenticated, for a request of the Platform Operator
- Each topic of an event type and each status topic has a sink (UC-001 BR-007)
- Each topic of the 'regulated' namespace has a regulated topic listener (UC-001 BR-007)
- Elasticsearch holds the event index, the event delivery index and the two audit indexes, each with a strict mapping
- The system keeps a map of topics with the last 2 messages that it sent to each topic (BR-008)
- The ingest pipeline of Elasticsearch adds the field 'ingested_at' to each document (FR-127)
- A global configuration property gives the period of the asynchronous job (BR-012)

## Main Success Scenario

1. Platform Operator asks for the index status.
2. System checks that Platform Operator may read the index status.
3. System reads the map of topics. For each topic, the map holds the last 2 messages that the system sent to it, each with its identity and its publish time.
4. System asks the index of each topic for each message of the map, by its identity (BR-013).
5. System marks each message that the index holds as synchronized. It calculates the ingestion time from the Ingested At time of the index document. It logs the ingestion time and updates the minimum, maximum and average of the topic (BR-009).
6. System reports the URL of Elasticsearch and the list of topics. For each topic, it reports its messages, whether the index holds them, the latest, minimum, maximum and average ingestion time, and each problem.
7. System publishes the observability record of the execution (BR-011).

## Alternative Flows

### A1: Platform Operator Is Not Permitted

**Trigger:** Platform Operator may not read the index status (step 2)  
**Flow:**

1. System refuses the request.
2. System publishes the observability record with the outcome FAILED (BR-011).
3. Use case ends.

### A2: Map Holds No Message

**Trigger:** The map holds no message for any topic (step 3)  
**Flow:**

1. System reports the URL of Elasticsearch and that the map holds no message, because no message exists on any topic yet (BR-008).
2. Use case continues at step 7.

### A3: Index Is Not Available

**Trigger:** The index does not answer (step 4)  
**Flow:**

1. System reports that it cannot reach the index and gives no status of the messages. In a periodic run, the system logs the problem and sends no report.
2. System publishes the observability record with the outcome FAILED (BR-011).
3. Use case ends.

### A4: Message Is Not in the Index

**Trigger:** The index does not hold a message of the map (step 5)  
**Flow:**

1. System marks the message as pending when its age is within the freshness limit (BR-004).
2. System marks the message as a problem when its age is longer than the freshness limit. The report names the topic, the identity of the message and the age.
3. Use case continues at step 6.

### A5: Period of the Job Ends

**Trigger:** The period of the asynchronous job ends (step 1)  
**Flow:**

1. System starts the calculation without an actor (BR-012).
2. System does steps 3 to 5 for the map.
3. System publishes the latest ingestion time of each topic as observability data (BR-012).
4. Use case continues at step 7.

## Postconditions

### Success Postconditions

- Platform Operator holds the URL of Elasticsearch and the status of each message of the map: synchronized, pending or a problem
- Platform Operator holds the latest, minimum, maximum and average ingestion time of each topic that has a message in the index
- For a periodic run, the system has published the ingestion time of each topic as observability data
- The system has published an observability record with the outcome SUCCESS
- The index, the topics and the sinks are not changed

### Failure Postconditions

- The system changes no index, no topic and no sink
- The system never reports a message as synchronized when the index does not hold it
- The event log is not changed
- The system has published an observability record with the outcome FAILED

## Business Rules

### BR-001: Strict Mapping

The index refuses a document with an unknown field. A refusal stops the sink, so that no event is dropped in silence (FR-039, FR-040). The system raises an alert (NFR-020).

### BR-002: Log Not Stopped

A stopped sink or listener does not stop the event log. The event log accepts and keeps events during an outage of the index of up to 1 hour (NFR-009).

### BR-003: Components of the Copy

Pulsar IO copies all topics of the event types, all status topics and the audit topics to Elasticsearch. The system configures a sink for each topic when it creates the topic. It needs no maintenance by an operator (FR-123). The sinks write to the event index, the event delivery index and the two audit indexes only. Each sink uses an index user with write permission on those indexes only (FR-094, NFR-016). The events go to the event index. The event deliveries go to the event delivery index.

A regulated topic listener reads each topic of the 'regulated' namespace. It removes the payload from each message and writes the copy to the regulated replication topic. A sink copies the regulated replication topic to the event index. The listener writes to the regulated replication topic only (FR-107).

### BR-004: Freshness

A sink places an event in the index within 5 seconds at the 95th percentile (NFR-003). The freshness limit of this use case is 5 seconds. It applies to a message that the index does not hold. The system marks such a message as pending within the limit, and as a problem after it. The system does not mark a slow ingestion time as a problem, because NFR-003 allows 5 percent of events to take longer (OQ-237). The system logs each ingestion time instead (BR-009). The system gives the index delay of each topic as a metric (NFR-019).

### BR-005: Status Topic Cleanup

The system deletes a message of a status topic only after the sink has confirmed that the index holds the copy of the message (FR-113).

### BR-006: Index Is Not Read for Event State

The query service does not read the index to determine the state of an event for a query (C-018). C-018 allows the index status of FR-126 to read the index. The index status checks that the copy of an event of the map exists. It does not use the result for a query.

### BR-007: No Rebuild of an Index

The system never rebuilds an index from the log. The management of the data in Elasticsearch, such as a backup, is outside the system (OQ-166, OQ-207, OQ-208). The status topics lose a message when the sink confirms its copy (BR-005). After the cleanup, the index is the only record of an event delivery.

### BR-008: Map of Last Messages

The system keeps in memory a map of topics. For each topic, the map holds at most the last 2 messages that the system sent to it and that Pulsar acknowledged (OQ-221, OQ-236). The map holds the identity and the publish time of each message. At startup, the system loads the last 2 messages of each topic from the log, so a restart does not empty the map. The system adds a message to the map after Pulsar acknowledges the write. UC-002 does this when it publishes an event (FR-126). Each use case that sends a message to a topic does the same.

### BR-009: Ingestion Time

The ingestion time of a message is the time from its publish time to the value of the field 'ingested_at' of its index document (OQ-222). Elasticsearch sets the field in a processor of the ingest pipeline of the index. The system logs each ingestion time when it checks it (OQ-237). The system keeps a running minimum, maximum and average of the ingestion times of each topic in memory. The latest ingestion time of a topic is the ingestion time of the newest message of the map of that topic (OQ-236). The report gives the latest, minimum, maximum and average ingestion time of each topic.

### BR-010: Index Status Changes No Component

The index status reads the map and the index. It does not repair, restart or change a sink, a listener, a topic or an index. It changes only the running minimum, maximum and average of the ingestion times in memory (BR-009).

### BR-011: Observability

Each execution of this use case publishes an observability record with the timestamp, the duration and the outcome. A request of the Platform Operator and a periodic run each have their own record (OQ-241). The outcome is SUCCESS when the execution ends normally, and FAILED when a method catches an exception (OQ-240). The system publishes the record with Micrometer as spans and metrics (FR-128, C-020, OQ-239).

### BR-012: Periodic Run

An asynchronous job of the system runs the calculation of the ingestion time at a period. A global configuration property of the application gives the period (FR-129, OQ-242). The job has no actor and starts the use case as the system (OQ-244). The job publishes the ingestion time of each topic as observability data, and it sends no report.

### BR-013: Scope of the Check

The check covers all messages that Pulsar IO replicates to Elasticsearch (OQ-238). The messages are:

- the events
- the event deliveries from the status topics
- the audit records of the event type changes
- the audit records of the subscription changes
- the copies of regulated events

The system asks the index of the topic. This is the event index, the event delivery index or one of the two audit indexes.
