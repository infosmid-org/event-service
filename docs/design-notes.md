# Immutable event log on Apache Pulsar, with a query service for subscribers

This design note agrees with `docs/requirements.md`, the use cases UC-001 to UC-008 and `docs/entity_model.md`. The target is Apache Pulsar 5.0 LTS, Elasticsearch 8.x, Java 25 and Spring Boot.

## 1. What the system is

| # | Requirement |
|---|---|
| R1 | Apache Pulsar holds an immutable event log. An event has an event identity that the service creates. It also has an event type, a producer, a correlation identity, an occurred time, a publish time, properties and a payload. |
| R2 | The events and the event deliveries are copied into Elasticsearch for audit and examination (UC-007, UC-008). The index is never read to determine the state of an event (C-018). |
| R3 | A Subscriber asks for the events of one topic that match criteria and an age. The age applies to the publish time, when the subscription is created. |
| R4 | The outcome of each delivery is a message on the status topic `<topic>-status`. The system deletes the messages of a status topic after the copy to Elasticsearch is confirmed (FR-113). |
| R5 | The event registry maps an event type to its topic, retention, batching and limits. It lives in the database of the active Spring profile, or in a read-only JSON file. The system keeps it in memory (UC-001). |
| R6 | A query is scoped to one topic. Event types are queried together only when they share a topic. |

The service has three entries:

| Use case | Entry | Who |
|---|---|---|
| UC-002 Publish Event | REST | Event Producer |
| UC-003 Subscribe and Fetch Events | REST: subscribe and receive, acknowledge, discard, fail | Subscriber, synchronous |
| UC-004 Establish Asynch Event Listener | library in the service of the Subscriber, with the Pulsar client | Subscriber, asynchronous |

### The hard constraint

Pulsar is a log. It gives access by position. It has no secondary index over message properties. A selection is therefore a scan of the messages from the position of the subscription.

The design accepts the scan. The subscription starts at the age of the first request and keeps its position. Each message is read once for each query. A broker entry filter removes what it can on the broker. Elasticsearch is not a way around the scan, because the query service does not read it (C-018).

## 2. Decision summary

| Concern | Decision |
|---|---|
| System of record | Pulsar topics, no expiry of an event inside the retention period, every destructive operation denied to applications (§6) |
| Retention | A global period and a global maximum, which an event type can lower. The regulated namespace has its own global values, and event types override them as well (FR-114 to FR-117) |
| Registry | A database of the active profile, or a read-only JSON file. The system keeps it in memory. Each change is a new version. The event type log records the files that populate it (§5) |
| Query | A durable subscription named from the subscriber name and a fingerprint of the criteria (§9) |
| Criteria | The broker entry filter applies what it can. The service applies the rest on retrieval and marks each message that fails as IGNORED |
| Order | Whatever the durable subscription gives, with no sorting, no boundary and no watermark |
| Delivery status | DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED on `<topic>-status` (§11) |
| Index | An event index and an event delivery index in Elasticsearch. A Pulsar IO sink copies each topic and each status topic. A regulated topic listener removes the payload of the regulated namespace and writes the regulated replication topic, which a sink copies (§7) |
| Guarantees | At-least-once. A subscriber drops a repeat by the event identity (C-009) |

The log is the truth. The index is a copy for audit. The query is a subscription that outlives a single request.

## 3. Cost of a scan

```
work ≈ window_seconds × msgs_per_second × decode_cost
```

A subscription pays this cost once for the window. After that it reads only new messages. A request with the same criteria continues at the next message that the system did not deliver (FR-112). Changed criteria give a new subscription and a new scan of the age. The registry limits the age. The system rejects an age that is longer than the permitted age (FR-031, FR-064).

## 4. Data model

### 4.1 Identities

| Field | Purpose | Set by |
|---|---|---|
| `event_id` | The event identity: unique, permanent, sortable by time (UUIDv7). The document identity in the index | The service, returned to the producer |
| `correlation_id` | Joins related events. It is the message key. The event identity when the producer gives none | Producer, or the service |
| `occurred_at` | When the event happened. The service gives it when the producer gives none | Producer, or the service |
| `published_at` | When the service sent the event | The service |
| `producer` | Name of the event producer. Required | Producer |
| `properties` | Key and value pairs, mirrored into Pulsar message properties | Producer |

The Pulsar `MessageId` is a log position and not an identity. It is not stable after an operator makes a topic again (C-007). No durable record uses it.

### 4.2 The event

The event carries no topic, because the event type gives it (FR-018). The event type and the producer are required. A property name must not be the name of an event field (UC-002 BR-009). The index document uses the names of the entity model:

- `event_id`
- `event_type`
- `event_version`
- `producer`
- `correlation_id`
- `occurred_at`
- `published_at`
- `properties`
- `payload`

The metadata is in the payload of the message and in the Pulsar properties. The Elasticsearch sink builds documents from the record value, so the value must hold the metadata. The broker uses the properties for filtering.

### 4.3 Message key

The message key is the correlation identity, or the event identity when there is no correlation identity. Events with one correlation identity stay in order in one partition.

### 4.4 Size

Pulsar limits the size of an event (5 MB by default). The properties and the payload together must not exceed this limit. The system has no large-payload path and no object storage. The service rejects an event that is too large (UC-002 A5).

## 5. The event registry

### 5.1 Holding the registry

The registry is one entry for each version of an event type (entity `EVENT_TYPE`):

| Field | Why the query plane needs it |
|---|---|
| `name`, `version`, `valid_from`, `valid_to` | Each change is a new version. Valid periods do not overlap. A retired event type has an end of its valid period |
| `topic` | The topic of the events. The reverse index is the types of a topic |
| `retention`, `max_age` | An override that lowers the global maximum. Never higher (FR-031) |
| `max_retry`, `max_response_size`, `stale_period` | An override of the global value |
| `delivery_batching`, `max_batch_size` | `NONE` or `UP_TO` |
| `schema_name`, `schema_version`, `owner` | Description of the payload and its owner |
| `regulated_payload` | True places the topic in the `regulated` namespace. The same in every version of a name |

The registry lives in the database of the active Spring profile (JDBC, MongoDB or Neo4j). A read-only registry loads from a JSON file that the configuration names before start. The system reads the whole registry into memory at start. The service does not start when it cannot read the registry. Producers and the query service read memory only.

The system writes a change to the database and then to memory. An optimistic lock rejects a conflicting version (UC-001 A7).

### 5.2 The event type log

The system applies a file that populates or updates the registry once. At start, the system calculates the fingerprint of the file. It applies the file only when the event type log does not hold the fingerprint. After it applies the file, it writes the file name, the fingerprint and the time of use (entity `EVENT_TYPE_LOG`, FR-118). The system never changes or deletes a record.

The system rejects an invalid file, stops the start and writes no record. It applies a corrected file at the next start (UC-001 A13). A read-only registry never applies a file to a database.

### 5.3 Resolution: from a request to a plan

A request names a topic, or event types that share a topic. The registry gives the plan.

| Request has | Resolution |
|---|---|
| topic only | the active types of that topic |
| event types only | the topic of their current entries, which must be one topic. The system rejects more than one topic and names the topics and the types |
| both | the intersection. A type that is not on the topic is rejected |
| neither | rejected |

The plan holds the topic and the event types. For each type, it holds the permitted age, the retry limit, the size limit and the batching policy (UC-003 step 2).

### 5.4 Retention and shared topics

In Pulsar, retention is a property of the topic and not of the event type. A shared topic takes the largest override of its types, up to the global maximum (OQ-151, UC-001 BR-010). A type with no override counts as the global maximum. The registry rejects an entry that asks for more than the global maximum, so a query never promises more than the log holds. A topic that the system creates follows FR-002 and FR-009. It has a globally configured period and no compaction.

### 5.5 Batching

`NONE` gives one event in a batch. `UP_TO` gives up to the maximum batch size. A batch holds events of one event type only, so a shared topic can host both policies (UC-003 BR-007).

### 5.6 Topics are created at start

At start, the system checks the topic of each current registry entry. It creates the topic when the topic does not exist, in the namespace that the indicator gives. It never changes or deletes an existing topic. It publishes a status event for each topic that it creates (UC-001 BR-007).

UC-005 is the topic migration. The registry entry moves to a new topic as a new version, and the events stay on the old topic. A query that names the old topic reads the old topic, with no warning (UC-005 BR-002 and BR-007).

## 6. Making the log immutable

Pulsar never rewrites or deletes one message. It has no update operation and no delete operation for one entry. To make the log immutable, the system denies the operations that remove data in bulk. The table lists these operations.

| Operation | Effect | Control |
|---|---|---|
| Retention expiry | Deletes acknowledged messages past the policy | Set `-1 / -1` (no limit of time and size) — [retention cookbook](https://pulsar.apache.org/docs/5.0.x/cookbooks-retention-expiry/) |
| Message TTL | Acknowledges old messages automatically, so that they can be deleted | Leave TTL at `0` (disabled) |
| Backlog quota with `consumer_backlog_eviction` | Drops the oldest backlog | Use `producer_request_hold` instead |
| Inactive topic deletion | Deletes a quiet topic when the inactivity check of the broker (default every 60 s) finds it unused | Set `brokerDeleteInactiveTopicsEnabled=false` in `broker.conf` before you create topics. It is a broker setting and not a namespace policy ([Manage topics](https://pulsar.apache.org/docs/5.0.x/admin-api-topics/)) |
| `topics truncate` | Moves all cursors to the end and deletes the inactive ledgers | Operators only. Never in the credentials of an application |
| `topics delete` | Removes the topic and its data | Operator-only |
| Compaction | Rewrites the read view to the newest message of each key | Do not compact the log |

The retention of a topic is a globally configured period. An event type can lower it (FR-002, FR-114 to FR-117). The system uses no object storage and no offload (FR-010 is rejected).

The service does not remove duplicate events. A producer that sends an event again gets a second event with a new event identity (OQ-070). A subscriber drops a repeated event by the event identity that it received (C-009).

The credentials are more important than any one setting:

- producers: `produce` on the log namespaces only, and only through the service. A producer calls the publish operation of UC-002 (FR-021 is rejected);
- the query service: `consume` on the log, `produce` on the status topics (FR-092);
- subscribers: no `consume` permission on the event log (FR-093). See §15 on how the library of UC-004 reads;
- `pulsar-admin` and namespace administration: operators only ([Managing permissions](https://pulsar.apache.org/docs/next/admin-api-permissions/)).

## 7. The Elasticsearch projection

The index is a copy for examination and audit. The query service never reads it to find the state of an event (C-018). The durable subscription holds the progress of a query. The event deliveries hold the status of an event. The index can be late without a change to what a query returns. The system does not rebuild an index from the log.

Elasticsearch holds two indexes: the event index and the event delivery index. The system configures a Pulsar IO sink for each topic and each status topic when it creates the topic (FR-123):

| Index | Source | Document | Written by |
|---|---|---|---|
| event index | each topic of the event log namespace | `EVENT` (entity model) | the sink of the topic (C-003) |
| event index | the regulated replication topic | `EVENT` without the payload | the sink of the regulated replication topic |
| event delivery index | each `<topic>-status` topic | `EVENT_DELIVERY` (entity model) | the sink of the status topic |

For the `regulated` namespace, a regulated topic listener reads each topic, removes the payload from each message and writes the copy to the regulated replication topic (FR-107). The listener writes to that topic only (FR-094). A sink then copies the regulated replication topic to the event index.

There is no rebuild of an index from Pulsar (FR-041 and NFR-023 are rejected). The management of the data in Elasticsearch is outside the system.

### 7.1 Mapping rules

The mapping has three main rules:

1. **`dynamic: strict`.** Without it, a free-form `properties` map creates a new Elasticsearch field for each key, and the cluster reaches its field limit. With it, an unknown field fails at index time (FR-039) and the mapping does not grow.
2. **`properties` as `flattened`.** Any key stays searchable by exact match (`properties.region: emea`) and the mapping does not grow (FR-037).
3. **`payload` as `type: object, enabled: false`.** The index stores the payload in `_source` and returns it on a fetch. The index never indexes the payload (FR-038).

Events (field names follow the entity model):

| Field | Type | Why |
|---|---|---|
| `event_id` | `keyword` | `_id`, deduplication |
| `topic` | `keyword` | the topic of the event (FR-018); see OQ-085 |
| `event_type`, `producer`, `schema_name` | `keyword` | exact filters |
| `event_version` | `integer` | the registry version of the type |
| `correlation_id` | `keyword` | thread queries |
| `occurred_at`, `published_at` | `date` (`epoch_millis`) | examination by time |
| `properties` | `flattened` | free-form metadata |
| `payload` | `object`, `enabled:false` | stored, not searched; absent for a regulated payload |

Event deliveries:

| Field | Type | Why |
|---|---|---|
| `id` | `keyword` | `_id` |
| `event_id` | `keyword` | the event that the status tracks |
| `status_topic`, `subscriber_id`, `subscription` | `keyword` | attribute a delivery to a subscriber and a query |
| `status` | `keyword` | `DELIVERED`, `IGNORED`, `DISCARDED`, `FAILED`, `DEAD_LETTERED` |
| `acknowledged` | `boolean` | the service acknowledged the message |
| `attempt` | `integer` | the number of the attempt |
| `reason` | `keyword` (`ignore_above`) | read by a person, not searched |
| `status_at` | `date` (`epoch_millis`) | examination by time |

Index sorting on `published_at` and `status_at` helps range scans over a time window. The shard count depends more on the data volume than on the query count. Start with 6 primary shards for each 50 GB/day and measure.

### 7.2 Sink configuration

Each sink writes one document for each message, with the key `primaryFields`. This makes a replay safe. Set `primaryFields` to `event_id` (events) or `id` (deliveries). A message that the sink reads again then overwrites its own document (FR-015). `indexName` also accepts date patterns (`events-%{+yyyy.MM.dd}`), if you want a new index each day ([Elasticsearch sink connector](https://pulsar.apache.org/docs/5.0.x/io-elasticsearch-sink/)).

These settings are important:

- `schemaEnable: true`: the sink needs it for JSON schema mapping. Without it, the sink indexes the raw bytes.
- `keyIgnore: true`: the key comes from the payload and not from the message key.
- `malformedDocAction: FAIL`: a document that does not fit the strict mapping must stop the sink and must not disappear (FR-040). Raise an alert on the sink status (NFR-020).
- `bulkEnabled: true` with `bulkActions` of 1,000 to 2,000. Without it, the sink makes one HTTP call for each message, and the sink limits the rate before the broker does.
- **Install the connector NAR.** The Pulsar 5.0 server images do not include connector archives. `builtin://` means that the connectors directory of the worker holds the archive and the name selects it. Put `pulsar-io-elastic-search-5.0.1.nar` on every worker. Confirm the name with `pulsar-admin sinks available-sinks` (C-004, [Built-in connectors](https://pulsar.apache.org/docs/5.0.x/io-connectors/)).
- `password` is a `${ES_PASSWORD}` placeholder. The system reads it from the secrets map of the connector (`--secrets` or a secrets provider). It is not a literal value (NFR-015). Give each sink an Elasticsearch user with write permission on the event index and the event delivery index only (FR-094, NFR-016).
- `processingGuarantees: ATLEAST_ONCE` is sufficient. At-least-once delivery and a fixed `_id` give the effect of one write.
- A sink does not read a topic of the `regulated` namespace. The regulated topic listener removes the payload from each message and writes the copy, with the same event identity, to the regulated replication topic. The sink of that topic writes the document with the same `_id`. The index never holds a regulated payload.

Full config: `config/es-sink-events.json`.

### 7.3 Lag, and why it does not matter to a query

The sink acknowledges its input only after Elasticsearch accepts the write. The index is therefore behind the log by about the `refresh_interval` plus the queue time. This delay is a quality measure and not a risk to correctness:

- a query does not read the index, so a late index cannot make a query skip an event;
- the system needs no watermark, no heartbeat event and no wait for the index. FR-042, FR-043, FR-044, FR-065, FR-066 and FR-067 are removed or rejected;
- the freshness target is NFR-003 (5 seconds at the 95th percentile);
- the system gives the delay as a metric (NFR-019);
- the system raises an alert when a sink stops or a subscription does not move (NFR-020).

A reader of the index must know that the index can be behind the log. The event deliveries and the log give the true state of an event.

### 7.4 Payload in the index

The index keeps the payload in `_source` and does not index it (FR-038). An auditor can read an old event without a call to the log. This copy is for convenience:

- a query never reads the payload from the index. The subscription retrieves it from the log;
- Pulsar limits the message size, and the service has no large-payload path and no object storage (§4.4);
- the payload of an event type with the indicator `regulated-payload` never reaches the index, because the regulated topic listener removes it (FR-107).

## 8. The REST interface of the Subscriber (UC-003)

UC-003 is a synchronous request. The Subscriber asks and gets the events in the answer.

| Operation | Purpose |
|---|---|
| Subscribe and receive | The request has the subscriber name, a topic or event types, an age, equality criteria, the number of events wanted and a time limit. The answer has the events in batches of one event type. |
| Acknowledge | The Subscriber confirms the events that it received. The service acknowledges the messages in the subscription. |
| Discard | The Subscriber refuses a message. The service acknowledges the message and sets the status DISCARDED. |
| Fail | The Subscriber reports that it could not process an event. The status is FAILED. The subscription gives the message again with a higher attempt number. |

These rules apply to every operation:

- **Plan before execution.** The system checks the request against the plan (UC-003 steps 2 and 3). The system rejects the request with an error that names the fault. These are the faults:
  - an unknown event type;
  - an event type that is not on the topic;
  - event types on more than one topic;
  - an age that is too long;
  - a criterion that is not an equality comparison.
- **Equality only.** An AND condition joins fields and an OR condition joins values of one field (C-011).
- **The system checks the age and does not shorten it.** The system rejects an age that is longer than the permitted age.
- **An error never looks like an empty answer** (UC-003 BR-003). The system returns an empty answer only when no event matches before the time limit.
- **The answer has limits.** The number wanted, the size limit and the time limit apply. The first limit that the system reaches ends the answer.
- **Own subscriptions only.** A Subscriber receives the events of its own subscriptions (UC-003 BR-009).
- **Errors** use RFC 9457 Problem Details. The base path and the contract style are not fixed (see §15).

## 9. The query as a durable subscription

A query is a durable subscription on one topic. The subscription keeps the progress of the query. The design has no history phase, no live phase, no boundary and no watermark. Nothing in the query path reads the index.

### 9.1 How a request runs

```
request(subscriberName, topic or types, age, criteria, wanted, timeLimit):
    plan = resolve(request)                       # one topic, §5.3
    check(age <= plan.permittedAge)
    name = subscriberName + "." + fingerprint(criteria)
    sub  = find(plan.topic, name)
    if sub is missing:
        sub = create(plan.topic, name, brokerCriteria, startAt = now - age on publish time)

    while count < wanted and size < sizeLimit and time < timeLimit:
        message = sub.next()
        if not passes(message, remainingCriteria):
            status(message, IGNORED); sub.ack(message); continue
        result.add(message)

    return batches(result); status(each, DELIVERED)
    # the Subscriber confirms, then: sub.ack(each)
```

UC-004 uses the same subscription with the same name. The library of the Subscriber reads the subscription with the Pulsar client. The Pulsar client pushes the messages to the library (FR-084). The library calls the registered function with the events that pass, as a Spring listener calls its handler. The push is a requirement of the solution and not of the query service.

### 9.2 Where the criteria run

| Criterion | Applied | Status of a message that fails |
|---|---|---|
| Event type and property equality that the entry filter supports | On the broker, in the subscription | Never delivered |
| A criterion the entry filter cannot apply | On retrieval | IGNORED, and the message is acknowledged |
| A message that the Subscriber or the registered function refuses | By the Subscriber | DISCARDED, and the message is acknowledged |

An entry filter is a broker plugin. It needs an archive that an operator installs and a restart of the broker. Its properties do not change. A changed query is a new subscription. The filter saves network and CPU. It is not an index.

### 9.3 Why this has no gap

The service creates the subscription before it reads any message. The subscription starts at the start of the age. Every later message belongs to the subscription. Three rules give this result:

- **Subscription first** (FR-061).
- **Acknowledge after hand-over.** The system acknowledges a message after the Subscriber has it, or after the system ignores, discards or dead-letters it. A crash gives a duplicate and never a gap (FR-069).
- **Resume, never create again.** When the subscription exists, the query resumes. The system never moves a subscription to the newest position (FR-072).

### 9.4 One topic per plan

Two topics have two positions that do not show the same instant. A request for two topics is two requests (FR-102).

### 9.5 The clock assumption

The age starts at `now − age` on the publish time that the broker recorded. The clocks of the service and the broker must agree within a known small difference (C-012). The age cannot use the occurred time as a position, because a producer can publish an event long after it occurred. The subscription starts at the publish time. The service checks the occurred time on retrieval. The system does not find an event that was published before the window and has an occurred time inside it (UC-003 BR-004).

### 9.6 Consequences

- **Restart.** After a restart, the query finds its subscription and continues (FR-071, NFR-012).
- **Order from the subscription.** The service does not sort. A partitioned topic gives the order of each partition only (UC-003 BR-005, C-010).
- **One query for each Subscriber.** The age applies at the first use. A later use continues at the next message that the system did not deliver (FR-112).
- **Visible.** Each message that the system handles has a status on the status topic.
- **Stale subscriptions.** A Subscriber that never returns, or never unregisters, leaves a subscription. UC-006 removes it after the stale period. A global configuration gives the stale period, and an event type can override it. A subscription with several event types takes the longest period (OQ-150). When the system deletes a stale subscription, it deletes the unacknowledged messages of the subscription. The events stay in the log.

## 10. Where delivery data lives

The design has no delivery topics, delivery records, sequence numbers or delivery identities. The Subscriber gets the events in the answer of UC-003 and in the call to its registered function in UC-004. The only delivery data is the status on the status topic. The durable subscription holds the position. A Subscriber has no consume permission on the event log (FR-093).

A retry is not a new subscription. The subscription gives the message again with a higher attempt number. The retry limit moves the message to the dead-letter queue (UC-003 A8, UC-004 A3). A global configuration gives the retry limit, and an event type can override it.

### 10.1 Backpressure

A slow Subscriber must not slow the log. UC-003 returns at the time limit. In UC-004, the service stops the retrieval until the registered function can take more events (UC-004 A5). A slow reader does not change the event log.

## 11. Delivery status

### 11.1 The status

The system writes one message on `<topic>-status` for each event that it handles and for each attempt. A status is a new message and never a change (entity `EVENT_DELIVERY`):

| Field | Meaning |
|---|---|
| `id` | Unique, UUIDv7, sortable by time |
| `event_id`, `status_topic` | The event and the status topic |
| `subscriber_id`, `subscription` | The Subscriber and the name of the subscription |
| `status` | DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED |
| `acknowledged`, `attempt`, `reason`, `status_at` | Acknowledged, attempt, reason, status time |

All listeners of a topic share its status topic (UC-004 BR-012).

### 11.2 Cleanup

The system deletes the messages of a status topic after the copy to Elasticsearch is confirmed (FR-113). The index of event deliveries holds the history. The system never reads it for state. A status topic therefore holds no second copy of the event deliveries. The status topics cannot recreate the index of event deliveries after a cleanup, and the system does not rebuild an index (UC-008 BR-007, OQ-166).

### 11.3 What to alert on

- The sink runs and the subscription does not move. The index refuses documents (NFR-020).
- The index delay of a topic grows (NFR-019).
- The FAILED count or the DEAD_LETTERED count of one Subscriber grows.
- A subscription has a backlog and no reader. This is a stale subscription for UC-006.
- A status event fails after a topic migration (UC-005 A7).

## 12. Guarantees and failure modes

| Scenario | Behaviour |
|---|---|
| Query service restarts during UC-004 | The subscription resumes at the stored position |
| Subscriber does not confirm (UC-003) | The system does not acknowledge the message. The subscription gives it again with a higher attempt number. The retry limit sends it to the dead-letter queue |
| Elasticsearch is down | The log accepts events during an outage of 1 hour (NFR-009). The status topics keep their messages. The copy continues when the index accepts documents |
| Index lost | The system does not rebuild an index from the log. The management of the data in Elasticsearch, such as a restore from a backup, is outside the system (UC-008 BR-007) |
| Log full | The producer waits up to `spring.pulsar.producer.send-timeout` and then gets an error. The system never discards an event (FR-006) |
| Registry cannot be read at start | The service does not start (UC-001 A13) |
| Registry is read-only | The system rejects a change (UC-001 A11) |
| Poison event | The retry limit sends it to the dead-letter queue. The subscription continues |
| Unauthorized producer | The service rejects the event (UC-002 A8) |

Exactly-once delivery is out of scope (C-009). The design gives at-least-once delivery. The Subscriber uses the event identity to drop a repeated event.

## 13. Scaling

- **One subscription for each query.** The broker does the fan-out. Watch the number of subscriptions of each topic and of each broker. UC-006 keeps the number low when it removes stale subscriptions.
- **Entry filters** reject entries on the broker. They need an archive that an operator installs and a restart. They are not an index.
- **A router for many standing queries** is a later step. One reader for each topic evaluates an index of predicates in memory. This design does not need it yet.
- **Namespaces** divide the data by tenant. The `regulated` namespace is separate. It has its own retention and its own copy component.

## 14. Alternatives considered

| Alternative | Why not |
|---|---|
| Read the history from Elasticsearch and hand over to a live subscription | It needs a boundary and a watermark, and it has two sources for one answer. OQ-079 and C-018 reject it |
| A topic for each Subscriber (delivery topic) | It gives a second copy of each event, with its own retention and permissions. OQ-084 rejects it |
| The service sorts the window | It needs a buffer with no limit. OQ-082 rejects it |
| Heartbeat events to move a watermark | The design has no watermark (FR-042 is removed) |
| A gateway for push | The service has no responsibility for push. The library receives the push through the Pulsar client (FR-084) |
| Object storage and offload | The system does not need them (FR-010 is rejected, OQ-060) |
| Compacted event-registry topic | The registry is a database or a file. The system keeps it in memory (FR-029) |
| Pulsar SQL or Trino over BookKeeper | It scans all data, needs a separate deployment and has high latency |
| Kafka | It has no built-in property map and no Elasticsearch sink of the same kind |

## 15. Open points

`docs/open_questions.md` holds the questions of the specification. The design still needs answers to these points:

1. **How does the library of UC-004 read without consume permission on the event log?** OQ-164 resolves this. FR-093 gives a Subscriber permission on its own durable subscription only. FR-084 says that the library uses the Pulsar client to receive the pushed messages.
2. **Contract of the REST interface.** The base path and the error format are not fixed (OQ-040). OQ-165 gives the operations of UC-003.
3. **Subscription cost.** Measure 2,000 subscriptions on one topic. Measure the broker memory, the cursor persistence and the `topics stats` latency.
4. **Entry filter coverage.** Measure which criteria the entry filter applies. Measure how many messages the service marks IGNORED.
5. **Status topic and index.** Confirm that the sink acknowledges a message only after Elasticsearch accepts it. The cleanup of FR-113 needs this.
6. **Shared topics.** Find how often event types with different retention share a topic. When this is frequent, the rule of the largest override has a real cost.

## Sources

- [Apache Pulsar: Message retention and expiry](https://pulsar.apache.org/docs/5.0.x/cookbooks-retention-expiry/)
- [Apache Pulsar: Readers (client concepts)](https://pulsar.apache.org/docs/client-libraries/readers/)
- [Apache Pulsar: ReaderBuilder API](https://pulsar.apache.org/api/client/5.0.x/org/apache/pulsar/client/api/ReaderBuilder.html)
- [Apache Pulsar: Consumer.seek API](https://pulsar.apache.org/api/client/5.0.x/org/apache/pulsar/client/api/Consumer)
- [Apache Pulsar: pulsar-admin reference (retention, reset-cursor)](https://pulsar.apache.org/docs/5.0.x/reference-pulsar-admin/)
- [Apache Pulsar: Elasticsearch sink connector](https://pulsar.apache.org/docs/5.0.x/io-elasticsearch-sink/)
- [Apache Pulsar: Topics admin API (getMessagesById, getMessageIdByTimestamp)](https://pulsar.apache.org/api/admin/5.0.x/org/apache/pulsar/client/admin/Topics.html)
- [Apache Pulsar: Pulsar plugin development (entry filters)](https://pulsar.apache.org/docs/5.0.x/develop-plugin/)
- [Apache Pulsar: ConsumerBuilder.subscriptionProperties](https://pulsar.apache.org/api/client/5.0.x/org/apache/pulsar/client/api/ConsumerBuilder.html)
- [Apache Pulsar: Manage topics (inactive deletion, truncate)](https://pulsar.apache.org/docs/5.0.x/admin-api-topics/)
- [Apache Pulsar: Messaging concepts (properties, keys, sequence IDs)](https://pulsar.apache.org/docs/next/concepts-messaging/)
- [Apache Pulsar: MessageId API](https://pulsar.apache.org/api/client/5.0.x/org/apache/pulsar/client/api/MessageId.html)
- [Apache Pulsar: Topics, topic compaction concepts](https://pulsar.apache.org/docs/5.0.x/concepts-topic-compaction/)
- [Apache Pulsar: Scalable topics](https://pulsar.apache.org/docs/5.0.x/concepts-scalable-topics/)
- [Apache Pulsar: Topic compaction cookbook](https://pulsar.apache.org/docs/5.0.x/cookbooks-compaction/)
- [Apache Pulsar: Built-in connectors](https://pulsar.apache.org/docs/5.0.x/io-connectors/)
- [Apache Pulsar: Managing permissions](https://pulsar.apache.org/docs/next/admin-api-permissions/)
- [Apache Pulsar: Connector admin CLI (`--subs-name`)](https://pulsar.apache.org/docs/4.1.x/io-cli/)
- [Apache Pulsar: Pulsar SQL overview](https://pulsar.apache.org/docs/3.1.x/sql-overview/)
- [Apache Pulsar: Downloads and supported versions](https://pulsar.apache.org/download/)
