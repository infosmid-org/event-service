# Vision: Immutable Event Log

## Mission

An organisation must be able to prove what happened and when it happened. A message system usually keeps an event only until a reader takes it. A team that arrives later cannot find the events of last month that match its criteria.

This product keeps every event in an append-only log on Apache Pulsar. Pulsar maintains the log and its durable subscriptions. A subscriber can attach to the log at any time, including after the events were published. The subscriber registers a listener with an age and criteria. The system applies the criteria before the subscriber processes an event.

The system makes one durable subscription for the query of the subscriber. The subscription starts at the age and then continues with the events that arrive. The subscriber therefore reads one stream in the order of the subscription. The subscription keeps the position of the subscriber.

The record and the index have different jobs. Pulsar holds the record and never changes it. Elasticsearch holds indexes for audit and examination. The event index holds a copy of the events. The event delivery index holds a copy of the event deliveries. Pulsar IO replicates both. One more index holds the audit trail of the subscriptions. The query service never reads the index. The system does not rebuild an index from the log.

## Target users

- Subscriber. An application or an analyst that needs events from the past. It was not present when the events were published. It registers one listener and receives one stream of events.
- Event producer. An application that publishes events. It publishes each event one time and does not track the readers.
- Event owner. The person who owns an event type. This person declares its topic and retention in the application resource.
- Platform operator. The person who runs the log. This person needs the record to stay immutable, and needs to see what happened to each event.
- Auditor. The person who checks the record. This person needs proof that no event changed and that a subscriber received the true events.

## Goals

- Keep each event for the configured retention period of its topic, without change.
- Rely on Pulsar to maintain the log, the durable subscriptions and the position of each subscriber.
- Answer a query that reaches back to the configured maximum age, with one registration and one subscription.
- Accept 5,000 events per second at peak.
- Serve 1,000 live queries at the same time.
- Give each subscriber a complete result, with no gap between the events from the past and the events that arrive later.
- Record the status of each event for each subscriber, for the subscriber, the platform operator and the auditor.

## Configured periods

A global configuration gives each period below. An event type can override a period with a smaller value, except where the line says otherwise. The values are not fixed in the vision.

- Retention of a topic: the time that the log keeps an event.
- Maximum age of a query: the longest age that a subscriber can ask for.
- Send timeout of a producer: the longest wait for the log to acknowledge an event, also when the log is full (`spring.pulsar.producer.send-timeout`). An event type cannot override it.
- Amount of index data: a global value, with a periodic check of the estimated growth.
- Alarm period of the index capacity: the system raises an alert when less time than this remains.

## Scope

### In scope

- An append-only event log on Apache Pulsar.
- An event registry that gives the topic and the retention of each event type. The system loads it from an application resource and keeps it in memory.
- An API that lists the event types. It does not change them.
- A query with one topic, or with event types that share a topic, an age and criteria.
- A durable subscription for each query, which Pulsar maintains. The system applies the criteria before the subscriber processes an event.
- A REST interface for an event producer, and a client library for an asynchronous subscriber. The library receives the events that the Pulsar client pushes.
- Event delivery status for each event. The service publishes each status to the topic `<topic>:status`. The topic is the topic that the event type gives.
- An event index and an event delivery index in Elasticsearch, for audit and examination. The system configures a Pulsar IO sink for each topic and each status topic. The sink copies the events and the event deliveries.
- An audit trail of the subscriptions. The system sends each record to its own index in Elasticsearch.

### Deferred after the MVP

- A synchronous subscriber, which gets events through the API.
- Topic migration.
- The removal of stale subscriptions.
- A change of an event type at run time, with its versions and its audit trail.
- A database for the event registry.
- The verification of producer and subscriber names.
- Regulated event types, their topics and the 'regulated' namespace.

### Out of scope

- A query that spans topics. The system rejects it and names the topics.
- Change or deletion of a published event.
- Full-text search and sorting by property value. 
- A user interface. The product is an API, a client library and a set of topics.
- A delivery topic for each subscriber.
- A rebuild of an index from the log.

## Constraints

- Apache Pulsar 5.0 LTS. Elasticsearch holds the audit copy.
- Pulsar keeps no index of properties, so the system applies the criteria to the events that it receives.
- Retention is a property of a topic, not of an event type.
- A query has one topic. A type that moves to another topic splits one query into two.
- The index holds a configured amount of data. The system warns when the estimated growth can exceed it.
- Pulsar and Elasticsearch keep their own logins and permissions. The system takes producer and subscriber names as given.
- Applications use least privilege. No application has administrative rights on the log. A subscriber consumes through its own subscription only. Its library also publishes delivery statuses and audit records.

## Success measures

- A subscriber that creates a query receives every matching event, and a test shows that no event is missing between the events from the past and the events that arrive later.
- A test shows that no event changed after publish and that no event was lost after the broker acknowledged it.
- The log holds 5,000 events per second and 1,000 live queries, in one hour of load.
- The index is at most 5 seconds behind the log at the 95th percentile, and delivery takes at most 2 seconds at the 95th percentile.
- The platform operator can answer "what happened to this event for this subscriber" from the event deliveries, without a request to the subscriber.
