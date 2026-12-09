# Entity Model

The event type lives in the event registry database of the active registry profile (JDBC, MongoDB or Neo4j) and in memory. A read-only registry loads it from a JSON file and has no database. The event is a message on its topic. The delivery status is a message on the status topic of that topic. Pulsar holds the durable subscription of a query, and it is not an entity here. The event type log lives in the same store as the event type. The system also sends an audit record of each change of an event type and of each change of a subscription to Elasticsearch (FR-124, FR-125). A sink copies the event, the event delivery and the audit records into their indexes. An ingest pipeline adds the field `ingested_at` to each document.

## Entity Relationship Diagram

```mermaid
erDiagram
    EVENT_TYPE ||--o{ EVENT : "classifies"
    EVENT ||--o{ EVENT_DELIVERY : "is tracked by"
    EVENT_TYPE {
        Long id PK
        String name
        Integer version
    }
    EVENT_TYPE_LOG {
        Long id PK
        String file_fingerprint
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
    EVENT_TYPE_CHANGE {
        String id PK
        DateTime timestamp
        String change_type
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

One version of the registration of one event type in the event registry database, with the period when it is valid.

| Attribute         | Description                                                                                                            | Data Type | Length/Precision | Validation Rules                  |
|-------------------|------------------------------------------------------------------------------------------------------------------------|-----------|------------------|-----------------------------------|
| id                | Unique identifier                                                                                                      | Long      | 19               | Primary Key, Sequence             |
| name              | Name of the event type; the key of the current version                                                                 | String    | 100              | Not Null                          |
| version           | Version number of the registration, starting at 1                                                                      | Integer   | 10               | Not Null, Min: 1, Max: 2147483647 |
| topic             | Full name of the topic, including its namespace                                                                        | String    | 300              | Not Null                          |
| retention         | Retention as an ISO 8601 duration. It overrides the global maximum with a smaller value. Empty uses the global value | String    | 50               | Optional                          |
| max_age           | Longest age that a query can ask for, as an ISO 8601 duration. It overrides the global maximum with a smaller value      | String    | 50               | Optional                          |
| max_retry         | Number of delivery attempts before the dead-letter queue; empty uses the global value                                  | Integer   | 10               | Optional                          |
| max_response_size | Size limit of one answer in bytes; empty uses the global value                                                         | Integer   | 10               | Optional                          |
| stale_period      | Idle time after which a subscription is stale, as an ISO 8601 duration; empty uses the global value                    | String    | 50               | Optional                          |
| schema_name       | Name of the schema of the event payload                                                                                | String    | 200              | Optional                          |
| delivery_batching | Batching policy of the event type                                                                                      | String    | 10               | Not Null, Values: NONE, UP_TO     |
| max_batch_size    | Largest number of events in one batch; given for the policy UP_TO only                                                 | Integer   | 10               | Optional                          |
| schema_version    | Version of the structure of the event payload                                                                          | Integer   | 10               | Not Null, Min: 1, Max: 2147483647 |
| owner             | Name of the event owner                                                                                                | String    | 100              | Optional                          |
| regulated_payload | The indicator 'regulated-payload'; true places the topic in the 'regulated' namespace                                  | Boolean   | 1                | Not Null                          |
| valid_from        | Start of the valid period                                                                                              | DateTime  | -                | Not Null                          |
| valid_to          | End of the valid period; empty for the current version                                                                 | DateTime  | -                | Optional                          |

#### Constraints

- The name and the version are unique together.
- The valid periods of the versions of one name do not overlap.
- The valid period ends after it starts.
- The maximum batch size is given when the batching policy is UP_TO, and empty when it is NONE.
- The retention and the maximum age are not longer than the global maximum values.
- The retention of a topic that event types share is the longest retention of those types, within the global maximum.
- The topic is in the 'regulated' namespace when the indicator is true, and in the event log namespace otherwise.
- The indicator is the same in every version of one name.

### EVENT_TYPE_LOG

One use of a file to populate or update the event registry, recorded so that the same file is not applied twice.

| Attribute        | Description                                             | Data Type | Length/Precision | Validation Rules      |
|------------------|---------------------------------------------------------|-----------|------------------|-----------------------|
| id               | Unique identifier                                       | Long      | 19               | Primary Key, Sequence |
| file_name        | Name of the file that populated or updated the registry | String    | 300              | Not Null              |
| file_fingerprint | Fingerprint of the content of the file                  | String    | 64               | Not Null, Unique      |
| applied_at       | Time when the system applied the file                   | DateTime  | -                | Not Null              |

#### Constraints

- The system writes a record when it applies a file, and it applies a file only when its fingerprint is not yet recorded.
- A record is never changed or deleted.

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
| properties     | Key and value pairs as a JSON map                                                                                           | String    | 4000             | Optional         |
| payload        | The event payload as JSON                                                                                                 | String    | 5242880          | Optional         |
| ingested_at    | Time when Elasticsearch received the event. The ingest pipeline sets it in the index document. The log does not hold it | DateTime  | -                | Optional         |


#### Constraints

- The event carries no topic, and the event type gives it.
- The properties and the payload together do not exceed the message size limit of Pulsar.
- The payload is not sent to Elasticsearch for an event of an event type with the indicator 'regulated-payload'.
- The event attributes are reserved. A key in the properties must not use the name of an event attribute.
- The attribute `ingested_at` exists in the event index only. The ingest pipeline sets it from the ingest timestamp, and the event in the log has no such value (OQ-222).

### EVENT_DELIVERY

One status of the delivery of one event to one subscriber, published to the status topic of the topic of the event (`<topic>-status`).

| Attribute     | Description                                                                               | Data Type | Length/Precision | Validation Rules                                                       |
|---------------|-------------------------------------------------------------------------------------------|-----------|------------------|------------------------------------------------------------------------|
| id            | Unique identifier of the delivery status, a time-sortable identifier                      | String    | 36               | Primary Key                                                            |
| event_id      | Event that the delivery status tracks                                                     | String    | 36               | Not Null, Foreign Key (EVENT.event_id)                                 |
| status_topic  | Full name of the status topic that holds the delivery status                              | String    | 310              | Not Null                                                               |
| subscriber_id | Subscriber identity of the receiver                                                       | String    | 100              | Not Null                                                               |
| subscription  | Name of the durable subscription: the subscriber name and the fingerprint of the criteria | String    | 200              | Not Null                                                               |
| status        | Delivery status of the event                                                              | String    | 20               | Not Null, Values: DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED |
| acknowledged  | True when the service acknowledged the message in the subscription                        | Boolean   | 1                | Not Null                                                               |
| attempt       | Number of the delivery attempt                                                            | Integer   | 10               | Not Null                                                               |
| reason        | Reason for a status of IGNORED, DISCARDED, FAILED or DEAD_LETTERED                        | String    | 500              | Optional                                                               |
| status_at     | Time of the delivery status                                                               | DateTime  | -                | Not Null                                                               |
| ingested_at   | Time when Elasticsearch received the delivery status. The ingest pipeline sets it         | DateTime  | -                | Optional                                                               |

#### Constraints

- A repeated attempt for the same event is a new delivery status with a higher attempt number.
- A status topic is the topic of the event followed by `-status`.
- A message that the subscriber ignores, because the criteria that the subscription cannot apply do not match, has the status IGNORED.
- A message that the subscriber discards through the API has the status DISCARDED, and the service acknowledges it.
- The status DISCARDED has the value true in the attribute acknowledged.
- The attribute `ingested_at` exists in the event delivery index only. The ingest pipeline sets it, and the status topic has no such value.

### EVENT_TYPE_CHANGE

One audit record of one change of an event type. The system sends it to the event type change index in Elasticsearch (FR-124).

| Attribute   | Description                                                                                                   | Data Type | Length/Precision | Validation Rules                                       |
|-------------|---------------------------------------------------------------------------------------------------------------|-----------|------------------|--------------------------------------------------------|
| id          | Unique identifier of the record, a UUIDv7                                                                     | String    | 36               | Primary Key                                            |
| timestamp   | Time of the change                                                                                            | DateTime  | -                | Not Null                                               |
| change_type | Kind of change. The index field is `change-type`                                                              | String    | 10               | Not Null, Values: CREATE, UPDATE, MIGRATE, DISABLE, ENABLE |
| event_type  | The event type after the change, as JSON. The index field is `event-type`                                     | String    | 4000             | Not Null                                               |
| ingested_at | Time when Elasticsearch received the record. The ingest pipeline sets it in the index document (FR-127)         | DateTime  | -                | Optional                                               |

#### Constraints

- The system never changes or deletes a record.
- The change type CREATE is the first registration, and UPDATE is a change that writes a new version.
- The change type MIGRATE is a topic migration, DISABLE is a retirement, and ENABLE is the enabling of a retired event type.
- The attribute `ingested_at` exists in the event type change index only. The ingest pipeline sets it, and the system does not send it.

### SUBSCRIPTION_CHANGE

One audit record of one change of a subscription. The system sends it to the subscription change index in Elasticsearch (FR-125).

| Attribute          | Description                                                                                                                                    | Data Type | Length/Precision | Validation Rules                                             |
|--------------------|------------------------------------------------------------------------------------------------------------------------------------------------|-----------|------------------|--------------------------------------------------------------|
| id                 | Unique identifier of the record, a UUIDv7                                                                                                      | String    | 36               | Primary Key                                                  |
| timestamp          | Time of the change                                                                                                                             | DateTime  | -                | Not Null                                                     |
| change_type        | Kind of change. The index field is `change-type`                                                                                               | String    | 15               | Not Null, Values: CREATE, RE-ESTABLISH, TIMEOUT, DELETE       |
| event_subscription | The subscription as JSON: the name, the event types, the topic, the age and all other criteria. The index field is `event-subscription`       | String    | 8000             | Not Null                                                     |
| ingested_at        | Time when Elasticsearch received the record. The ingest pipeline sets it in the index document (FR-127)                                         | DateTime  | -                | Optional                                                     |

#### Constraints

- The system never changes or deletes a record.
- The change type CREATE is the first subscription of a query, and RE-ESTABLISH is a new subscription after the system deleted the old one.
- The change type TIMEOUT is the removal of a stale subscription by the system.
- The change type DELETE is a deletion by the Subscriber or the Platform Operator.
- The attribute `ingested_at` exists in the subscription change index only. The ingest pipeline sets it, and the system does not send it.
