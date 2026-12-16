# Entity Model

This model covers the MVP. The event type lives in the application resource and in memory, and the system has no registry database. The service and the library of the Subscriber each load their own copy.

The event is a message on its topic. The delivery status is a message on the status topic of that topic. The audit record of a subscription is a message on the audit topic. Pulsar holds the durable subscriptions, and they are not entities here.

A sink copies the event, the event delivery and the audit record into their indexes. An ingest pipeline adds the field `ingested_at` to each document. The messages and the index documents use the attribute names in snake_case, for example `event_id` and `ingested_at` (UC-001 BR-022, UC-002 BR-018).

The event type log and the audit record of an event type are deferred after the MVP (FR-118, FR-124), and this model does not show them.

## Entity Relationship Diagram

```mermaid
erDiagram
    EVENT_TYPE ||--o{ EVENT : "classifies"
    EVENT ||--o{ EVENT_DELIVERY : "is tracked by"
    EVENT_TYPE {
        String name PK
        String topic
    }
    EVENT {
        String event_id PK
        String event_type
        String correlation_id
        DateTime occurred_at
        DateTime published_at
        DateTime ingested_at
    }
    EVENT_DELIVERY {
        String id PK
        String event_id FK
        String subscriber_id
        String status
        DateTime status_at
        DateTime ingested_at
    }
    SUBSCRIPTION_CHANGE {
        String id PK
        DateTime timestamp
        String change_type
        DateTime ingested_at
    }
```

### EVENT_TYPE

The registration of one event type, as the application resource declares it and as memory holds it.

| Attribute         | Description                                                                           | Data Type | Length/Precision | Validation Rules                  |
|-------------------|---------------------------------------------------------------------------------------|-----------|------------------|-----------------------------------|
| name              | Name of the event type                                                                | String    | 100              | Primary Key                       |
| version           | Version of the registration; always 1 in the MVP                                      | Integer   | 10               | Not Null, Min: 1, Max: 2147483647 |
| topic             | Short name of the topic, without a tenant and a namespace                             | String    | 100              | Not Null                          |
| owner             | Name of the event owner                                                               | String    | 100              | Not Null                          |
| retention         | Retention as an ISO 8601 duration; empty uses the global maximum                      | String    | 50               | Optional                          |
| max_age           | Longest age of a query, as an ISO 8601 duration; empty uses the global maximum        | String    | 50               | Optional                          |
| max_retry         | Retry limit of the registered function; empty uses the global value                   | Integer   | 10               | Optional                          |
| ack_timeout       | Listener acknowledgement timeout, ISO 8601 duration; empty uses the global value      | String    | 50               | Optional                          |
| schema            | Complete JSON Schema of the event payload                                             | String    | 65535            | Optional                          |

#### Constraints

- The retention and the maximum age are not longer than the global maximum values of the event log namespace.
- The retention of a shared topic is the longest retention of its event types, within the global maximum.
- The system adds the tenant and the namespace of the event log only when it gives the topic to Pulsar (UC-001 BR-004). The registry and the response of the API keep the short name.
- Event types whose prefixes overlap have the same owner.

### EVENT

One event that the system receives in a publish and places in the event log. The event type and the event type version classify the event. The log never changes it.

| Attribute      | Description                                                                                                             | Data Type | Length/Precision | Validation Rules |
|----------------|-------------------------------------------------------------------------------------------------------------------------|-----------|------------------|------------------|
| event_id       | Event identity; created by the service, unique, permanent and sortable by time                                          | String    | 36               | Primary Key      |
| event_type     | Event type of the event                                                                                                 | String    | 100              | Not Null         |
| event_version  | Version of the event type                                                                                               | Integer   | 10               | Not Null         |
| producer       | Name of the event producer                                                                                              | String    | 100              | Not Null         |
| correlation_id | Correlation identity that joins related events; the service gives the event identity when the event producer gives none | String    | 100              | Not Null         |
| occurred_at    | Occurred time; the service assigns it when the event producer gives none                                                | DateTime  | -                | Not Null         |
| published_at   | Publish time that the service determines at send                                                                        | DateTime  | -                | Not Null         |
| properties     | Key and value pairs as a JSON map                                                                                           | String    | 5242880          | Optional         |
| payload        | The event payload as JSON                                                                                                 | String    | 5242880          | Optional         |
| ingested_at    | Time when Elasticsearch received the event. The ingest pipeline sets it in the index document. The log does not hold it | DateTime  | -                | Optional         |

#### Constraints

- The event carries no topic, and the event type gives it.
- The properties and the payload together do not exceed the message size limit of Pulsar.
- The event attributes are reserved. A key in the properties must not use the name of an event attribute.
- The attribute `ingested_at` exists in the event index only. The ingest pipeline sets it from the ingest timestamp, and the event in the log has no such value (OQ-222).

### EVENT_DELIVERY

One status of the delivery of one event to one subscriber, published to the status topic of the topic of the event (`<topic>:status`).

| Attribute     | Description                                                                               | Data Type | Length/Precision | Validation Rules                                                       |
|---------------|-------------------------------------------------------------------------------------------|-----------|------------------|------------------------------------------------------------------------|
| id            | Unique identifier of the delivery status, a time-sortable identifier                      | String    | 36               | Primary Key                                                            |
| event_id      | Event that the delivery status tracks                                                     | String    | 36               | Not Null, Foreign Key (EVENT.event_id)                                 |
| status_topic  | Full name of the status topic that holds the delivery status                              | String    | 310              | Not Null                                                               |
| subscriber_id | Subscriber name that the registration of the listener gives                               | String    | 100              | Not Null                                                               |
| subscription  | Name of the durable subscription: the subscriber name and the fingerprint of the criteria | String    | 200              | Not Null                                                               |
| status        | Delivery status of the event                                                              | String    | 20               | Not Null, Values: DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED, UNKNOWN |
| acknowledged  | True when the library acknowledged the message in the subscription                        | Boolean   | 1                | Not Null                                                               |
| attempt       | Number of the delivery attempt                                                            | Integer   | 10               | Not Null                                                               |
| reason        | Reason for a status of IGNORED, DISCARDED, FAILED, DEAD_LETTERED or UNKNOWN               | String    | 500              | Optional                                                               |
| status_at     | Time of the delivery status                                                               | DateTime  | -                | Not Null                                                               |
| ingested_at   | Time when Elasticsearch received the delivery status. The ingest pipeline sets it         | DateTime  | -                | Optional                                                               |

#### Constraints

- A repeated attempt for the same event is a new delivery status with a higher attempt number.
- A status topic is the topic of the event followed by `:status`.
- A message that does not meet the criteria of the query on receipt has the status IGNORED, and the library acknowledges it.
- A message that the registered function discards has the status DISCARDED, and the library acknowledges it.
- A message with the status DEAD_LETTERED is in the dead-letter topic of its topic (`<topic>:dlq`).
- A message whose event type the registry does not hold has the status UNKNOWN, and the library acknowledges it.
- The status DISCARDED has the value true in the attribute acknowledged.
- The attribute `ingested_at` exists in the event delivery index only. The ingest pipeline sets it, and the status topic has no such value.

### SUBSCRIPTION_CHANGE

One audit record of one change of a subscription. The system sends it to the subscription change index in Elasticsearch (FR-125).

| Attribute          | Description                                                                                                                                    | Data Type | Length/Precision | Validation Rules                                             |
|--------------------|------------------------------------------------------------------------------------------------------------------------------------------------|-----------|------------------|--------------------------------------------------------------|
| id                 | Unique identifier of the record, a UUIDv7                                                                                                      | String    | 36               | Primary Key                                                  |
| timestamp          | Time of the change                                                                                                                             | DateTime  | -                | Not Null                                                     |
| change_type        | Kind of change. The index field is `change_type`. TIMEOUT is deferred                                                                            | String    | 15               | Not Null, Values: CREATE, RE-ESTABLISH, DELETE                       |
| event_subscription | The subscription as JSON: name, topic, event types, age, correlation identity, properties, expressions. The index field is `event_subscription`, an object | String    | 5242880          | Not Null                                                     |
| ingested_at        | Time when Elasticsearch received the record. The ingest pipeline sets it in the index document (FR-127)                                         | DateTime  | -                | Optional                                                     |

#### Constraints

- The system never changes or deletes a record.
- The attribute `event_subscription` has no limit of its own. The message size limit of Pulsar applies.
- The change type CREATE records that the system created the subscription of a query.
- The change type RE-ESTABLISH records that a listener started and its subscription existed already.
- The change type DELETE records that the system deleted the subscription of a query to recreate it (UC-004 BR-004). It comes before the CREATE record of the new subscription.
- The attribute `ingested_at` exists in the subscription change index only. The ingest pipeline sets it, and the system does not send it.
