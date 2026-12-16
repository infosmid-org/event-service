# Immutable event log on Apache Pulsar, with queries for late subscribers

This design note agrees with these documents:

- `docs/requirements.md`
- the use cases UC-001, UC-002, UC-004, UC-007 and UC-008
- `docs/entity_model.md`
- `docs/architecture/stack.md`

The target is Apache Pulsar 5.0 LTS, Elasticsearch 8 or later, Java 25 and Spring Boot 4.0. The note describes the MVP. §14 describes the functions that are deferred.

## 1. What the system is

| # | Statement |
|---|---|
| R1 | Apache Pulsar holds an immutable event log. The service creates the event identity of each event. |
| R2 | Pulsar IO sinks copy the events, the event deliveries and the subscription audit records into Elasticsearch (UC-007, UC-008). No query reads the index to determine the state of an event (C-018). |
| R3 | A Subscriber registers a listener with a query on one topic. The query can reach back by an age on the publish time. |
| R4 | The outcome of each delivery is a message on the status topic `<topic>:status`. A status topic keeps its messages for the retention of its topic (FR-113). |
| R5 | The event registry maps an event type to its topic and its limits. The system loads it from an application resource and keeps it in memory (UC-001). |
| R6 | A query has one topic. Event types are queried together only when they share a topic. |

### 1.1 Entries of the MVP

| Use case | Entry | Who |
|---|---|---|
| UC-001 Load Event Registry | Application start, and a REST request for the list of event types | Event Owner |
| UC-002 Publish Event | REST | Event Producer |
| UC-004 Establish Asynch Event Listener | Library in the service of the Subscriber | Subscriber |
| UC-007 Examine Events and Deliveries | Elasticsearch directly. The service has no entry | Auditor |
| UC-008 Maintain Event Index | REST request for the index status, and a periodic job | Platform Operator |

### 1.2 Components

| Module | Contents |
|---|---|
| `model` | The interfaces that the other modules share |
| `core` | The functions that the library and the service share, for example the load of the event registry |
| `client` | The library of the Subscriber. It runs the query (UC-004) |
| `service` | The Spring Boot application: registry, topic and index setup, publish, index status |

In the MVP, the library of the Subscriber is the query service. It applies the query and records the event deliveries. The service does not consume events for a Subscriber.

### 1.3 The hard constraint

Pulsar is a log. It gives access by position. It has no secondary index over message properties. A selection is therefore a scan of the messages from the position of the subscription.

The design accepts the scan. The subscription starts at the age of the first registration and keeps its position. Elasticsearch is not a way around the scan, because no query reads it (C-018).

## 2. Decision summary

| Concern | Decision |
|---|---|
| System of record | Pulsar topics. No event expires inside the retention of its topic (§6) |
| Retention | A global maximum, which an event type can equal or lower. Retention is never unlimited (FR-002, C-019) |
| Registry | The application resource `event-types.json`, read at start and kept in memory. A change needs a new release (§5) |
| Query | A durable subscription named from the subscriber name and a fingerprint of the query (§9) |
| Criteria | The subscription applies the age only. The library checks all other criteria on each message (FR-109) |
| Order | The order of the durable subscription, with no sort, no boundary and no watermark |
| Delivery status | DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED, UNKNOWN on `<topic>:status` (§11) |
| Index | Three indexes: events, event deliveries and subscription changes. Pulsar IO sinks write them (§7) |
| Observability | Micrometer with OpenTelemetry (C-020, ADR-001) |
| Guarantees | At-least-once. A Subscriber drops a repeat by the event identity (C-009) |

The log is the truth. The index is a copy for audit. The query is a subscription that outlives a listener.

## 3. Cost of a scan

```
work ≈ window_seconds × msgs_per_second × decode_cost
```

A subscription pays this cost one time for the window. After that it reads only new messages. A listener that registers again continues at the position of the subscription (FR-112). A changed query gives a new subscription and a new scan of the age.

The maximum age limits the cost. The library rejects an age that is longer than the permitted age (FR-055, FR-064). A query reads no event that is older than its age window (NFR-005).

The broker sends each message of the window to the library, also a message that the criteria exclude. Each excluded message also costs one event delivery with the status IGNORED.

## 4. Data model

### 4.1 Identities

| Field | Purpose | Set by |
|---|---|---|
| `event_id` | Unique, permanent, sortable by time (UUIDv7). The document identity in the index | The service, returned to the producer |
| `correlation_id` | Joins related events. It is the message key | Producer, or the event identity |
| `occurred_at` | When the event happened | Producer, or the time of receipt |
| `published_at` | When the service sent the event | The service |
| `producer` | Name of the event producer. Required | Producer |
| `properties` | Names and string values, also set as Pulsar message properties | Producer |

The Pulsar `MessageId` is a log position and not an identity. It is not stable after an operator makes a topic again (C-007). No durable record uses it.

### 4.2 The event

The event carries no topic, because the event type gives it (FR-018). The fields are:

- `event_id`
- `event_type`
- `event_version`, which is always 1 in the MVP
- `producer`
- `correlation_id`
- `occurred_at`
- `published_at`
- `properties`
- `payload`

The metadata is in the value of the message, because the sink builds documents from the value.

A property must not have the name of an event field, also not in camel case (UC-002 BR-009). A payload is optional, and it is JSON.

### 4.3 Message key and order

The message key is the correlation identity, or the event identity when the producer gives none. Events with one correlation identity stay in order in one partition.

### 4.4 Size

Pulsar limits one message to 5 MB by default (C-008). The properties count toward the size. The system has no path for a large payload and no object storage (FR-010 and FR-021 are rejected).

### 4.5 Publish

The service checks a request in this order (UC-002 BR-016):

1. a missing field
2. the form of a field
3. equal producer names in the request parameter and in the event
4. a known event type
5. a producer that is the owner of the event type

The service then checks the properties and the payload. When the event type has a JSON Schema, the payload must match it (FR-134).

The publish is synchronous. `spring.pulsar.producer.send-timeout` gives the longest wait, also while the log is full (FR-006). After the acknowledgement, the service adds the event to the map of the last events (§12.1). The service does not remove duplicate events. An event that a producer sends again is a new event with a new identity (UC-002 BR-010).

## 5. The event registry

### 5.1 The application resource

The resource is a JSON array with one entry for each event type (UC-001 BR-019):

| Property | Meaning |
|---|---|
| `name`, `owner` | Required |
| `topic` | Optional short name. The default is the event type name (FR-026) |
| `schema` | Optional complete JSON Schema of the payload |
| `retention`, `max_age` | Optional. Not larger than the global maximum |
| `max_retry` | Optional retry limit of the registered function |
| `ack_timeout` | Optional acknowledgement timeout of a listener |

An unknown property makes an entry not valid.

The service and the library each load their own copy of the resource from the same release. The library does not read the registry from the service. The API lists the event types and does not change them (FR-119).

### 5.2 Names

An event type name is a series of words that dots separate. A word has letters, digits, `_` and `-`. A topic name has the same form. An owner, a producer and a subscriber name contain no `:`, no `/` and no whitespace.

So no entry can take the name of a status topic, a dead-letter topic or the audit topic, because these names contain `:`.

Event types whose prefixes overlap must have one owner (FR-122).

### 5.3 Checks at start

The service checks all entries before it creates anything. It does not start in these cases:

- it cannot read the resource
- an entry is not valid
- a `schema` is not a valid JSON Schema, or it refers to a document outside itself (FR-133)
- a retention or a maximum age is larger than the global maximum (FR-031)
- two owners have prefixes that overlap

The library applies the same checks.

### 5.4 Global values

| Value | Default |
|---|---|
| Event log namespace | `public/default` |
| Maximum retention | 30 days |
| Maximum age of a query | 30 days |
| Retry limit | 3 |
| Acknowledgement timeout | 30 s |
| Partitions of a topic | none |

The operator gives the library and the service the same values (UC-004 BR-025).

### 5.5 Topics, sinks and indexes are created at start

When all entries are valid, the service creates what is missing (UC-001 BR-007, BR-020 and BR-022):

1. the ingest pipeline and the three indexes
2. each topic, its status topic `<topic>:status` and its dead-letter topic `<topic>:dlq`
3. a sink for each topic and each status topic
4. the audit topic `subscription:audit` and its sink

A dead-letter topic has no sink. The service never deletes or compacts a topic. It never deletes or changes an existing index. When a setup step fails, the service does not start.

### 5.6 Retention and shared topics

In Pulsar, retention is a property of a topic and not of an event type (C-005).

| Topic | Retention |
|---|---|
| Topic of one event type | The retention of the event type, or the global maximum |
| Shared topic | The largest retention of its event types |
| Status topic and dead-letter topic | The retention of their topic |
| Audit topic | The global maximum |

At each start, the service raises a retention that is too short. It never shortens a retention.

A new release can change the topic of an event type. The system does not detect this change. The old topic keeps its events (UC-001 BR-021).

## 6. Making the log immutable

Pulsar has no update operation and no delete operation for one message. The deployment must control the operations that remove data in bulk.

| Operation | Effect | Control |
|---|---|---|
| Retention expiry | Deletes acknowledged messages past the policy | The service sets the time of §5.6 with no size limit — [retention cookbook](https://pulsar.apache.org/docs/5.0.x/cookbooks-retention-expiry/) |
| Message TTL | Acknowledges old messages automatically | Keep TTL at `0` (FR-005) |
| Backlog quota with `consumer_backlog_eviction` | Drops the oldest backlog | The operator uses `producer_request_hold` |
| Inactive topic deletion | Deletes a quiet topic | Set `brokerDeleteInactiveTopicsEnabled=false` in `broker.conf` before the topics exist (FR-007, [Manage topics](https://pulsar.apache.org/docs/5.0.x/admin-api-topics/)) |
| `topics truncate`, `topics delete` | Removes data | Operators only. Never in the credentials of an application |
| Compaction | Keeps the newest message of each key | Do not compact an event topic (FR-009) |

The service creates topics and sets retention. It does not set a TTL, a backlog quota or a broker setting.

### 6.1 Permissions and names

Pulsar and Elasticsearch keep their own logins and permissions. Give each application the smallest permission:

- the service: create topics and sinks in its namespace, produce events and read the last messages
- the library of a Subscriber: consume through its own durable subscription (FR-093)
- the library of a Subscriber: produce to the status topics, the dead-letter topics and the audit topic
- each sink: an index user that can write to the three indexes only (NFR-016)
- namespace policy: operators only (FR-095)

The MVP does not verify producer or subscriber names (FR-096 is deferred). The owner check of UC-002 trusts the name of the request. The service returns the status code 403 for a producer that is not the owner.

The operator configures TLS 1.2 or later at deployment (NFR-014). The service does not check it (OQ-329).

## 7. The Elasticsearch copy

The index is a copy for examination and audit. It can be late, and a query does not change because of it. The system does not rebuild an index from the log (FR-041 and NFR-023 are rejected). A backup of Elasticsearch is outside the system.

| Index | Source | Document identity |
|---|---|---|
| events | each topic of an event type | `event_id` |
| event deliveries | each status topic | `id` |
| subscription changes | `subscription:audit` | `id` |

The events, the event deliveries and the audit records use snake_case field names, in the topics and in the indexes (UC-002 BR-018, UC-004 BR-023). An ingest pipeline adds the field `ingested_at` to each document (FR-127). It is the default pipeline of each index.

### 7.1 Mapping rules

The files in `service/src/main/resources/elasticsearch/` give the mappings.

1. **`dynamic: strict`.** An unknown field fails at index time, and the mapping does not grow (FR-039).
2. **`properties` of an event as `flattened`.** Each property stays searchable by exact match (FR-037).
3. **`payload` as `object` with `enabled: false`.** The index stores the payload and does not index it (FR-038).
4. **Typed metadata.** Identities and names are `keyword`, and times are `date` (FR-036).
5. **`event_subscription` as `object` with typed fields.** A property criterion is a `name`, an `operator` and a `value`, so a new property name needs no new mapping.

The event document has no topic field (OQ-085).

### 7.2 Sink configuration

The class `TopicSetup` of the service creates each sink with these settings:

- `schemaEnable: true`: the sink builds the document from the schema of the message
- `keyIgnore: true` and `primaryFields`: a message that the sink reads again overwrites its own document (FR-015)
- `createIndexIfNeeded: false`: only the service creates an index
- `malformedDocAction: FAIL`: a document that does not fit the mapping stops the sink (FR-040)
- `processingGuarantees: ATLEAST_ONCE` and a parallelism of 1
- the user name and the password as sink secrets, not as literal values in the repository (NFR-015)

**Install the connector NAR** in the connectors directory of each worker (C-004). The Pulsar 5.0 images and releases have no connector archives. The 4.2.5 NAR of the Elasticsearch connector works on Pulsar 5.0.1. The built-in name is `elastic_search`.

The service creates the sinks at start, so Pulsar needs a functions worker.

Bulk writes are not configured. Measure the sink rate against NFR-003 and NFR-004, and then decide.

### 7.3 Payload in the index

The index keeps the payload, so an Auditor can read an event without a call to the log. An event must hold no personal data (C-016).

## 8. Operations of the Subscriber (UC-004)

The Subscriber registers a listener in its own service. The registration has these parts:

| Part | Rule |
|---|---|
| Subscriber name and function | Required |
| Topic, event types, or both | At least one |
| Age | Optional. The default is zero: only the events that follow |
| Correlation identity | Optional |
| Property criteria | Optional. Operators `==`, `!=`, `<`, `<=`, `>`, `>=`, `matches`. The default is `==` (FR-049) |
| Expressions | Optional SpEL expressions of at most 1,024 characters (FR-132) |

The Pulsar client pushes the messages to the library (FR-084). The library passes each event that matches to the function, one event at a time. It takes the next message only after the function gives the result of the earlier event (FR-078). The function confirms, discards or fails each event. The Subscriber can unregister the listener, and the subscription stays.

An error never looks like an empty result. The library rejects these registrations and names the fault:

- an unknown event type
- event types on more than one topic, or not on the named topic
- an age that is longer than the permitted age
- a criterion or expression that is not valid

### 8.1 Resolution of a query

| Query has | Resolution |
|---|---|
| topic only | all event types of that topic |
| event types only | their topic, which must be one topic |
| both | each type must be on the topic |
| neither | rejected |

The permitted age is the largest permitted age of the event types of the query (UC-004 BR-021).

## 9. The query as a durable subscription

One query is one durable subscription on one topic. The subscription keeps the progress. The design has no history phase, no live phase, no boundary and no watermark.

### 9.1 How a listener runs

```
register(subscriberName, query, function):
    topic = resolve(query)                        # one topic, §8.1
    check(query.age <= permittedAge)
    name = subscriberName + fingerprint(query)    # the age is not a part
    if subscription does not exist:
        create(topic, name, startAt = now - age on publish time)
        audit(CREATE)
    else:
        audit(RE-ESTABLISH)

    while registered:
        message = next()
        if event type is not in the registry:  status(UNKNOWN); ack; continue
        if not passes(message, criteria):      status(IGNORED); ack; continue
        result = function(event)                  # one event, wait for the result
        # confirm: ack, DELIVERED
        # discard: ack, DISCARDED
        # fail or timeout: FAILED, try again up to the retry limit
```

The fingerprint includes the topic, the event types, the correlation identity, the property criteria and the expressions. Their order does not change it. Listeners with one subscriber name and one fingerprint share the subscription. The shared subscription splits the events between them, and each event goes to one listener. One listener alone gets the events in the order of the subscription. Listeners that share it have no order between their events (UC-004 BR-003, BR-005).

When the library cannot send the audit record, it removes the subscription that it created (UC-004 A2).

### 9.2 Where the criteria run

| Criterion | Applied | Status of a message that fails |
|---|---|---|
| Age | By the position of the subscription, when it is created | Never received |
| Event type, correlation identity, properties, expressions | By the library on each message | IGNORED, and acknowledged |
| Refusal by the function | By the Subscriber | DISCARDED, and acknowledged |

An OR condition joins the event types, and the `==` criteria of one property name. An AND condition joins all other criteria and all expressions. A message without the property does not meet the criterion. An ordering operator compares text.

The MVP has no broker entry filter and no criterion on the occurred time. An expression can read the occurred time, but it does not move the start of the window.

An expression comes from the code of the Subscriber and runs in its service. Do not build an expression from input that you do not trust.

### 9.3 Why this has no gap

- **Subscription first.** The library creates the subscription before it receives a message (FR-061).
- **Acknowledge after the outcome.** The library acknowledges a message after a confirmation, a discard, an ignore or a move to the dead-letter topic. A crash gives a duplicate and never a gap (FR-069).
- **Resume.** The library never moves an existing subscription to the newest position (FR-072).

### 9.4 Retry, dead letter and failures

- The event type of each event gives its retry limit and its acknowledgement timeout.
- At the retry limit, the message goes to `<topic>:dlq` with the status DEAD_LETTERED. One message does not block the listener.
- An expression that gives an error is a failed delivery (UC-004 A10).
- A slow function stops the retrieval until it gives the result of the earlier event. A slow reader does not change the log.
- When Pulsar does not answer, the library tries again with a delay of 5 s to 60 s. It reports the problem after 5 retries and continues to try. The count of failed retries resets when a message arrives, when the connection comes back, or after the report (UC-004 BR-016).

### 9.5 The clock assumption

The age starts at `now − age` on the publish time. The clocks must agree within a known small difference (C-012).

### 9.6 Subscriptions that stay

The MVP does not remove a stale subscription. A subscription with no listener stays until an operator removes it.

Pulsar retention applies to acknowledged messages only. A subscription with no listener therefore keeps its unacknowledged messages, also past the retention of the topic. The operator must watch the backlog of each subscription and the disk use. A backlog quota with `producer_request_hold` can then hold the producers of the topic.

## 10. Where delivery data lives

The design has no delivery topics and no delivery records for each Subscriber. The function receives the events. The durable subscription holds the position. The status topic holds the event deliveries. All listeners of a topic share its status topic.

## 11. Delivery status

The library writes one message on `<topic>:status` for each event that it handles and for each attempt. A status is a new message and never a change (entity `EVENT_DELIVERY`):

| Field | Meaning |
|---|---|
| `id` | Unique, UUIDv7 |
| `event_id`, `status_topic` | The event and the status topic |
| `subscriber_id`, `subscription` | The Subscriber and the subscription name |
| `status` | DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED, UNKNOWN |
| `acknowledged`, `attempt` | The state of the message and the number of the attempt |
| `reason`, `status_at` | The reason and the time of the status |

The system deletes no status message itself. After the retention of the status topic, the index is the only record of an event delivery (FR-113).

The audit record of a subscription has an `id`, a `timestamp`, a `change_type` (CREATE, RE-ESTABLISH or DELETE) and the `event_subscription` as JSON (FR-125). All field names of the record are in snake_case.

## 12. Operation

### 12.1 Index status and capacity (UC-008)

The service keeps in memory the last 2 messages of each topic. A request or the periodic job reads them and asks the index for each one (FR-126). A message that is not in the index is pending for 5 seconds, and then a problem.

The check gives the ingestion time of each topic: the time from the publish time to `ingested_at` (FR-129). It also estimates when the index data exceeds the configured amount (NFR-008). The check changes no sink, topic or index.

| Value | Default |
|---|---|
| Period of the job | 1 hour |
| Amount of index data | 100 GB |
| Alarm period of the capacity | 30 days |

### 12.2 Observability

The service and the library use Micrometer with OpenTelemetry (C-020, ADR-001). Each operation of a use case publishes a record with a timestamp, a duration and an outcome (FR-128). The outcome is SUCCESS, FAILED or INVALID_INPUT.

### 12.3 What to alert on

| Signal | Source | Requirement |
|---|---|---|
| A sink stops, or its subscription does not move, for 2 minutes | External monitoring | NFR-020 |
| The index delay of a topic grows | Metric at each run of the job, not each minute | NFR-019 |
| The index capacity is below the alarm period | ALERT observation of UC-008 | NFR-008 |
| The delivery failure rate of one Subscriber is above 1% over 5 minutes | Observability records of the library | NFR-021 |
| A query that must match reports no match for 10 minutes | Monitoring | NFR-022 |
| The backlog of a subscription grows and it has no listener | External monitoring | §9.6 |

### 12.4 Failure modes

| Scenario | Behaviour |
|---|---|
| Service of the Subscriber restarts | The listener registers again and continues within 60 seconds (NFR-012) |
| Function does not confirm | FAILED, then a retry, then the dead-letter topic |
| Elasticsearch is down | The log accepts events during an outage of 1 hour (NFR-009). The sinks continue later |
| Elasticsearch is down at the start of the service | The service does not start (UC-001 A5) |
| Index lost | The system does not rebuild it |
| Log full | The producer waits up to the send timeout and then gets an error |
| Registry is not valid | The service does not start |

### 12.5 Targets and scale

| Target | Value | Requirement |
|---|---|---|
| Time from a matching event to the function | 2 s at the 95th percentile | NFR-002 |
| Time from an event to the index | 5 s at the 95th percentile | NFR-003 |
| Ingest rate of one topic | 5,000 events per second for 1 hour | NFR-004 |
| Live queries of one instance | 1,000 | NFR-006 |
| Topics of one namespace | 5,000 topics and 5,000 status topics | NFR-007 |
| Query availability | 99.9% of each month | NFR-010 |

Each topic of an event type also has a status topic, a dead-letter topic and two sinks. Measure the cost of the sinks before the number of topics grows.

## 13. Alternatives considered

| Alternative | Why not |
|---|---|
| Read the history from Elasticsearch and hand over to a live subscription | It needs a boundary and a watermark, and it has two sources for one answer (C-018) |
| A delivery topic for each Subscriber | It makes a second copy of each event, with its own retention and permissions |
| A broker entry filter | An operator must install an archive and restart the broker. The library checks the criteria (FR-109) |
| The service sorts the window | It needs a buffer with no limit |
| A gateway for push | The Pulsar client pushes to the library (FR-084) |
| Object storage and offload | The system does not need them (FR-010) |
| Pulsar SQL or Trino over BookKeeper | It scans all data, needs a separate deployment and has high latency |
| Kafka | It has no built-in property map and no Elasticsearch sink of the same kind |

## 14. Deferred after the MVP

A design rule or a use case rule for a deferred function does not apply to the MVP.

| Function | Requirements | What the MVP does instead | Design direction |
|---|---|---|---|
| Synchronous subscriber (UC-003) | FR-053, NFR-001 | The library of UC-004 is the only way to receive events | REST operations to subscribe and receive, acknowledge, discard and fail, on the same durable subscription |
| Topic migration (UC-005) | FR-105 | A new release names the new topic (§5.6) | A new registry version moves the type. The events stay on the old topic |
| Stale subscriptions (UC-006) | FR-114, FR-115, FR-117; change types TIMEOUT and DELETE of FR-125 | The operator removes a subscription (§9.6) | A global stale period that an event type can override. The removal deletes the unacknowledged position, not the events |
| Run-time changes of event types | FR-024, FR-025, FR-030, FR-032, FR-034, FR-120, FR-124 | One entry with the version 1. A change needs a new release | Versions with valid periods, retirement, a status event and an audit index for each change |
| Database registry and event type log | FR-118, FR-130 | The application resource | A database of the active profile. A file is applied one time, by its fingerprint |
| Name verification | FR-096 | The system accepts the names as given | Verify the name of each producer and Subscriber against its login |
| Regulated event types | FR-106, FR-107, FR-116 | The indicator `regulated-payload` makes an entry not valid | A `regulated` namespace. A listener removes the payload before the copy to the index |

## 15. Open points

`docs/open_questions.md` holds the questions of the specification. The design also needs answers to these points:

1. **REST contract.** The base path and the error format are not fixed (`docs/architecture/stack.md`).
2. **Subscription cost.** Measure 1,000 subscriptions on one topic: broker memory, cursor persistence and `topics stats` latency.
3. **IGNORED volume.** Measure the number of IGNORED statuses for a selective query. Each one is a message and an index document.
4. **Stale subscriptions.** Decide how the operator finds and removes them until UC-006 exists.
5. **Shared topics.** Find how often event types with different retention share a topic.
6. **Sink count.** Measure the memory of the functions worker for two sinks for each topic.

## Implementing EventListener

This section describes the design of the library of the Subscriber (UC-004).

```plantuml
@startuml
interface EventListener {
    String subscriber()
    Duration age()
    boolean replaySubscription()
    Optional<String> topic()
    Set<String> eventTypes()
    Optional<String> correlationId()
    List<PropertyCriterion> properties()
    List<String> expressions()
    EventResult processEvent(Event event)
}

class EventListenerService {
    configure()
    addListener(EventListener listener)
    stopListener(EventListener listener)
}

enum EventResult {
    CONFIRM
    DISCARD
    FAIL
}

@enduml
```

Each method of `EventListener` except `subscriber()` and `processEvent(Event)` has a default. A function with the `@Listener` marker gives the same values (UC-004 BR-027).

### Topic of the listener

1. The `EventListenerService` uses the event registry to find the topic when the listener gives event types only.
2. All event types of the listener must have the same topic. If they do not, the registration is not valid (UC-004 A1).
3. When the set of event types is empty, the listener must give a topic. The query then uses all event types of that topic.

### Start and stop

1. At start, the service registers each bean that is an `EventListener` and each function with the marker (UC-004 BR-028).
2. The name of the subscription is the subscriber name and a fingerprint of the query (§9.1).
3. The flag `replaySubscription` selects the start of the subscription:
    - When the subscription exists and the flag is false, the reads continue from the last position. The audit record is RE-ESTABLISH.
    - When the flag is true, the service deletes the subscription and creates it again. The new start is the current time minus the age. The audit records are DELETE, then CREATE.
4. For each listener, the service starts one virtual thread with one shared consumer.
5. `stopListener` stops the thread. The subscription and its position stay.

### Loop of the thread

The thread repeats these steps while the listener is registered:

1. The thread receives one message from the subscription.
2. When the message is not an event, the thread moves it to the dead-letter topic.
3. When the event type is unknown or the event does not pass the query, the thread creates the event delivery UNKNOWN or IGNORED, and acknowledges the message.
4. The thread calls `processEvent` with the one event, and waits for the result or the acknowledgement timeout of the event type.
5. The result gives the next step:
    - `CONFIRM`: the event delivery DELIVERED, then the acknowledgement.
    - `DISCARD`: the event delivery DISCARDED, then the acknowledgement.
    - `FAIL`, an exception or a timeout: the event delivery FAILED, then a new call up to the retry limit. At the limit, the message goes to the dead-letter topic with the event delivery DEAD_LETTERED.
6. Only then does the thread receive the next message (UC-004 BR-007).

The thread publishes the event delivery before it acknowledges the message. So a crash gives a repeat and never a gap (UC-004 BR-010).


## Sources

- [Apache Pulsar: Message retention and expiry](https://pulsar.apache.org/docs/5.0.x/cookbooks-retention-expiry/)
- [Apache Pulsar: Messaging concepts](https://pulsar.apache.org/docs/5.0.x/concepts-messaging/)
- [Apache Pulsar: Elasticsearch sink connector](https://pulsar.apache.org/docs/5.0.x/io-elasticsearch-sink/)
- [Apache Pulsar: Built-in connectors](https://pulsar.apache.org/docs/5.0.x/io-connectors/)
- [Apache Pulsar: Manage topics](https://pulsar.apache.org/docs/5.0.x/admin-api-topics/)
- [Apache Pulsar: Managing permissions](https://pulsar.apache.org/docs/next/admin-api-permissions/)
- [Apache Pulsar: MessageId API](https://pulsar.apache.org/api/client/5.0.x/org/apache/pulsar/client/api/MessageId.html)
