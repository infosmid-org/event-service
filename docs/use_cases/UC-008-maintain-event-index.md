# Use Case: Maintain Event Index

## Overview

**Use Case ID:** UC-008  
**Use Case Name:** Maintain Event Index  
**Primary Actor:** Platform Operator  
**Goal:** Know if the messages of each topic reached the index and how long the index can still hold new data  
**Trigger:** Platform Operator asks for the index status, or the period of the asynchronous job of the system ends (A5)  
**Status:** Approved  

**Requirements:** [FR-015, FR-035, FR-039, FR-040, FR-094, FR-113, FR-123, FR-125, FR-126, FR-127, FR-128, FR-129, NFR-003, NFR-008, NFR-009, NFR-016, NFR-019, NFR-020, C-002, C-003, C-017, C-018, C-020](../requirements.md)  
**Layers:** API

The replication to the index needs no maintenance. The system configures it at each start (UC-001 BR-007, UC-001 BR-020). This use case checks the result. BR-001, BR-002, BR-005 and BR-007 give background, and no step checks them. External monitoring watches the backlog of the sinks (BR-016). The API gives the index status, and the service layer below it also runs the periodic job (BR-012).

## Preconditions

- Each topic of an event type and each status topic has a sink (UC-001 BR-007)
- The subscription audit topic has a sink (UC-001 BR-020)
- Elasticsearch holds the event index, the event delivery index and the subscription change index, each with a strict mapping (UC-001 BR-022)
- The system keeps the map of last N events in memory (BR-008)
- The ingest pipeline of Elasticsearch adds the field `ingested_at` to each document (FR-127)
- Global configuration properties give the period of the job, the amount of index data and the alarm period

## Main Success Scenario

1. Platform Operator asks for the index status.
2. System collects the last N messages of each topic from the map and from the topic (BR-008, BR-013).
3. System asks the index for each of these messages, by its identity.
4. System marks each message that the index holds as synchronized, and calculates its ingestion time (BR-009).
5. System measures the index data and estimates the duration until it exceeds the configured amount (BR-014).
6. System publishes this estimate as an INFO observation (BR-014).
7. System reports the status of the messages, the ingestion times, the problems and the estimate (BR-015).
8. System publishes the observability record of the execution (BR-011).

## Alternative Flows

### A1: Index Capacity Is Near the Limit

**Trigger:** The estimated duration is shorter than the configured alarm period (step 6)  
**Flow:**

1. System publishes the estimate as an ALERT observation instead of an INFO observation.
2. Use case continues at step 7, or at A5 step 3 in a periodic run.

### A2: Topics Hold No Message

**Trigger:** No topic and no entry of the map gives a message (step 2)  
**Flow:**

1. System records that no message exists on any topic yet.
2. Use case continues at step 5.

### A3: Index Is Not Available

**Trigger:** The index does not answer (step 3 or step 5)  
**Flow:**

1. For a request, the system reports that it cannot reach the index and gives no status of the messages.
2. In a periodic run, the system logs the problem and sends no report.
3. System publishes the observability record with the outcome FAILED (BR-011).
4. Use case ends.

### A4: Message Is Not in the Index

**Trigger:** The index does not hold a collected message (step 4)  
**Flow:**

1. System marks the message as pending when its age is within the freshness limit (BR-004).
2. System marks the message as a problem when it is older than the freshness limit.
3. System records the topic, the identity and the age of each problem.
4. Use case continues at step 5.

### A5: Period of the Job Ends

**Trigger:** The period of the asynchronous job ends (step 1)  
**Flow:**

1. System starts the check without an actor (BR-012).
2. System does steps 2 to 6.
3. System publishes the latest ingestion time of each topic and each problem as observability data.
4. Use case continues at step 8.

## Postconditions

### Success Postconditions

- For a request, Platform Operator holds the status of each collected message: synchronized, pending or a problem
- For a request, Platform Operator holds the ingestion times of each topic and the estimate of the index capacity
- For a periodic run, the system has published the ingestion times and the problems as observability data
- The system has published the capacity estimate as an INFO or an ALERT observation
- The system has published an observability record with the outcome SUCCESS
- The index, the topics and the sinks are not changed

### Failure Postconditions

- The system changes no index, no topic and no sink
- The system never reports a message as synchronized when the index does not hold it
- The event log is not changed
- The system has published an observability record with the outcome FAILED

## Business Rules

### BR-001: Strict Mapping

The index refuses a document with an unknown field. A refusal stops the sink, so that the sink drops no event in silence (FR-039, FR-040). The sink backlog then increases (BR-016).

### BR-002: Log Not Stopped

A stopped sink or listener does not stop the event log. The event log accepts and keeps events during an outage of the index of up to 1 hour (NFR-009).

### BR-003: Components of the Copy

The system configures the copy to Elasticsearch at each start (UC-001 BR-007, UC-001 BR-020):

- Pulsar IO copies each topic of an event type to the event index.
- Pulsar IO copies each status topic to the event delivery index.
- Pulsar IO copies the subscription audit topic to the subscription change index.

An operator does no maintenance.

### BR-004: Freshness

A sink places an event in the index within 5 seconds at the 95th percentile (NFR-003). The freshness limit of this use case is 5 seconds. The system applies it to a message that the index does not hold, at each run. It does not mark a slow ingestion time as a problem (OQ-237). The system gives the index delay of each topic as a metric (NFR-019).

### BR-005: Status Topic Cleanup

A status topic keeps its messages for the retention of its topic (FR-113, UC-001 BR-010). The system deletes no message itself.

### BR-006: Index Is Not Read for Event State

The query service does not read the index to determine the state of an event (C-018). This use case checks that the copy of a message exists, and measures the size of the index data. It does not use the result for a query.

### BR-007: No Rebuild of an Index

The system never rebuilds an index from the log. The backup of the data in Elasticsearch is outside the system. After the retention of a status topic, the index is the only record of an event delivery.

### BR-008: Map of Last Messages

The system keeps in memory a map of topics. For each topic, the map holds the identity and the publish-time of at most the last N events. The map gives the events for the calculation of the Ingestion Time (BR-009). The value of N is 2 by default. A global configuration property can set another value of N, which is 1 or more.

UC-002 adds an event to the map after the event log acknowledges it (UC-002 BR-013). In the MVP, UC-001 publishes no message and adds nothing to the map. A Subscriber can publish events with the library, and the service does not see these events. So each run reads the last N messages of each topic, with the same N as the map. It compares these messages with the map, and adds the newer messages to the map. It then asks the index for the messages of the map.

### BR-009: Ingestion Time

The Ingestion Time of a message is the time from its publish-time to the value of `ingested_at` of its index document. The system logs each Ingestion Time that it calculates. It keeps a running minimum, maximum and average of each topic in memory. The latest Ingestion Time of a topic is that of its newest synchronized message. Each message counts one time in the minimum, maximum and average of its topic. For an event delivery and an audit record, the publish time is the time at which the event log received the message.

### BR-010: Index Status Changes No Component

The check does not repair, restart or change a sink, a listener, a topic or an index. It changes only the map and the running values of the Ingestion Time in memory.

### BR-011: Observability

Each execution of this use case publishes an observability record with the timestamp, the duration and the outcome. A request of the Platform Operator and a periodic run each have their own record. The outcome is SUCCESS when the execution ends normally. It is FAILED when a method catches an exception. A run that cannot read the event log ends with the outcome FAILED and reports no status. A request has no input, so the outcome INVALID_INPUT does not occur. The system publishes the record with Micrometer as spans and metrics (FR-128, C-020).

### BR-012: Periodic Run

An asynchronous job of the system runs the check at a period (FR-129). A global configuration property gives the period, with a default of 1 hour. The job has no actor and sends no report.

### BR-013: Scope of the Check

The check covers all messages that Pulsar IO copies to Elasticsearch:

- the events
- the event deliveries of the status topics
- the audit records of the subscription changes

### BR-014: Index Capacity

The system holds a globally configured amount of index data (NFR-008). The default amount is 100 GB. A global configuration property gives the alarm period, with a default of 30 days. Each run measures the size of the three indexes together. It also measures the size of the records of the last 24 hours, by `ingested_at`. The system estimates the duration until the data exceeds the configured amount. It shows the duration as a number in the unit of its largest magnitude. When the data already exceeds the amount, the duration is zero. When the data does not grow, the estimate has no end and the observation is INFO.

### BR-015: Content of the Report

The report gives the URL of Elasticsearch and the list of topics. For each topic, it gives the status of each collected message. It gives the latest, minimum, maximum and average Ingestion Time. It gives each problem and the estimate of the index capacity.

### BR-016: Sink Backlog

External monitoring reports each increase of the backlog of a sink. It raises an alert within 2 minutes when a sink stops or its subscription does not move (NFR-020). The system raises no alert of its own for the backlog.
