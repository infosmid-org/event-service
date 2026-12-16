# Open Questions

## OQ-003: Do Heartbeat Events belong to UC-002 or to their own use case?

**Element:** FR-043  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Separate use case; UC-002 does not send heartbeats.  

Do Heartbeat Events belong to UC-002 or to their own use case? FR-042 says "each producer"; the glossary says "one producer".

Also concerns: UC-002, FR-042.

**Answer:** there is no need for heart beat events  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-043  

## OQ-004: Are UC-003 (history only) and UC-004 (history and live) the intended split?

**Element:** UC-004  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. UC-004 reuses UC-003 steps 3, 4 and 6 to 10 for its history phase.  

UC-003 fetches history only. UC-004 adds the live phase. Is this the split you want? The design calls them modes SNAPSHOT and SNAPSHOT_AND_LIVE; no requirement names the modes.

Also concerns: UC-003, UC-004.

**Answer:** UC-003 is for synchronous subscriptions that may be called periodically and the criteria may change resulting in a new durable subscription. All the criteria will be hashed to determine a unique value to combine with the subscriber name  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-006, UC-004 BR-003  

## OQ-005: Can a Subscriber ask for live events only, with no history (age zero)?

**Element:** FR-046  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. An age is always required.  

The design note says a query may be live only with a boundary. Can a Subscriber ask for live events only, with no history (age zero)?

Also concerns: UC-004, FR-046.

**Answer:** Yes when age is 0  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-046  

## OQ-006: Do we allow `partial` answers?

**Element:** FR-044  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No `partial` answer. The query fails with a retryable error.  

The design note (§7.3.1) reserves `partial` for SNAPSHOT-only queries. Do we allow `partial` answers? FR-053 and FR-068 forbid a silent gap.

Also concerns: UC-003, FR-044.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-053, FR-068  

## OQ-010: How does erasure work (crypto-shredding, payload reference in object storage, redaction at write)?

**Element:** C-016  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  

C-016 requires erasure of personal data within 30 days. FR-003, FR-004 and FR-008 make the log immutable and undeletable. How does erasure work (crypto-shredding, payload reference in object storage, redaction at write)?

Also concerns: UC-002, FR-003, FR-004, FR-098, C-016.

**Answer:** The event log will not contain any personal data it will contain technical events and may contain keys to business records. If there is a need to shorter lifecycle event logs a separate pulsar namespace will be created for the shorter lived events with an appropriate retention and message deletion process.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** C-016, C-017, FR-106, FR-097, FR-098, NFR-018  

## OQ-011: Is the maximum age for a query 90 days, or the retention of the registry entry?

**Element:** FR-055  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The shorter of the registry retention and the index retention. History older than the index is out of scope (use rebuild).  

FR-002 says the log keeps every event with no limit. NFR-008 says the index holds 90 days. FR-055 rejects an age longer than the permitted age. Is the maximum age for a query 90 days, or the retention of the registry entry?

Also concerns: UC-003, UC-004, FR-055, NFR-008.

**Answer:** there will be global configuration to determine the maximum age for a query and the maximum retention  
The event-type will provide for overriding the max age and retention with a smaller value.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-055, C-019  

## OQ-012: Which key scheme does the registry require, one key or two (type and type@version)?

**Element:** FR-029  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** Two keys, as in the design note §5.2. Compaction must not remove an old version.  

FR-025 and the design say a registry entry is never edited. FR-029 says the current entry is the newest record of a compacted topic. The design uses two keys (`type@version` and `type`). Which key scheme do we require?

Also concerns: UC-001, FR-029, FR-034.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 BR-003, BR-006  

## OQ-013: Does the ban on compaction of the event log cover event topics only?

**Element:** FR-009  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes.  

FR-009 forbids compaction of the event log. FR-029 and FR-089 need compaction of the registry and the state topic. Confirm that "event log" means event topics only.

Also concerns: UC-001, FR-009.

**Answer:** the event-type records multiple versions and they will be maintained.  
events only point to an event-type/version combination  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-009, FR-034  

## OQ-014: Who drops duplicates: the Subscriber, the query service, or both?

**Element:** FR-069  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Both: the service suppresses overlap duplicates, and the Subscriber handles all other repeats.  

FR-069 says the Subscriber drops duplicates. The design says the query service also suppresses duplicates in the overlap between the phases. Who is responsible?

Also concerns: UC-003, UC-004, FR-069.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-069  

## OQ-015: What is the text form of a log position, and what happens after a topic is recreated?

**Element:** FR-048  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** `ledger:entry:partition:batch`, valid for the topic as it exists. After a recreation the position is rejected.  

FR-016 says the log position is no business key. FR-048, FR-057 and FR-058 select by log position. The glossary and C-007 say it is not stable. What is the text form of a log position, and what happens after a topic is recreated?

Also concerns: UC-003 A6, FR-048, C-007.

**Answer:** position is determined by durable subscription only  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-048, FR-057, FR-058, FR-059  

## OQ-016: What order does the live phase promise?

**Element:** FR-080  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Partition order only for the live phase. Sort order applies to the history phase.  

FR-056 sorts history by publish time and then event identity. FR-080 keeps order in delivery. Live events arrive in partition order, so partitions can interleave. What order does the live phase promise?

Also concerns: UC-004, FR-056, FR-080, C-010.

**Answer:** the durable subscription will determine the order  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-080  

## OQ-017: Is a live event with an old occurred time delivered when the age uses occurred time?

**Element:** FR-064  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. The age limits the history window only.  

The live phase has no age check. A live event with an old occurred time (backfill) falls outside the age on the occurred-time basis. Is it delivered?

Also concerns: UC-004, FR-051, FR-064.

**Answer:** the criteria will be applied using age of published time if separate criteria on occured time is present it will apply to  message that pass the published time age.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-051, FR-064  

## OQ-020: Which interface does an Event Owner use (API, file, command line)?

**Element:** UC-001  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Which interface does an Event Owner use (API, file, command line)? C-015 excludes a user interface for Subscribers only.

Also concerns: UC-001.

**Answer:** The event owner can provide a file added to startup configuration or an API which can be used to change event types. The data from the file will be used to determine a hash that is recorded in event-type-log and applied only when it is not present in the event-type-log  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 1, A12, BR-011  

## OQ-021: Is an approval needed before a registration takes effect?

**Element:** UC-001  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No approval.  

Is an approval needed before a registration takes effect?

Also concerns: UC-001.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 main success scenario (no approval step)  

## OQ-022: Do the owner and the maximum batch size belong to the registry entry?

**Element:** FR-023  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes, both.  

FR-023 lists the entry fields but not the owner or the maximum batch size. Do they belong to the entry?

Also concerns: UC-001, FR-023.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-023  

## OQ-023: How does the registry learn the retention of a topic (FR-031)?

**Element:** UC-001 A2  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system reads it from the cluster at the time of the check. A later retention reduction is not detected.  

How does the registry learn the retention of a topic (FR-031)? Retention is set by the Platform Operator on the namespace or topic.

Also concerns: UC-001 A2, FR-031.

**Answer:** global configuration property determines max retention and event-type may contain overriding smaller value  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 4, A2, BR-002  

## OQ-024: What happens to producers and queries when a type retires (`to` set)?

**Element:** UC-001 A4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Producers get "unknown event type" for new events. Old events stay queryable.  

What happens to producers and queries when a type retires (`to` set)?

Also concerns: UC-001 A4, UC-002.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A4, BR-005  

## OQ-025: How is the valid period given: by the Event Owner, or set to the time of the change?

**Element:** UC-001 step 5  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The time of the change. No back-dating or future dating.  

How is the valid period given: by the Event Owner, or set to the time of the change? Can it start in the past or the future?

Also concerns: UC-001 step 5.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 5, BR-005  

## OQ-026: Who decides the topic retention when event types share a topic?

**Element:** UC-001 A3  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Platform Operator sets it. The registry only validates.  

When types share a topic, who decides the topic retention (design §5.4: the maximum any type needs)? Does the registry raise the topic retention?

Also concerns: UC-001 A3.

**Answer:** the max of shared event-types as override but not longer than globally configured max  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A3, BR-010  

## OQ-027: Can the registry entry of a type that has events be deleted or its name reused?

**Element:** UC-001  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No.  

Can the registry entry of a type that has events be deleted or its name reused?

Also concerns: UC-001.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A10, BR-006  

## OQ-028: Are the status events of a registry change (FR-032) part of the delivery status topic?

**Element:** UC-001 step 8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The delivery status topic.  

Are the status events of a registry change (FR-032) part of the delivery status topic? Which topic names them?

Also concerns: UC-001 step 8.

**Answer:** changes to event-type results in a new version. This means the file doesn't have a version, it is updated on change using an optimistic lock.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 7, A7, BR-003  

## OQ-030: Who creates the event identity: the producer (design) or the system?

**Element:** UC-002 step 4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The producer writes it (UUIDv7 or ULID). The system creates one only if the producer sends none.  

Who creates the event identity: the producer (design) or the system? The glossary says the producer writes it. FR-013 and FR-014 give no format.

Also concerns: UC-002 step 4, FR-013, FR-014.

**Answer:** The event-identity is created by service and provided in response to producer. The producer can only pre-determine the correlation-id and properties.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 4, UC-002 step 7, UC-002 BR-001  

## OQ-031: Who writes the publish time: the producer (glossary) or the broker (design: "broker has the final word")?

**Element:** UC-002 step 5  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Producer writes it. Events more than a configured skew in the future are rejected. The skew value is open.  

Who writes the publish time: the producer (glossary) or the broker (design: "broker has the final word")? Is an event with a time far in the future rejected (design §9.3)?

Also concerns: UC-002 step 5, FR-017, C-012.

**Answer:** The publish time is determined by service in combination with pulsar depending on which is the most convenient. The occurred at time is optional and service will assign if not present.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 4, UC-002 step 5, UC-002 BR-002  

## OQ-032: Are subject, producer and schema version required event fields?

**Element:** FR-012  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Optional fields.  

The design envelope has `subject`, `producer` and `schemaVersion`. FR-012 lists neither. Are they required?

Also concerns: UC-002, FR-012.

**Answer:** producer is required. there should not be a field name subject, it may be a property.  
schema version is not an event field. The event-type will hold schema and schema version information.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-012  

## OQ-033: When the registry cannot be read, does the producer use a cached topic (design §12) or stop?

**Element:** UC-002 A2  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Use the cached topic. Stop when there is none.  

When the registry cannot be read, does the producer use a cached topic (design §12) or stop?

Also concerns: UC-002 A2, FR-028.

**Answer:** The registry is read on startup based on configuration. if that fails the service won't start.  
Any change to registry using the API will be applied to memory representation of the  registry.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 Preconditions, UC-002 BR-011  

## OQ-034: Is broker deduplication (producer name and sequence) required?

**Element:** UC-002 A5  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Required in the platform. The index also deduplicates on the event identity (FR-015).  

Is broker deduplication (producer name and sequence) required? FR-013 says a repeat send must not look new, but no row requires deduplication.

Also concerns: UC-002 A5, A7.

**Answer:** There is no de-duplication required. The durable subscription will provide what is needed and it multiple subscribers consume the same subscription they may receive duplicates.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A7, UC-002 BR-010  

## OQ-035: Does a send return after the log confirms storage (synchronous), or may the producer send and forget?

**Element:** UC-002 step 7  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Confirmation after storage.  

Does a send return after the log confirms storage (synchronous), or may the producer send and forget?

Also concerns: UC-002 step 7, NFR-011.

**Answer:** Producer will only receive a response when pulsar acknowledges storage of message.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 7, UC-002 BR-007  

## OQ-036: How long may a producer be held under FR-006 before it gets an error?

**Element:** UC-002 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No limit, only a configured timeout.  

How long may a producer be held under FR-006 before it gets an error?

Also concerns: UC-002 A6.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A6  

## OQ-037: Is produce permission per topic or per event type?

**Element:** UC-002 A8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Per event log (namespace) only.  

An event type that the producer is not allowed to publish. Is permission per topic or per event type? FR-091 says per event log.

Also concerns: UC-002 A8, FR-091.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A8, UC-002 BR-012  

## OQ-038: Who owns and deletes the object storage of large payloads, and what does a Subscriber receive?

**Element:** UC-002 A4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Subscriber receives the reference. Object lifetime is open.  

Large payloads (FR-021): who owns the object storage, who deletes the object, and does a Subscriber receive the reference or the content?

Also concerns: UC-002 A4, UC-003.

**Answer:** There will be no messages allow beyond size limit of pulsar.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A5, UC-002 BR-005  

## OQ-039: Are properties limited in count or size?

**Element:** UC-002 step 3  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No limit beyond the message size.  

Are properties limited in count or size?

Also concerns: UC-002.

**Answer:** The properties will count towards total message size which may result in an error when pulsar won't accept the message  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A5, UC-002 BR-005  

## OQ-040: Through which interface does a Subscriber submit a query (API, message on a request topic)?

**Element:** UC-003 step 1  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Through which interface does a Subscriber submit a query (API, message on a request topic)? Does the system answer at once or by status events only?

Also concerns: UC-003 step 1, UC-004 step 1.

**Answer:** The listener is implemented as a library that will directly interact with pulsar via spring client.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 step 1, UC-004 step 1  

## OQ-041: Who creates and removes the delivery topic of a Subscriber, and who gives the consume permission (FR-076)?

**Element:** UC-003  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Platform Operator provisions it.  

Who creates and removes the delivery topic of a Subscriber, and who gives the consume permission (FR-076)?

Also concerns: UC-003 precondition.

**Answer:** The durable subscription will be created using name provided along with hash determined from criteria.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-006  

## OQ-042: Does one Subscriber run several queries at once on one delivery topic?

**Element:** FR-074  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Several queries; the sequence number restarts for each query. Table 1 needs correcting.  

Does one Subscriber run several queries at once on one delivery topic? Does the sequence number belong to the query (design) or the Subscriber (Table 1: "stream of one subscriber")?

Also concerns: UC-003 step 9, FR-074.

**Answer:** There is only one query by subscriber based on criteria provided along with age that is only applied initially. subsequent use of same subscription continues on next message undelivered  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-112  

## OQ-043: Who may query which topic?

**Element:** FR-099  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The subscriber can provide a topic or multiple event types. The event types must all belong to one topic. If the topic was provided and doesn't exist an error will result. All topics will be derived from the event-types. There is no ad-hoc topic  

Who may query which topic? FR-099 limits delivery to a Subscriber's own queries but sets no rule about which topics a Subscriber may read.

Also concerns: UC-003, UC-004, FR-093, FR-099.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-047  

## OQ-044: Is a query with an age and no criteria valid?

**Element:** UC-003 step 1  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Valid. An age alone selects all events of the topic or types.  

Is a query with an age and no criteria valid? The glossary says a query has "one or more criteria".

Also concerns: UC-003 step 1, FR-046.

**Answer:** The criteria must contain a topic or event-types.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 A5  

## OQ-045: Is the time basis required or does it have a default (design: publish time)?

**Element:** UC-003 step 1  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Default publish time.  

Is the time basis required or does it have a default (design: publish time)?

Also concerns: UC-003 step 1, FR-051.

**Answer:** The subscriber can only provide age as criteria, and it will be applied to publish time.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-004  

## OQ-046: What is the allowed wait for the watermark (FR-066), and the margin of the boundary for clock difference (C-012)?

**Element:** UC-003 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** Wait 10 seconds. Margin 2 seconds. Both are configurable.  

What is the allowed wait for the watermark (FR-066), and the margin of the boundary for clock difference (C-012)?

Also concerns: UC-003 A6, UC-004 A2.

**Withdrawn:** The watermark and the wait for it were removed (FR-065, FR-066 are Rejected).  

## OQ-047: How does a live query end?

**Element:** UC-004 step 10  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Subscriber closes it. No time limit. A backlog alert applies (design §11.4).  

How does a live query end? Subscriber closes it, a time limit, or an idle limit? What happens to a query when the Subscriber never reads?

Also concerns: UC-004 step 10, FR-070.

**Answer:** the subscribe event is synchronous and response is one or more messages depending on request, or a timeout. The subscriber may never return leaving the subscription to be cleaned up later.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 A11, UC-004 A7  

## OQ-048: Who generates the query identity?

**Element:** UC-004 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Subscriber gives it. The same identity resumes.  

Who generates the query identity? Does a repeated submission with the same identity resume the query?

Also concerns: UC-004 A6, FR-071.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-004 BR-003  

## OQ-049: Does a sensitive property appear redacted in the history and raw in the live phase?

**Element:** FR-098  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Withdrawn  

The history reads from the index, the live phase reads from the event log. Does a sensitive property appear redacted in the history and raw in the live phase?

Also concerns: UC-003, UC-004, FR-098.

**Withdrawn:** The event log holds no personal data (OQ-010), and FR-098 is Rejected, so the question no longer applies.  

## OQ-050: Where does the history phase read the payload: index, locator or sidecar?

**Element:** UC-003 step 7  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** Option A (stored in the index, not searched).  

Payload for the history phase: stored in the index (design option A), a locator (B), or a sidecar (C)?

Also concerns: UC-003 step 7, FR-038.

**Withdrawn:** UC-003 reads the history through the subscription, not the index (OQ-076, 2026-12-08).  

## OQ-051: How many delivery attempts before the dead-letter queue, and who reads the queue?

**Element:** UC-003 A8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** N = 5. The query goes on. The Platform Operator reads the queue.  

The number N of delivery attempts before the dead-letter queue, and who reads the queue? Does the query go on after a record fails?

Also concerns: UC-003 A8, UC-004 A4, FR-082.

**Answer:** There is a global max-retry and it can be overridden by the event-type to smaller or larger value  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-011, UC-004 BR-008  

## OQ-052: What are the flush rules for a batch (timer, byte limit)?

**Element:** UC-003 step 8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Flush on count, size or 10 ms.  

The batching flush rule: a short timer (design: 5 to 10 ms) and a byte limit are not in the requirements.

Also concerns: UC-003 step 8, FR-078.

**Answer:** The events are served in the order they were published. If the request is for multiple events then the response will contain all available within a size limit with the max size limit is configured globally and overridden per event-type.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-007  

## OQ-053: Is the gateway push (FR-084, Medium) part of UC-004 or optional?

**Element:** UC-004 step 8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** Optional. A socket drop is not a failed delivery.  

Is the gateway push (FR-084, Medium) part of UC-004 or optional? Which protocol, and does a socket drop count as a failed delivery?

Also concerns: UC-004 step 8.

**Withdrawn:** UC-004 passes the events to a registered function and has no gateway (2026-12-08).  

## OQ-054: Does the history phase of UC-003 need a subscription (FR-061 and FR-062 say each query has one)?

**Element:** FR-061  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** No. A subscription is only for the live phase. UC-003 holds none.  

Does the history phase of UC-003 need a subscription (FR-061 and FR-062 say each query has one)?

Also concerns: UC-003, FR-061.

**Withdrawn:** UC-003 holds a durable subscription for the query (OQ-076, 2026-12-08).  

## OQ-055: How does the system know that the old topic still holds events of a moved type?

**Element:** UC-003  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** The registry versions that cover the window are the signal. It does not check the old topic.  

FR-103 tells the Subscriber about a moved type only when the old topic "still holds events". How does the system know?

Also concerns: UC-003.

**Withdrawn:** The topic move was removed from the requirements, the use cases and the design note (2026-12-08). Topic changes are UC-005.  

## OQ-056: Is a repeat of delivered records acceptable, or do we resume the history at the last sequence number?

**Element:** UC-004 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A repeat is acceptable (at-least-once).  

UC-004 A6 repeats the history phase after a restart in the middle of the history. Is a repeat of delivered records acceptable, or do we resume the history at the last sequence number?

Also concerns: UC-004 A6, FR-071, NFR-013.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-004 BR-010  

## OQ-057: Is the order of the delivery records also the same, and do the status events repeat?

**Element:** NFR-013  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Same events and order. New status events.  

NFR-013 says a repeated query returns the same events. Is the order of the delivery records also the same, and do the status events repeat?

Also concerns: UC-003, NFR-013.

**Answer:** status events will have a uuidv7 and timestamp but a subsequent update may indicate a retry.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-085, NFR-013  

## OQ-058: Is a second instance of the query service allowed for the same query?

**Element:** UC-004 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** One owner per query.  

NFR-012 (60 seconds restart) needs a healthy standby or an orchestrator. Is a second instance of the query service allowed for the same query?

Also concerns: UC-004 A6.

**Answer:** A query is part of durable subscription with name from provided subscriber and hash from criteria.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-004 BR-003  

## OQ-060: Which terms does the glossary need for the gateway, query identity, sequence number, status topic, state topic and object storage?

**Element:** Glossary: Delivery Topic  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Terms are used as written in the catalog. Add them.  

The glossary has no term for the gateway, the query identity, the sequence number, the delivery status topic, the state topic, or Object Storage.

Also concerns: Glossary.

**Answer:** The delivery status topic is same as topic with -status appended. There is no need for object storage.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** Glossary: Status Topic, Glossary: Query Identity, Glossary: Sequence Number, Glossary: Gateway  

## OQ-063: Does an Auditor take part in any use case?

**Element:** Glossary: Auditor  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Not in scope of UC-001 to UC-004.  

The glossary calls the Auditor "the person who examines the log". No use case includes an Auditor.

Also concerns: Glossary, FR-003, FR-004, FR-090.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** Glossary: Auditor  

## OQ-064: Does a topic migration copy the events of the old topic to the new topic?

**Element:** UC-005  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The events stay on the old topic. No copy.  

UC-005 BR-002 leaves the events on the old topic. A copy would break the immutability of the log (FR-003, FR-004) and would change the log position of every event (C-007).

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-005 BR-002  

## OQ-065: How does a query behave when its age reaches a time before the topic migration?

**Element:** UC-005  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The query reads the topic that the registry gives. A query that names the old topic reads the old topic. The system gives no warning.  

UC-003 and the design note no longer say what happens. A query names one topic, so the Subscriber can query the old topic by name. Whether the system warns the Subscriber is open. The earlier error for a moved type (FR-103) was removed.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-005 BR-007  

## OQ-066: Which retention, partitions and policies does a topic that the system creates get?

**Element:** UC-001 step 6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The namespace carries these policies and the Platform Operator sets them. The system sets no policy on a topic. One partition.  

UC-001 creates a missing topic. The log needs infinite retention, no time-to-live, producer hold on a full backlog and no deletion of inactive topics (FR-002, FR-005, FR-006, FR-007). The registry does not carry these settings, and the number of partitions is not given.

**Answer:** There will be globally configured defaults that are applied to topics.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 6, BR-007  

## OQ-067: May the service create topics, when the producer and the service scopes give no right to administer a namespace?

**Element:** FR-095  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The service identity may create a topic in its namespace and nothing more. A change of a policy stays with the Platform Operator.  

FR-091 and FR-092 limit the rights of the producer and the query service. FR-095 reserves a change of the namespace policy to operators. FR-104 lets the system create a topic at start.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-095  

## OQ-068: Does C-016 (no personal data in the event log) still hold for events with a regulated payload, and which retention and deletion apply in the 'regulated' namespace?

**Element:** C-016  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  

C-016 says the event log holds no personal data. FR-106 sends regulated payloads to a separate namespace, and C-017 gives that namespace its own retention and message deletion. The catalog does not say whether that namespace is the event log, whether it may hold personal data, or what the retention is.

**Answer:** There will be global configuration applied to regulated topics.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** C-016, C-017  

## OQ-069: What does a Subscriber receive for an event of a regulated type: the history phase from the index has no payload, and the live phase reads the payload from the log?

**Element:** FR-107  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  

FR-107 removes the payload before the index. UC-003 reads history from the index, and UC-004 reads the live phase from the subscription. The two phases can give a different event for the same event identity.

**Answer:** no history phase will be used. All requests will be served from durable subscriptions  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-107  

## OQ-070: Does the regulated copy component of FR-107 have the same index scope as the sink (FR-094, NFR-016)?

**Element:** FR-094  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The regulated copy component has write permission on its index only, as the sink has.  

FR-094 and NFR-016 name the sink only.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-094, NFR-016  

## OQ-071: Can the regulated-payload indicator of an event type change after the first registration?

**Element:** FR-023  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The indicator is set at the first registration and does not change. A change is a topic migration (UC-005).  

The indicator decides the namespace of the topic. A change moves the type to another namespace, and topic changes are UC-005.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-106  

## OQ-072: Which index and which document identity does the regulated copy component use?

**Element:** FR-107  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The regulated copy component writes to the event index, with the event identity as the document identity and no payload field.  

FR-015 uses the event identity as the document identity for the sink.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-107  

## OQ-073: May the Event Owner name a topic with its namespace when the indicator 'regulated-payload' is set?

**Element:** UC-001 step 2  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Event Owner names a topic without a namespace. The system gives the namespace from the indicator.  

FR-106 says the system creates the topic in the 'regulated' namespace. A topic name that carries another namespace would contradict the indicator.

**Answer:** The system applies the namespace to the topic as needed.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 2, BR-009  

## OQ-074: Which values does the mode of a query take?

**Element:** Entity: QUERY_STATE.mode  
**Raised by:** /entity-model, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** HISTORY and HISTORY_AND_LIVE. The requirements name no mode, and the design note names SNAPSHOT and SNAPSHOT_AND_LIVE.  

See also OQ-004 on the split between UC-003 and UC-004.

**Withdrawn:** The entity model no longer holds QUERY_STATE (2026-12-08).  

## OQ-075: Which kinds of status event exist?

**Element:** Entity: STATUS_EVENT.phase  
**Raised by:** /entity-model, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  
**Assumed:** ACCEPTED, HISTORY_STARTED, HISTORY_PROGRESS, HISTORY_COMPLETED, LIVE_STARTED, DELIVERY_FAILED, QUERY_CLOSED, QUERY_FAILED, REGISTRY_CHANGED, TOPIC_CREATED. FR-085 and FR-086 list the moments but not the names, and the design note uses other names.  

The set follows UC-001, UC-003 and UC-004 and the glossary terms History Phase and Live Phase.

**Withdrawn:** The entity model no longer holds STATUS_EVENT. Delivery status is EVENT_DELIVERY (2026-12-08).  

## OQ-076: Do queries run as durable subscriptions that the subscriber applies, in place of the index, the history phase and the delivery topics?

**Element:** UC-003  
**Raised by:** /entity-model, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  

The entity model now holds the event type, the event and the event delivery only. It holds no query, delivery record, state topic or index document. A query is a durable subscription, and the subscriber applies the criteria that the subscription cannot apply. The index stays in Elasticsearch (2026-12-08), and event delivery is a log of event status. Open: do the history phase, the delivery topic with its delivery records (FR-060 to FR-068, FR-073 to FR-077) and UC-003 and UC-004 stay as written? UC-003 and UC-004 still publish status events for the query, which FR-085 to FR-088 no longer ask for.

**Answered by:** Corneil du Plessis, 2026-12-08  

**Answer:** The criteria provided to subscribe is used to create a durable subscription and if any criteria cannot be applied to the subscription using entityfilter then it is applied when the message is retrieved and those passing the filter is handed over to consumer.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 step 4, UC-003 step 6, UC-003 BR-006, UC-004 step 3  

## OQ-077: Which statuses does a delivery have, and what is the discard API?

**Element:** Entity: EVENT_DELIVERY.status  
**Raised by:** /entity-model, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED. IGNORED and DISCARDED follow the request. FAILED and DEAD_LETTERED follow FR-081 to FR-083.  

No requirement or use case describes the API through which a subscriber discards a message.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** Entity: EVENT_DELIVERY.status  

## OQ-079: How does the watermark reach the boundary on a quiet topic without heartbeat events?

**Element:** FR-065  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  

FR-042 (heartbeat events) is Rejected (OQ-003). The watermark is the minimum publish time that the index holds over the partitions (FR-043). The live phase starts only when the watermark reaches the boundary (FR-065). On a topic with no new events, the watermark does not move. Every query on a quiet topic would then fail with the retryable error of FR-066. Readings: (a) the watermark is the time of the last event that the sink acknowledged for each partition, and a partition with no backlog counts as current; (b) the query waits for the sink to report no backlog up to the boundary; (c) the system sets the boundary to the watermark and the subscription starts there.

**Answer:** there is no need for heartbeat events. Stale subscriptions will be identified separately and deleted.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-065, FR-066  

## OQ-080: Do the history requirements that assume the index still hold when UC-003 reads the history through the subscription?

**Element:** NFR-005  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

UC-003 now reads the history through a durable subscription (OQ-076). NFR-001 (history query within 1 second over 30 minutes), NFR-005 (documents read within 10 times the events returned) and FR-064 describe an index read. The index holds the events for audit and for the event deliveries (FR-035, FR-090) only.

**Answer:** There is no need to query Elasticsearch in UC-003 or UC-004 to determine any event state.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** C-018, NFR-005  

## OQ-081: How does a query on the occurred time start the subscription at the start of the window?

**Element:** UC-003 step 4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The subscription is positioned by publish time for both time bases, and the age on the occurred time is checked on retrieval. An event published before the window with an occurred time inside it is not found.  

A subscription can be positioned by publish time only. FR-051 lets the Subscriber choose the occurred time.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-004  

## OQ-082: Does the system buffer the retrieved window to sort it by publish time and event identity?

**Element:** UC-003 step 8  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system sorts the retrieved events of the window before it writes the delivery records (FR-056). A partitioned topic returns the events in partition order only.  

A large window then needs a bound on the buffer.

**Answer:** No the order is determined by the durable subscription  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-005, UC-004 BR-005  

## OQ-083: Does the registered function run inside the service or in the application of the Subscriber?

**Element:** UC-004 step 7  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The function is registered with the service and runs in the service, like a handler that a Spring listener uses.  

FR-093 gives a Subscriber no consume permission on the event log. FR-076 gives it consume permission on its own delivery topic only. Suppose the function runs in the application of the Subscriber and uses the Pulsar client directly. The application then consumes the topic itself, and these requirements do not hold.

**Answer:** The registered function and the library code runs in a different service.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-004 step 7, UC-004 step 8  

## OQ-084: Do the delivery topic and the gateway apply to the listener?

**Element:** FR-073  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. UC-004 passes the events to the registered function. FR-073 to FR-077 and FR-084 (own delivery topic, record fields, push) apply to UC-003 only.  

The registered function receives events and not delivery records, so the delivery identity and the sequence number of FR-074 do not apply to it.

**Answer:** The outcome of deliveries by the listener will be published to a shared status topic for all listeners that will be replicated to Elasticsearch  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-073, FR-087  

## OQ-085: Does the event carry its topic?

**Element:** FR-018  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. The index document has a `topic` field, as FR-018 says, although the attributes of EVENT in the entity model do not list it.  

The attributes of EVENT in the entity model have no topic. FR-018 asks the producer to write the topic into the event so that the index holds the topic of every event.

**Answer:** The event-type carries the topic. The event has no topic  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-018  

## OQ-086: How long do the status topics keep their messages?

**Element:** FR-087  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The status topics keep their messages as long as the event log, and the index of event deliveries can be rebuilt from them.  

FR-002 to FR-005 apply to the event log. No requirement sets the retention of the `<topic>-status` topics.

**Answer:** The status topics will be configured so that the messages are deleted after confirmed replication to Elasticsearch.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** FR-113  

## OQ-087: How long must a subscription be idle before it is stale?

**Element:** UC-006 BR-001  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The stale period is a configured value, with no number set, and the Platform Operator selects the subscriptions to delete.  

No requirement gives the stale period or says who detects and deletes stale subscriptions (OQ-079 says only that they are identified separately). A UC-004 query that is quiet for a long time has an idle subscription that is not stale. Readings: (a) the Platform Operator deletes by hand; (b) the system deletes automatically after the stale period; (c) the Subscriber names an expiry when it registers the query.

**Answer:** The stale period is a globally configured value that can be overridden by the event-type.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-006 BR-001, UC-006 BR-006  

## OQ-088: Which requirement covers the stale subscription and the retention of the regulated namespace?

**Element:** UC-006  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** FR-070 and C-017 are the closest. No functional requirement covers detecting a stale subscription or setting retention and message deletion of the 'regulated' namespace.  

`/requirements` needs to add them. UC-006 links only the requirements that exist.

**Answer:** create FRs for the regulated namespace stale and retention periods  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-006 Requirements (FR-114 to FR-117)  

## OQ-089: Does UC-006 hold two user goals?

**Element:** UC-006  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** One use case. Subscriptions and retention are both housekeeping that the Platform Operator does in one sitting.  

The stale subscriptions (steps 1 to 5) and the retention (steps 6 to 9) share only the actor. If the diagram splits them, UC-006 keeps the subscriptions and a new use case takes the retention.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-006 Overview  

## OQ-090: Does the Event Owner take part in a topic migration?

**Element:** UC-005  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The Platform Operator is the only actor of UC-005 and requests the migration. The Event Owner owns the registry entry (UC-001) but is not an actor here.  

An Event Owner may have to approve a migration of its event type, or be told of it.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-005  

## OQ-101: Which retention does an event type get that sets no override?

**Element:** UC-001 step 4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The global maximum of the namespace of its topic. On a shared topic such a type counts with the global maximum, so the topic gets the global maximum.  

The answers say that an event type can override with a smaller value. They say that a shared topic takes the largest override. They do not say what a type without an override gets.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 4, UC-001 BR-002  

## OQ-102: Does a rejected event type in the startup file stop the start?

**Element:** UC-001 A12  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. The system does not start and its fingerprint is not recorded, so that a corrected file is applied at the next start.  

A startup file may hold an event type that step 2 to 4 reject, for example a retention above the global maximum.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A13  

## OQ-103: Does the event type of the startup file need the confirmation of a change or of a shared topic?

**Element:** UC-001 A12  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The startup file counts as the confirmation, because no Event Owner is present at start.  

A1 and A3 ask the Event Owner to confirm a change and a shared topic, which a start from a file cannot do.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A12  

## OQ-120: Which event fields are required on publish?

**Element:** UC-002 step 3  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The event type, the producer and the correlation identity are required. A missing required field rejects the event (A2).  

OQ-032 makes the producer required. The correlation identity is the message key (FR-020), so the specification treats it as required too.

Also concerns: UC-002 BR-008, FR-012, FR-020.

**Answer:** correlation id is not required the message id is produced by the service  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 1, UC-002 A2, UC-002 BR-008  

## OQ-121: Which property names are reserved?

**Element:** UC-002 A4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A property must not have the name of an event field (event identity, event type, producer, correlation identity, occurred time, publish time).  

The list of reserved names is not given.

Also concerns: UC-002 BR-009.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 BR-009  

## OQ-122: How long may the service hold a producer when the event log is full?

**Element:** UC-002 A6  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The hold time is a configured value with no default in the specification. After it passes, the service rejects the event with an error.  

OQ-036 confirms a configured timeout but names no value.

Also concerns: UC-002 BR-007, FR-006.

**Answer:** A globally configuration value will determine the hold time before rejecting with error  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 A6, UC-002 BR-007  

## OQ-140: What happens to a target topic that the system created when the change then fails?

**Element:** UC-005 step 4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The topic stays and a later request for the same target topic reuses it. The system deletes no topic.  

UC-001 BR-007 says the system never deletes an existing topic. A failure at step 6 or later leaves the topic created at step 4.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-005 BR-005  

## OQ-141: Does a failed status event undo a topic migration?

**Element:** UC-005 step 7  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The change is already in force at step 7. The system tells Platform Operator that the status event was not published.  

Undoing the change would move producers back after they have started to use the target topic.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-005 BR-006, UC-005 A7  

## OQ-150: Which stale period applies to a subscription whose query names several event types?

**Element:** UC-006 BR-006  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The longest of the stale periods of the event types applies, so that no subscription is deleted earlier than one of its event types allows.  

FR-114 lets an event type override the global stale period, but a query can name several event types.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-006 BR-006  

## OQ-151: Does an event type override apply to the regulated namespace?

**Element:** UC-006 BR-006  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The global stale period of the 'regulated' namespace (FR-117) applies to its topics, and an event type override does not.  

FR-114 allows an override per event type and FR-117 gives one global value to the regulated topics. The answers do not say which one wins.

**Answer:** event-type overrides for configuration applies to regulated namespaces the same as unregulated.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-006 BR-006, UC-006 BR-004  

## OQ-160: Through which interface does an Auditor examine the index?

**Element:** UC-007 step 1  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The Auditor queries the index directly with a read-only user, and no interface of the service is needed.  

No requirement names the interface. NFR-016 covers the user of the sink only.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-007 BR-006  

## OQ-161: May an Auditor see the payload of an event that is not regulated?

**Element:** UC-007 step 4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. The index keeps the payload without indexing it (FR-038), and the Auditor sees it for an event type without the indicator.  

FR-038 keeps the payload for storage cost and says nothing about who may read it.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-007 BR-004  

## OQ-162: How does the system change over to a rebuilt index?

**Element:** UC-008 step 7  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system changes over when the new index holds every event up to the start of the rebuild and then continues the copy into it.  

FR-041 asks for a rebuild without a stop of the log but gives no rule for the change-over.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-008 step 7  

## OQ-163: How long may the copy make no progress before the system raises an alert?

**Element:** UC-008 A5  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The 2 minutes of NFR-020.  

NFR-020 gives 2 minutes for a sink that stops or whose subscription does not move.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-008 A5  

## OQ-164: How does the library of UC-004 read the subscription when a Subscriber has no consume permission on the event log?

**Element:** FR-093  
**Raised by:** /stack, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library of the Subscriber runs in the service of the Subscriber. It attaches to its own durable subscription with the Pulsar client. The Subscriber has consume permission on that subscription only, and not on the log.  

FR-093 gives a Subscriber no consume permission on the event log so that no Subscriber bypasses the query service. FR-084 says the library receives pushed messages through the Pulsar client. The two meet only if the permission is limited to the subscription, or if the query service stays between the library and the log.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** FR-093, UC-003 BR-009, UC-004 BR-014

## OQ-165: What are the operations of the REST interface for acknowledge, discard and fail?

**Element:** UC-003 step 9  
**Raised by:** /stack, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** UC-003 has operations to subscribe and receive, to acknowledge, to discard and to fail events, each identified by the event identity and the subscription. The base path and the error format (RFC 9457) are decided at implementation.  

The use case says that the Subscriber confirms (step 9) and discards (A9). The stack file names acknowledge, discard and fail as REST operations. The use case does not name "fail" as an operation of the Subscriber.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** UC-003 step 9, UC-003 A9, UC-003 A12, UC-003 BR-012

## OQ-166: Can the index of event deliveries be rebuilt after the status topics are cleaned up?

**Element:** FR-113  
**Raised by:** /stack, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. After the cleanup, the index of event deliveries is the only record. The system backs it up with the index and does not rebuild it from the status topics.  

FR-113 deletes the messages of a status topic after the copy is confirmed. A rebuild of the index (UC-008) then rebuilds the events from the log and has no source for the event deliveries.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08      
**Resolved in:** FR-113, UC-008 step 4, UC-008 BR-007

## OQ-167: Who may change or retire an event type that another owner registered?

**Element:** UC-001 BR-014  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** For now any identified Event Owner may register, change, retire and read any event type, and the service checks no ownership. The identity is accepted without verification.  

The caller names itself as an owner and the service accepts it. FR-096 asks for an authenticated client, so the unverified identity is interim. Whether an owner is limited to its own event types, and how the identity is verified later, is not specified.

**Answer:** An existing owner may transfer ownership by setting the ownership to a new value. Changes may only be made by the existing owner.  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** UC-001 step 2, UC-001 A18, UC-001 BR-014

## OQ-168: Does "disable" an event type mean the retirement of UC-001 A4?

**Element:** UC-001 A4  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Disable means retire (A4): the entry gets an end of its valid period, stays readable, and its name is never reused. There is no separate state that can be enabled again.  

Readings: (a) disable is retirement; (b) disable is a reversible state that a later change can lift. BR-006 forbids the reuse of the name of a retired event type.

**Answer:** By removing the valid period the event type becomes enabled again  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** UC-001 A10, UC-001 BR-006

## OQ-169: Will the service serve the examination of events and deliveries later?

**Element:** UC-007 BR-006  
**Raised by:** /use-case-spec, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The Auditor queries the index directly. The use case is not part of the service layers until a requirement asks for an interface.  

The instruction says the queries are performed directly on the index "initially". A later interface of the service would change the steps, the permission check and the criteria that the system can enforce.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-007 BR-006  

## OQ-170: When do two event type prefixes overlap?

**Element:** FR-122  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Two prefixes overlap when they are equal, or when one is the other followed by a dot and more words, such as `order` and `order.payment`. Prefixes such as `order` and `orders` do not overlap. An event type whose name has no dot has no prefix and no ownership check.  

Readings: (a) overlap on whole words, as assumed; (b) overlap on any shared leading characters; (c) overlap only when the prefixes are equal. The owner is optional in UC-001, so an event type without an owner has no owner to compare.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** FR-122, Glossary: Event Type Prefix  

## OQ-171: Do the existing event type names without a dot stay valid?

**Element:** FR-121  
**Raised by:** /requirements, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A name of one word with no dot is valid and has no prefix. The glossary example OrderPlaced stays valid.  

FR-121 says "a series of words that dots separate". A series of one word fits it. The registry files and the default topic rule (UC-001 BR-004, where the event type name is the topic) can need a decision.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08    
**Resolved in:** FR-121, Glossary: Event Type Prefix  

## OQ-172: Does the retention override of an event type apply to the event log namespace?

**Element:** UC-001 BR-007  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

BR-007 says the event log keeps events for the globally configured period. BR-002 and step 4 let an event type set a smaller retention. UC-006 BR-002 says the event log has unlimited retention and the system never deletes its messages. The rules do not agree on whether an override applies to the event log namespace.

**Answer:** There is always a configured max retention period and no unlimited event-log  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 BR-007  

## OQ-173: Does the retirement of an event type check that Event Owner is the owner?

**Element:** UC-001 A4  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

BR-014 says only the owner retires an event type. A18 triggers at step 2, and the retirement flow skips step 2. No check of the owner happens for a retirement.

**Answer:** any changes to event-type can only made if requesting owner is the same as the current owner.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A4, UC-001 A18, UC-001 BR-014  

## OQ-174: Does a submission carry the version that it is based on?

**Element:** UC-001 step 1  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The service will load and use the latest version when applying changes. When two events happen to interleave one will still fail as a result of optimistic locking  

Step 7 and A7 compare with the version of the submission. Step 1 does not list a base version. A new registration has no base version, and the use case does not say what the check does then.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 2, UC-001 step 7, UC-001 A7, UC-001 BR-003  

## OQ-175: What happens when the status event cannot be published after the registry write?

**Element:** UC-001 step 8  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 8 has no alternative flow for a failed status event. UC-005 handles this case in A7 and BR-006.

**Answer:** The status write and registry update will occur in one transaction and rollback on failure  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 step 8, UC-001 A19, UC-001 BR-017  

## OQ-176: Can a registry entry have no owner?

**Element:** UC-001 BR-014  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 1 and BR-014 give each entry an owner by default. The entity model keeps the owner optional. BR-015 covers an event type without an owner. The use case does not say if such an entry can exist.

**Answer:** No  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-001 A13, UC-001 BR-014, UC-001 BR-015  

## OQ-177: Does produce permission apply to a topic or to a namespace?

**Element:** UC-002 BR-012  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

The glossary defines the event log as one Pulsar topic. BR-012, step 1 and A8 say the permission applies to the event log (the namespace). A topic and a namespace are different scopes.

**Answer:** Produce permission is implied for the owner at the moment.  
Only owner can produce messages.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 1, UC-002 step 2, UC-002 A8, UC-002 A9, UC-002 BR-012  

## OQ-178: Does the system record the event type version on the event?

**Element:** UC-002 step 4  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

FR-012 says an event carries an event type and a version. No step or rule says that the system records the version. BR-008 says only that the event type holds the schema version.

**Answer:** Yes  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-002 step 4, UC-002 BR-008  

## OQ-179: After what time does the system treat an unconfirmed event as failed?

**Element:** UC-003 A8  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

A8 has no confirmation time limit. A test cannot tell when the system treats an event as not confirmed.

**Answer:** A globally configured acknowledgement timeout which can be overridden by event-type  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 A8, UC-003 BR-013  

## OQ-180: What does the system do when the broker fails at retrieval or at acknowledgement?

**Element:** UC-003 step 5  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A retrieval failure will be retried within the timeout period and then a failure will be reported.
An acknowledgement failure will be reported as failure after globally configured number of retries.  

Only subscription creation (A10) has an error flow. No flow covers a broker failure at step 5 or step 10. BR-003 requires that an error never looks like an empty answer.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 A13, UC-003 A14, UC-003 BR-014  

## OQ-181: What does the system return for an operation on an event that it did not give to the Subscriber?

**Element:** UC-003 BR-012  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

BR-012 rejects such an operation. No alternative flow at step 9 or step 10 says what the system returns.

**Answer:** If the event is filtered then the system will continue to process / wait for next event until timeout.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-012  

## OQ-182: What is the unit of the size limit of an answer?

**Element:** UC-003 BR-007  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A globally configured size limit of 5MB with at least one event per answer  

BR-007 gives a size limit with no unit (events or bytes). Step 1 has a separate number of events wanted. A test cannot check the size limit.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 BR-007  

## OQ-183: Which other faults of a request does the system reject?

**Element:** UC-003 A5  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A missing subscriber name is a fault.
Negative number of events is a fault.
A very large number of events will have no meaning because the size limit governs the maximum.
A very large timeout will fail when the HTTP timeout occurs.  

A5 covers the topic, the event types and the criteria. No flow covers a missing subscriber name, an invalid number of events wanted, or a missing or excessive time limit.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 A5, UC-003 BR-016  

## OQ-184: Can one subscriber name have several subscriptions?

**Element:** UC-003 A6  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

A6 keeps the earlier subscriptions of a subscriber name when the criteria change. FR-112 says one query for each Subscriber, and BR-004 says a later use continues the same query. Confirm that several subscriptions for one subscriber name are intended.

**Answer:** the subscriber name along with a unique hash of the criteria excluding the age is used to create a subscription. The age of the first use will determine the starting point. The derived subscription name is part of the response so that it can be used to close/cancel the subscription and used in acknowledge, fail, discard.  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-003 step 4, UC-003 step 8, UC-003 step 9, UC-003 A15, UC-003 BR-006  

## OQ-185: How does the dead-letter case agree with the postconditions?

**Element:** UC-004 A3  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

A3 step 4 acknowledges a dead-lettered message that the function did not confirm. Failure postcondition 2 says an unconfirmed message is not acknowledged. Success postcondition 1 says the function received each matching event at least once, which is false for a dead-lettered event.

**Answer:** Messages that fail delivery or timeout are retried and upon reaching globally configured max-retries or event-type overridden max-retries the message is dead-lettered.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 A3, UC-004 BR-015  

## OQ-186: Does the grouping by event type change the order of the events?

**Element:** UC-004 step 7  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 7 groups events by event type. BR-005 says the function gets the events in the order of the subscription and the system does not sort them. A grouping across event types changes the order. UC-003 BR-005 and BR-007 have the same pair.

**Answer:** No  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 step 7, UC-004 BR-005  

## OQ-187: Is Platform Operator a secondary actor of UC-004?

**Element:** UC-004 A7  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Platform Operator acts in A7 step 2, but the use case has no Secondary Actors line.

**Answer:** A foreign service is the actor  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 A7  

## OQ-188: Which failures of retrieval, acknowledgement and permission does UC-004 handle?

**Element:** UC-004 step 4  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Only subscription creation (A2) has an error flow. Steps 3, 4, 6 and 9 can fail. A Subscriber without permission on its subscription (BR-014) has no flow. The system can fail to create an event delivery.

**Answer:** If the handler function throws an exception it is a failure and is retried. If the handler returns true it is an acknowledgement and if the handler returns false it is a a discard. The listener will invoke the handler function and control the message state.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 step 8, UC-004 A3, UC-004 A4, UC-004 BR-015  

## OQ-189: Do the rules that repeat UC-003 need a reference?

**Element:** UC-004 BR-005  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** identical rules should have the same numbers  

BR-005, BR-007, BR-010 and BR-011 repeat UC-003 BR-005, BR-007, BR-008, BR-009 and BR-010 in other words. A reference to the UC-003 rule would keep them equal. BR-006 and BR-012 already refer to UC-003.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 BR-005, UC-004 BR-007, UC-004 BR-010, UC-004 BR-011  

## OQ-190: Is the retention of the target topic fixed, or does it grow to the retention of the event type?

**Element:** UC-005 step 3  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 3 compares the retention with the retention of the target topic. UC-001 BR-002 caps retention at the global maximum. UC-001 BR-010 says a shared topic keeps the largest retention of its event types. Step 3 and A3 need one reading.

**Answer:** The system will create or update the topic depending on the max retention of all event-types that reference the topic. If none are provided the default is used  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 3, UC-005 step 4, UC-005 BR-004  

## OQ-191: Who owns the new version, and does UC-001 BR-014 apply to a migration?

**Element:** UC-005 step 6  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

UC-001 BR-014 says only the owner of an event type changes it. UC-005 writes a new version with no owner. OQ-090 says Event Owner is not an actor. The use case does not say who owns the new version.

**Answer:** If an owner invokes update with new owner name then the new owner is only one that can update thereafter. An event-type will always have an owner.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 6, UC-005 BR-010  

## OQ-192: What happens when another change was written during the migration?

**Element:** UC-005 step 6  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The change will be performed with an optimistic lock on all relevant event-types. A change at the same time will fail. 
A change afterwards needs the same owner as read after lock.  

UC-001 BR-003 writes a version only when no other change was written since the version of the change. UC-005 has no alternative flow for a concurrent change.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 6, UC-005 A3, UC-005 BR-009  

## OQ-193: Can a retired event type migrate?

**Element:** UC-005 step 2  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

A retired event type has a registry entry but no current entry (UC-001 A10, BR-006). UC-005 does not say if it can migrate.

**Answer:** Yes  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 2, UC-005 A1, UC-005 BR-008  

## OQ-194: Does the system reject a target topic in the wrong namespace?

**Element:** UC-005 step 1  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

An event type with the indicator 'regulated-payload' keeps its topic in the 'regulated' namespace (UC-001 BR-009). No step or flow rejects a target topic in the wrong namespace. The 'regulated' namespace has its own global maximum.

**Answer:** When a topic name is provided in an event-type, the namespace is derived from the regulated-payload indicator. Thus all event-type types for the same topic must have the same regulated-payload flag.  
When a subscription request provides a topic it is checked against event-types that use it to determine the regulated namespace or normal namespace.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 2, UC-005 A8, UC-005 BR-010  

## OQ-195: Which rules check a new global value, and what happens when the check fails?

**Element:** UC-006 step 9  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** When pulsar refuses the value an error is reported  

Step 9 checks the new value against the rules of the namespace. The rules are not named. No flow handles a rejected value, for example a value below the retention of an event type, or a value that Pulsar refuses.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 9, UC-006 A7  

## OQ-196: What happens when the deletion of a subscription fails?

**Element:** UC-006 step 5  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

No flow covers a failed deletion or a partial failure for several selected subscriptions. The success postcondition has no failure path.

**Answer:** An error will be reported in logs and next subscription tried.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 5, UC-006 A8  

## OQ-197: Does the system delete the valid subscriptions when the operator selects several and some are not valid?

**Element:** UC-006 A2  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

A2 and A3 continue at step 6. The use case does not say if the check is for each subscription or for the whole selection, or if the system still deletes the valid ones.

**Answer:** The system will skip the invalid ones.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 4, UC-006 A2, UC-006 A3  

## OQ-198: Who changes the event type overrides: Platform Operator or Event Owner?

**Element:** UC-006 step 8  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 8 and BR-004 let Platform Operator change an event type override. UC-001 BR-012 gives the overrides to Event Owner through the registry. The actor, the owner use case and the permission are unclear.

**Answer:** Both are allowed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 9, UC-006 BR-004  

## OQ-199: Where does the record of a deletion or a change live?

**Element:** UC-006 BR-005  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

BR-005 requires a record with the operator identity and the time. The entity model has no entity for this record.

**Answer:** the changes are sent to Elasticsearch as event-subscription changes  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 BR-005  

## OQ-200: Who controls the criteria that the Auditor uses on the index?

**Element:** UC-007 BR-003  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

BR-003 says the index does not stop a query outside the criteria of step 1, and the Auditor keeps to them. Nothing enforces this. Say who owns the control (for example a read-only index role or a restricted alias), or say that it is a convention only.

**Answer:** The audit provides criteria for searching  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 BR-003  

## OQ-201: Which actor checks the permission of the Auditor?

**Element:** UC-007 step 2  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 2 and A1 have the system check the permission and refuse the query. BR-006 says the service serves no query. The index enforces the permission. The refusal is not testable inside the service.

**Answer:** Elasticsearch does  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 step 2, UC-007 A1, UC-007 BR-007  

## OQ-202: What do implementation and test mean for a use case outside the service layers?

**Element:** UC-007 BR-006  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** This is an async task the is a method on a service named for the use-case  

BR-006 says the use case is not part of the service layers. The construction skills need a layer. Say what the work is, for example the configuration of the index role, the alias and the mapping.

**Answer:** a query to configured Elastichsearch. The event index status will report the url to Elasticsearch along with the list of topics and then latest time from event published to `ingested_at`  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 BR-006  

## OQ-203: How do the regulated payload and the freshness of the index show in UC-007?

**Element:** UC-007 step 4  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 4 shows the payload when the event type is not regulated. The index holds no regulated payload (BR-004), so this is a property of the data. NFR-003 is linked, but no step or flow cites the 5-second figure, and A3 says only a moment ago.

**Answer:** The regulated payload is only available in the pulsar event log. It cannot be queried by user. The replication status will be the same as the replication status of unregulated payload messages.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 BR-004  

## OQ-204: Does the regulated copy write into the same new index?

**Element:** UC-008 step 3  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  

Step 3 creates one new index. BR-003 and FR-094 say each copy component writes to its own indexes only. The use case does not say if the regulated copy uses a second index.
**Withdrawn:** UC-008 no longer rebuilds an index. The system copies each topic with a sink and does not rebuild from the log (2026-12-09).  

## OQ-205: How does the rebuild keep event deliveries consistent while the current index changes?

**Element:** UC-008 step 4  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  

Step 4 copies the event deliveries that the current index holds while it changes. The use case does not say how a delivery that changes after its copy reaches the new index. No flow covers a lost current index, and BR-007 relies on a backup that no flow restores.
**Withdrawn:** UC-008 no longer rebuilds an index. The system copies each topic with a sink and does not rebuild from the log (2026-12-09).  

## OQ-206: What state has the rebuild after the copy makes no progress?

**Element:** UC-008 A5  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Withdrawn  

A5 ends the use case. It does not say if the rebuild stops or stays running. If it stays running, A6 blocks every new rebuild. No flow cancels or restarts the rebuild.
**Withdrawn:** UC-008 no longer rebuilds an index. The system copies each topic with a sink and does not rebuild from the log (2026-12-09).  

## OQ-207: How does the new index catch up and when does the system retire the old index?

**Element:** UC-008 step 7  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

After the switch the copy continues. The use case does not say how the new index reaches the head of the log, or when the old index goes.

**Answer:** The event index is the replicated messages to Elasticsearch. The management of data in Elasticsearch is outside the scope.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-007  

## OQ-208: Is the status topic cleanup part of the rebuild?

**Element:** UC-008 step 8  
**Raised by:** /spec-review, 2026-12-08  
**Blocking:** No  
**Status:** Resolved  

Step 8 puts the cleanup of the status topics into the rebuild. UC-006 BR-003 and BR-005 treat the cleanup as a continuous task. Say if it is a step of each rebuild or a separate flow.

**Answer:** we are not concerned with any rebuild at this time  
**Answered by:** Corneil du Plessis, 2026-12-08  
**Resolved in:** UC-008 BR-005, UC-008 BR-007  

## OQ-209: Which namespace and which retention has the regulated replication topic?

**Element:** FR-107  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system has one regulated replication topic. It lies in the 'regulated' namespace and takes the global retention and message deletion of that namespace (FR-116). The sink of the topic copies each message to the event index.  

FR-107 says that the regulated topic listener writes a copy without payload to the regulated replication topic. The requirements do not say if there is one topic or one topic for each regulated topic. They do not say in which namespace the topic lies, or how long it keeps a message.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-107, Glossary: Regulated Replication Topic  

## OQ-210: Does FR-123 give one sink for each topic, or can one sink serve several topics?

**Element:** FR-123  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system configures the copy of each topic and each status topic automatically. The number of sinks is a design choice, if each topic is copied and the index users keep the permissions of NFR-016.  

NFR-007 gives 5,000 event topics and 5,000 status topics in one namespace. One sink for each topic gives 10,000 sinks. One sink for a group of topics gives fewer, but it shares the fate of its topics when the index refuses a document (FR-040).

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-123  

## OQ-211: Which change of an event type gives which change type of the audit trail?

**Element:** FR-124  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** CREATE is the first registration of an event type. UPDATE is a change that writes a new version (UC-001). MIGRATE is a topic migration (UC-005). DISABLE is the retirement of an event type. ENABLE is the enabling of a retired event type. A registration by file (A12) gives CREATE or UPDATE in the same way.  

UC-001 uses the words register, change, retire and enable again. The requirement uses CREATE, UPDATE, MIGRATE, DISABLE and ENABLE. The use cases do not say how they match.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-124  

## OQ-212: Which event gives which change type of the subscription audit trail?

**Element:** FR-125  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** CREATE is the first creation of a subscription for a query. RE-ESTABLISH is the creation of a new subscription for the same query after the system deleted the old one (UC-006 A4). TIMEOUT is the deletion of a stale subscription by the system (FR-115). DELETE is the deletion of a subscription by Platform Operator (UC-006 step 5).  

UC-003, UC-004 and UC-006 do not name these changes. UC-006 does not say if the system deletes a stale subscription by itself or only when the Platform Operator selects it.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-125  

## OQ-213: How does the system send the audit records to Elasticsearch?

**Element:** C-003  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system publishes each record to one audit topic for each kind of change, in the event log namespace. A sink, which the system configures at start, copies each audit topic to its index (FR-123).  

C-003 requires the Pulsar IO sink for the copy of the topics. FR-124 and FR-125 only say that the system sends the records to Elasticsearch. The retention of an audit topic and the owner of the record of a regulated event type are not stated.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** C-003, FR-123, Glossary: Audit Topic  

## OQ-214: Does a migration by Platform Operator need the consent of the owner of the event type?

**Element:** UC-005 BR-010  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. Platform Operator is the only actor of a migration (OQ-090). The new version keeps the owner of the event type, and the check of the owner in UC-001 BR-014 does not apply to a migration.  

UC-001 BR-014 says that only the owner changes an event type. UC-005 has no Event Owner as actor.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 BR-010  

## OQ-215: Does a migrated retired event type stay retired?

**Element:** UC-005 BR-008  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. The new version has the new topic and stays retired. Its valid period starts and ends at the time of the change. Only the owner enables it again (UC-001 A10).  

OQ-193 says that a retired event type can migrate. It does not say if the migration enables the event type.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 BR-008  

## OQ-216: Which retention applies to the target topic when no event type sets one?

**Element:** UC-005 step 3  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The rule of UC-001 BR-010 applies: an event type that sets no value counts as the global maximum.  

The answer to OQ-190 says that the system uses the default when no event type gives a retention. UC-001 distinguishes the global default for a created topic from the global maximum, and BR-010 counts a missing value as the global maximum.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-005 step 3, UC-005 BR-004  

## OQ-217: Which rules cover a failure of retrieval, acknowledgement or permission in UC-004?

**Element:** UC-004 BR-016  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A failure of retrieval or acknowledgement follows UC-003 BR-014, with the retries before an error. A Subscriber without permission on its subscription cannot register the listener, and the system rejects the registration.  

The answer to OQ-188 gives the result of the registered function. It does not say what the system does when the broker fails at retrieval or at acknowledgement, or when the Subscriber has no permission on its subscription.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 A8, UC-004 A9, UC-004 BR-016  

## OQ-218: Does a change of an event type override by Platform Operator need the owner and an audit record?

**Element:** UC-006 BR-004  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The answer to OQ-198 lets Event Owner and Platform Operator change the overrides. UC-001 BR-014 says that only the owner changes an event type, and OQ-173 says that any change needs the owner.

**Answer:** Platform Operator needs no check of the owner, as in a topic migration (OQ-214). The change writes a new version of the event type subject to an optimistic lock and sends the audit record with the change type UPDATE.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 9, UC-006 A9, UC-006 BR-004  

## OQ-219: Where does the record of a change of a global value of the regulated namespace live?

**Element:** UC-006 BR-005  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system sends the record to Elasticsearch like the other audit records. The requirements define no index and no audit record for a change of a global value, so the system keeps the record in the log of the system until an index exists.  

The answer to OQ-199 says that the changes go to Elasticsearch as subscription changes. That fits a deletion of a subscription. It does not fit a change of the retention, the message deletion or the stale period of the 'regulated' namespace.

**Answer:** there is not specific record as those namespaces are provided to application as global configuration when the namespaces are configured in Pulsar.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 9, UC-006 BR-005, UC-006 Success Postconditions  

## OQ-220: Does an operation on an event that no subscription of the Subscriber holds also have no effect?

**Element:** UC-003 BR-012  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** An operation on a filtered event (IGNORED) has no effect and gives no error, and the request continues until the time limit passes. An operation on an event that another subscription holds is rejected (BR-009).  

The answer to OQ-181 speaks of a filtered event only. It does not say what the system returns for an event that the Subscriber never received for another reason.

**Answer:** apart from creation, there cannot be an operation on an event without a subscription.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-003 BR-012  

## OQ-221: How many events does the map keep for each topic?

**Element:** UC-008 BR-008  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The map keeps the last 10 events of each topic. A global configuration gives the number.  

The request says the map holds "the last few events". It gives no number, and it does not say whether the map covers the status topics and the audit topics or the topics of the event types only.

**Answer:** at most the last 2 events. on startup the last 2 for each topic are loaded and on publish the event is added to list in map when pulsar acknowledges the write.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-008, UC-008 step 3  

## OQ-222: How does the system know the time when the index received an event?

**Element:** UC-008 BR-009  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The index document holds the time of the copy, and the delivery time is that time minus the publish time. When the document holds no such time, the system reports only that the event is synchronized.  

The request says that the report gives delivery times. The entity model has no field for the time of the copy.

**Answer:** Elasticseach will be configured with `{{_ingest.timestamp}}` in a set processor in the ingest pipeline to add a field named `ingested_at`.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-009, UC-008 step 5  

## OQ-223: Does the Platform Operator still change a global value of the 'regulated' namespace in UC-006?

**Element:** UC-006 step 8  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Step 8 and step 9 stay as they are: the Platform Operator changes a global value, and the system applies it. The system records no change of a global value (OQ-219).  

The answer to OQ-219 says that the application gets the namespaces as global configuration when the namespaces are configured in Pulsar. This can mean that the Platform Operator changes the values in Pulsar and not through this use case. Then step 8, the goal, A5, BR-004 and the postconditions about the global values need a rewrite.

**Answer:** yes, but using configuration properties to the application not an api call  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 7, UC-006 step 8, UC-006 step 9, UC-006 A5, UC-006 BR-004, UC-006 BR-005

## OQ-224: What does the owner check of UC-002 compare?

**Element:** UC-002 step 2  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 2, A9 and BR-012 refuse a producer that is not the owner of the event type. An Event Producer is a program, and the owner is an Event Owner. The use case does not say what the system compares. Readings: (a) the authenticated identity of the connection with the owner of the event type; (b) the field `producer` of the event with the owner. UC-001 BR-014 accepts the owner identity without verification, so reading (b) gives a weak check.

**Answer:** The owner provided to the API request and the current owner on the event-type being updated must be the same. If the owner field in the request is different, then only that owner can make future updates.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 step 2, UC-002 A9, UC-002 BR-012  

## OQ-225: Does the postcondition 'no time limit' of the log still apply?

**Element:** UC-002  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

A success postcondition says the log keeps the event with no time limit. FR-002, UC-001 BR-002 and UC-006 BR-002 say the retention is never unlimited and has a configured maximum (OQ-172). Readings: (a) change the postcondition to say that the log keeps the event until the retention of its topic ends; (b) keep the text.

**Answer:** The postcondition should be clear that log keeps the event for the period specified in global max retention and the event-type override  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 Success Postconditions  

## OQ-226: Does FR-091 agree with UC-002 BR-012 on the permission of a producer?

**Element:** FR-091  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

FR-091 says a producer has produce permission on the event log only. UC-002 BR-012 says that no separate permission on a topic or a namespace applies, and that ownership of the event type gives the permission (OQ-177). Readings: (a) change FR-091 to say that the owner of an event type publishes its events and has no other permission; (b) keep FR-091 and change BR-012.

**Answer:** The owner permission isn't limited to publishing events. The owner may also update event-types and act as a subscriber to any event.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-091  

## OQ-227: Which value is the allowed time of A7 in UC-002?

**Element:** UC-002 A7  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The trigger of A7 says 'within the allowed time' and gives no value. A6 gives its hold time as a global configuration value. A test cannot decide pass or fail. Readings: (a) a global configuration value for the time, as in A6; (b) a value that an event type can override; (c) a fixed value in the use case.

**Answer:** There is a globally configured aknowledgement timeout that can be overridden event-type.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 A7, UC-002 BR-014  

## OQ-228: Is UC-006 one use case, or does it join three goals?

**Element:** UC-006  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

UC-006 joins the deletion of stale subscriptions (steps 1 to 5), the change of an event type override (steps 6 to 9) and the check of the growth of the index (step 10). Steps 6 to 9 do not depend on steps 1 to 5. Step 10 is a daily job of the system, but the trigger is a review that the Platform Operator starts. Readings: (a) keep one use case for one maintenance goal; (b) split it into separate use cases through /use-case-diagram. The use case ids belong to the diagram.

**Answer:** The trigger for Step 10 is only a request to  display the current information. The API endpoint causes a query to Elastichsearch that wil update and display the latest ingestion time value.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 11, UC-006 step 12, UC-006 step 13, UC-006 BR-008  

## OQ-229: What happens when the audit record of UC-006 cannot be sent?

**Element:** UC-006 step 5  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The system sends an audit record at step 5 (DELETE), step 9 (UPDATE) and step 10 (TIMEOUT). No flow covers a failed audit record. UC-001 A19 and UC-005 A9 roll back the change in this case (UC-001 BR-017). Readings: (a) the same rule as UC-001 BR-017: the system undoes the change and the use case continues with the next selection; (b) the change stays and the system reports the failure.

**Answer:** If the audit log fails the whole request fails.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 A10, UC-006 A11, UC-006 BR-005  

## OQ-230: Where does the system keep the identity of the Platform Operator for a change in UC-006?

**Element:** UC-006 BR-005  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 5 says the system records each deletion with the Platform Operator identity and the time. BR-005 names the audit record as the record. The audit record of FR-125 holds the subscription as JSON and has no actor field. The UPDATE record of step 9 has the same gap. Readings: (a) add the actor to the audit record (FR-124, FR-125 and the entity model change); (b) keep the identity out of the record and remove it from step 5.

**Answer:** The actor is the `system`  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 5, UC-006 BR-005  

## OQ-231: Which period and unit does the growth estimate of UC-006 use?

**Element:** UC-006 BR-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 10 estimates the future growth from the growth since the last check. The text gives no period for the estimate, no unit for the amount of data and no rule for the first check. NFR-008 has the same gap. A test cannot decide if a warning is right. Readings: (a) a period of 30 days and the unit GB; (b) a configured period and unit; (c) another value.

**Answer:** It calculates value as a Duration and then displays is a number than makes send based on the magnitude of the largest.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** NFR-008, UC-006 BR-008  

## OQ-232: Why may the Platform Operator change an override that the Event Owner may lower?

**Element:** UC-006 A5  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

UC-001 BR-012 lets an Event Owner lower the retention override of an event type in the event log namespace. UC-006 A5 refuses the same change by the Platform Operator, and BR-004 says the Platform Operator may change an override as well. Readings: (a) the two actors differ on purpose, and a rule says so; (b) the two actors have the same rights, and A5 changes.

**Answer:** The platform operator may change any override  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 8, UC-006 BR-004  

## OQ-233: Which actor shows the result in steps 4, 6 and 8 of UC-007?

**Element:** UC-007 step 4  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Steps 1 to 3 let the Auditor query Elasticsearch directly. Steps 4, 6 and 8 say 'System shows'. BR-006 says the service serves no query and has no interface. Readings: (a) Elasticsearch, or the query tool of the Auditor, shows the result; (b) the system shows the result through an interface.

**Answer:** I have updated UC-007 to reflect the use of Elasticsearch instead of 'System'  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 step 4, step 6, step 8, BR-006  

## OQ-234: How long is 'a moment ago' in A3 of UC-007?

**Element:** UC-007 A3  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The trigger of A3 says an event is not in the index 'a moment ago'. NFR-003 gives 5 seconds at the 95th percentile, but no step, flow or rule cites the figure. A tester cannot tell when a missing event is a problem. Readings: (a) cite NFR-003 and use 5 seconds; (b) use a separate value for the Auditor.

**Answer:** I have updated UC-007 to  reflect the use of Elasticsearch instead of 'System'  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 A3, BR-010  

## OQ-235: Which Layers line fits UC-007?

**Element:** UC-007  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

BR-006 says UC-007 is not part of the service layers. The Overview has no Layers line, so every entry point applies and /use-case-implement would build UI, API and service. The Layers line takes only UI, API and Service. Readings: (a) record that UC-007 has no entry layer and needs no build (the use case is a direct query); (b) give the use case a Service layer for the query; (c) another value.

**Answer:** Elastichsearch is an external system with an API and UI  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 BR-006  

## OQ-236: Which reading of 'latest delivery time' applies in UC-008?

**Element:** UC-008 BR-009  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 6 reports the latest delivery time of each topic. FR-126 and OQ-202 use the same phrase. Readings: (a) the delivery time of the newest event of the topic; (b) the largest delivery time among the events of the map of the topic. A test cannot decide between the two.

**Answer:** The system will keep a map of topics with a list of at most last two messages sent to and acknowledged by Pulsar. Along with the message will be a delivery duration that is the difference between the record from Elasticsearch ingested_at and publish time on record.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-009, UC-008 BR-008  

## OQ-237: How does UC-008 deal with the 95th percentile of NFR-003?

**Element:** UC-008 BR-004  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

NFR-003 sets 5 seconds at the 95th percentile, so 5 percent of events may take longer. BR-004 and A5 use 5 seconds as a hard limit and mark each slower event as a problem. With 2 events for each topic, one slow event can show a healthy index as a problem. Readings: (a) keep the hard limit for the status check; (b) mark a problem only when a topic has a repeated delay; (c) use a separate limit for the status check.

**Answer:** the measurement of deliveries will be logged when checked. We can also maintain a running min/max/avg of the measurements for each topic.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-004, UC-008 BR-009  

## OQ-238: Does the index status of UC-008 cover the event deliveries and the audit copies?

**Element:** UC-008 step 3  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Steps 3 and 4 check the events of the map only. The event delivery index, the status topics, the audit topics and the regulated replication topic have a sink (BR-003, BR-005, FR-123) but no check. The map holds events and no event deliveries. Readings: (a) the status covers the events only, and the use case says so; (b) the status also covers the event deliveries; (c) the status also covers the audit copies.

**Answer:** This covers all messages replicated to Elasticsearch from topics  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 step 4, UC-008 BR-013  

## OQ-239: Where does the system publish the observability record?

**Element:** FR-128  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) a metric of the application, like NFR-019.  

FR-128 says that each use case publishes an observability record, but it names no place. Readings: (a) as a metric of the application, like NFR-019; (b) as a message on a Pulsar topic that a sink copies to Elasticsearch; (c) as a document in its own Elasticsearch index.

**Answer:** Micrometer will be used to publish spans, metrics, etc.  
Micrometer configuration will determine that destination of the metrics, spans etc.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-128, C-020  

## OQ-240: Which values does the outcome of an operation take?

**Element:** FR-128  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) SUCCESS, REJECTED and FAILED.  

FR-128 names the outcome and gives no values. Readings: (a) SUCCESS, REJECTED (an alternative flow ends the use case) and FAILED (the system cannot complete the operation); (b) SUCCESS and FAILED only.

**Answer:** Methods will catch exceptions to report FAILED and report SUCCESS in the normal path  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-128  

## OQ-241: Which operations does the observability record cover?

**Element:** FR-128  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) one record for each execution of a use case, the periodic calculation of FR-129 included.  

FR-128 says all use cases. Readings: (a) each execution of a use case from the trigger to the end, one record each; (b) also each step that calls Pulsar, Elasticsearch or the registry. The system must also decide if the periodic calculation of FR-129 is an operation that has its own record.

**Answer:** (a) one record for each execution of a use case, the periodic calculation of FR-129 included.  
The result of the ingestion duration calculation will also be recorded.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-128  

## OQ-242: What is the period of the calculation of the delivery time?

**Element:** FR-129  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (c) a configuration property of the application with a default of 60 s.  

FR-129 says a fixed period and gives no value. NFR-019 asks for a resolution of 1 minute. Readings: (a) 60 s; (b) 10 s, to match the freshness limit of 5 s in NFR-003; (c) a configuration property of the application with a default.

**Answer:** The async job performing the calculations runs at a period configured globally.  
It also check if any of the held messages have not been detected by a query on Elasticsearch, It will then perform a query for those messages to determine an  ingestion duration. Then reports the results.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-129  

## OQ-243: Is the ingest duration the same quantity as the delivery time of FR-127?

**Element:** FR-129  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) one quantity, Delivery Time.  

The request names the ingest duration between the publish time and `ingested_at`. FR-127 and the glossary define the delivery time as the same interval. Readings: (a) the two are one quantity, and the specification uses only Delivery Time; (b) the ingest duration is a new quantity, for example the maximum or the 95th percentile of the delivery times in one period.

**Answer:** The name should be ingestion time.  
Delivery time relates to the delivery of events to subscribers  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-129, Glossary: Ingestion Time  

## OQ-244: How does the periodic calculation fit the trigger and the actor of UC-008?

**Element:** UC-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) a second trigger of UC-008 with the system as actor.  

UC-008 has the Platform Operator as the only actor and a request for the index status as the trigger. FR-129 adds a calculation that the system starts at a fixed period without an actor. It also overlaps with NFR-019 (the index delay metric). Readings: (a) the periodic calculation is a second trigger of UC-008, and the system is the actor; (b) it is a new use case, and the diagram changes; (c) it is a step of the system that UC-008 only reports.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 Overview, UC-008 A5, UC-008 BR-012  

## OQ-245: What does the growth estimate of NFR-008 measure as a duration?

**Element:** NFR-008  
**Raised by:** /requirements, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) the time until the estimated growth exceeds the configured amount of index data.  

The answer to OQ-231 says that the system calculates the value as a duration and shows it as a number in the unit of its largest magnitude. The answer does not say what the duration is. Readings: (a) the time until the estimated growth exceeds the configured amount; (b) the time over which the growth was measured, with the growth in a separate value.

**Answer:** The async job that calculates the ingestion period will also check the daily additions for record sizes. This will be used to project how long it will take to fill the logs based on the size detected. A globally configured property will determine that alarm period. At which point an ALERT observation will be published instead of an INFO observation.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** NFR-008  

## OQ-246: Who publishes the observability record for UC-007?

**Element:** UC-007 BR-009  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) the service publishes no record for UC-007, because Elasticsearch runs the queries.  

FR-128 says that each use case publishes an observability record. The Auditor queries Elasticsearch directly, and the service sees no execution of UC-007. Readings: (a) no record for UC-007, and the index status of UC-008 gives the ingestion time; (b) Elasticsearch gives the record with its own monitoring; (c) a client of the Auditor publishes the record.

**Answer:** An async task will run to calculate the value and publish the record.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 BR-009  

## OQ-247: Does the daily check of NFR-008 still apply after the answer to OQ-228?

**Element:** UC-006 BR-008  
**Raised by:** /use-case-spec, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** (a) the request of the Platform Operator causes the query to Elasticsearch, and the daily check is not part of UC-006.  

The answer to OQ-228 says that step 10 is a request to show the current information, and that the endpoint queries Elasticsearch to update the latest ingestion time. NFR-008 says the system makes the check once each day after the removal of stale subscriptions. C-018 allows the index status of FR-126 to read the index, and names no other read. Readings: (a) the request replaces the daily check; (b) both exist, and a daily job also queries Elasticsearch; (c) C-018 and NFR-008 change to allow the read for the capacity check.

**Answer:** The term daily check should be replaced with period check according to global configuration property.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-012, UC-008 BR-014, NFR-008  

## OQ-248: Which outcome does an execution give when an alternative flow rejects the request?

**Element:** FR-128  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

FR-128 and OQ-240 give SUCCESS in the normal path and FAILED when a method catches an exception. UC-002 BR-015 gives FAILED for a rejected execution. UC-001 BR-018, UC-003 BR-017, UC-005 BR-011, UC-006 BR-010, UC-007 BR-009 and UC-008 BR-011 give FAILED only for a caught exception. A rejection such as an unknown event type or a refused permission is not an exception. UC-008 A1 and A3 set FAILED without an exception. UC-002 A6 ends in an alternative flow and still delivers the event. Readings: (a) a rejection gives FAILED; (b) a rejection gives a third value REJECTED; (c) a rejection gives SUCCESS, because the system did its job.

**Answer:** The validation errors on the API that rejects input because of missing or invalid input is not recorded by observability as FAILED. It should record INVALID_INPUT.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** FR-128  

## OQ-249: Which use cases add a message to the map of last messages?

**Element:** UC-008 BR-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

UC-008 BR-008 says each use case that sends a message to a topic adds it to the map. Only UC-002 has the step. UC-001 (step 8, A4 step 3, A12 step 6), UC-003, UC-004, UC-005 (step 7) and UC-006 send status events, event deliveries or audit records and have no such step. Readings: (a) each such use case gets the step; (b) one shared rule states it and the use cases only link it; (c) the map holds events only, and UC-008 BR-013 changes.

**Answer:** UC-001 adds a message to the list when it has been acknowledged by Pulsar.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 BR-008  

## OQ-250: How do messages that the Subscriber library writes reach the map?

**Element:** UC-008 step 2  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The library of UC-004 runs in the service of the Subscriber and writes event deliveries to the status topic from another process. The map is in memory in the service. Readings: (a) the map holds only what the service sends, and event deliveries are outside the check; (b) the library reports its deliveries to the service; (c) the check reads the last messages of the status topic from Pulsar and not from the map.

**Answer:** The message library messages will be detected when the async task find recent messages from topic and compares to information from map and a Elasticsearch query.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 step 2, UC-008 BR-008  

## OQ-251: Does an event type override the acknowledgement timeout?

**Element:** UC-001 BR-012  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

UC-002 BR-014 says that an event type can override the acknowledgement timeout. UC-001 step 1 and BR-012 list the overrides retry, response size, stale period, retention and age, and leave out the timeout. Readings: (a) the timeout is an override and UC-001 adds it; (b) the timeout is a global value only and UC-002 BR-014 changes.

**Answer:** Yes the acknowledgement timeout can be overridden by event-type  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-001 BR-012  

## OQ-252: Do FR-114, FR-117 and C-019 belong on the Requirements line of UC-001?

**Element:** UC-001  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

UC-001 applies the stale period override (step 1, BR-012) and the global maximum age (BR-002). Its Requirements line does not link FR-114, FR-117 or C-019. Readings: (a) UC-001 links them; (b) UC-006 owns the stale period and UC-001 states only the override fields, so the links stay as they are.

**Answer:** FR-114, FR-117 and C-019 all belong in UC-001 because it is responsible for using the event-registry to create the topics with the correct configuration  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-001 BR-002  

## OQ-253: Which check comes first, the owner check or the check that the field producer exists?

**Element:** UC-002 step 2  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 2 compares the field producer with the owner of the event type. Step 3 checks that the producer exists. With no producer, A2 or A9 could apply. Readings: (a) the existence check comes first, and A2 applies; (b) the owner check comes first, and a missing producer is a mismatch under A9; (c) the two checks are one step.

**Answer:** The check that producer is the same as event-type owner is all the is required at this point.  
When they don't match it is an error reported immediately  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 step 2, UC-002 A9  

## OQ-254: What ties the field producer to the authenticated Event Producer?

**Element:** UC-002 BR-012  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

OQ-224 says that the owner check compares the field producer of the event with the owner of the event type. The Event Producer sets that field. Nothing says that the field names the authenticated connection, so a producer could name another owner. Readings: (a) the system also compares the field with the authenticated identity; (b) the check uses the authenticated identity and the field only records it; (c) the field is trusted, and Pulsar permission (FR-091) is the protection.

**Answer:** We will not authenticate the producer at this point. A request parameter will identify the producer.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 BR-012, UC-002 BR-016  

## OQ-255: Does the name of A8 match its trigger?

**Element:** UC-002 A8  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Withdrawn  

The name of A8 is Event Producer Is Not Permitted. Its trigger is only that the Event Producer is not authenticated. A9 handles the permission. Readings: (a) rename A8 to Event Producer Is Not Authenticated; (b) A8 covers both cases and the trigger changes.

**Answer:** This is deferred for now  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Withdrawn:** UC-002 no longer has A8, because FR-096 (authentication) is deferred.  

## OQ-256: Does a retired event type accept events?

**Element:** UC-002 A1  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

A1 covers an event type with no valid registry entry. UC-001 A10 and the DISABLE audit record show that retired event types exist. The specification does not say whether a retired event type has a valid entry for publishing. Readings: (a) a retired event type rejects events, and A1 says so; (b) a retired event type still accepts events for the retention period; (c) the answer depends on the valid period of its last version.

**Answer:** No  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-002 A1, UC-002 BR-011  

## OQ-257: Does A6 send the audit record when it creates a new subscription?

**Element:** UC-003 A6  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-003 A6  

A6 creates a new subscription and does not send the audit record. Step 4, BR-015 and the failure postcondition require the record on a creation. A6 also repeats the creation of step 4. Readings: (a) A6 continues at step 4 and does not repeat the creation; (b) A6 sends its own record with the change type RE-ESTABLISH.

**Answer:** The subscribe will either create or re-establish a subscription depending on the existence of the subscription after determining the name from provided subscriber-name and hash from the criteria excluding the age.  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-258: What happens when the audit record of a deletion cannot be sent?

**Element:** UC-003 A15  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-003 A15  

A15 deletes a subscription and sends the DELETE audit record. A10 covers the failure of the CREATE record only. The failure postcondition says that no subscription exists without its audit record, and nothing says what happens to a subscription that the system deletes without a record. Readings: (a) the deletion is rolled back and the request fails; (b) the deletion stays and the failure is logged; (c) the system sends the record first, as in UC-006 step 5.

**Answer:** The send is retried 3 times and then throws a failure  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-259: Does UC-003 check that the Subscriber may read the topic?

**Element:** UC-003 step 1  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-003 BR-009  

The Requirements line links FR-099 (who may query which topic). No step checks that the Subscriber may read the topic and no flow handles a refusal. UC-004 has such a flow (A8). BR-009 limits the Subscriber to its own subscriptions. Readings: (a) a step and a flow check the permission, as in UC-004; (b) Pulsar refuses the read and the use case only reports it; (c) FR-099 is not a requirement of UC-003.

**Answer:** For now it is assumed a subscriber is allowed to read the topic  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-260: Which restart does A6 mean?

**Element:** UC-004 A6  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The trigger of A6 says that the query service restarts. UC-004 is a library in the service of the Subscriber, and BR-013 says that the push is not a duty of the query service. Readings: (a) the restart of the service of the Subscriber that holds the library; (b) the restart of the registered function only; (c) the restart of the query service, and the text is right.

**Answer:** The library is using Pulsar only and will attempt to retry connection to Pulsar with progressive backoff and retry failure. The message-bus-max-retries is a configuration property providing for the number of retries allowed. The property will apply to all pulsar options that retries. When all retries fail, the library keeps retrying at the longest delay.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 A6, UC-004 BR-016  

## OQ-261: Which value is the acknowledgement timeout of the registered function?

**Element:** UC-004 A3  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

A3 uses the acknowledgement timeout and gives no value or owner. UC-002 BR-014 defines a timeout for the write to the log only. The time for a registered function that does not confirm has no rule in UC-004. Readings: (a) the same global property and event type override as in UC-002 BR-014; (b) a separate property of the library; (c) a value that the Subscriber sets when it registers the function.

**Answer:** A global configuration property gives the acknowledgement timeout, and an event type can override it.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 A3, UC-004 BR-015  

## OQ-262: What is the order of the branches in A3?

**Element:** UC-004 A3  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

A3 says that the use case continues at step 9, and steps 4 and 5 follow. The retry limit, the status DEAD_LETTERED and the return to step 4 stand after the step that ends the flow. Readings: (a) A3 is rewritten as one ordered list of steps; (b) A3 is split into a flow for a retry and a flow for the dead-letter queue.

**Answer:** retry failures dead-letters the event and continues processing as normal  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 A3  

## OQ-263: What is one execution of UC-004 for the observability record?

**Element:** UC-004 BR-017  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Steps 4 to 9 loop for as long as the listener is registered. OQ-241 gives one record for each execution of a use case. Readings: (a) the registration of the listener is one execution; (b) one batch of events is one execution; (c) one call of the registered function is one execution.

**Answer:** The registration of listener is an observability record, the processing of event(s) and the outcome of invoking the listener handler function are separate observability events.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 BR-017  

## OQ-264: Do BR-008 and BR-015 of UC-004 state the same retry rule twice?

**Element:** UC-004 BR-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Both rules say that a failure or a timeout is retried until the global retry limit and then goes to the dead-letter queue. An event type can override the limit. A change would need two edits. Readings: (a) BR-015 links BR-008 and holds no copy; (b) the two rules differ on purpose, and each states its own case.

**Answer:** BR-008 and BR-015 refers to same globally configured retry value that can be overridden by the event-type.  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-004 BR-008, UC-004 BR-015  

## OQ-265: Does UC-005 need a flow for an operator without permission?

**Element:** UC-005  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Answered  

The only precondition is that the Platform Operator is authenticated. UC-006 and UC-008 handle an operator without permission in a flow. A migration is the strongest change of the registry, and UC-005 BR-010 only removes the owner check. Readings: (a) UC-005 gets a permission check and a flow, as in UC-008 A1; (b) the authentication is enough, and a rule says so.

**Answer:** the requirement for authentication is deferred for now.  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-266: In which order do the audit record and the deletion happen in step 5?

**Element:** UC-006 step 5  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

Step 5 sends the DELETE audit record before the deletion. When the deletion then fails (A7), the audit index holds a DELETE for a subscription that still exists. The failure postcondition says that no change happens without its record, and not the reverse. Readings: (a) the system deletes first and sends the record after, and A10 covers a failed record; (b) the system keeps the order and sends a correcting record when A7 happens; (c) the system sends the record first and A7 is accepted.

**Answer:** The creation of audit record happens after the deletion completed successfully  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-006 step 5, UC-006 BR-005, UC-004 A12  

## OQ-267: How does the daily removal of stale subscriptions fit the trigger and the actor of UC-006?

**Element:** UC-006 step 10  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Answered  

Step 10 is a daily job that runs without an actor. The trigger names only the Platform Operator. The job has no alternative flow of its own, and its audit failure behaviour is only in BR-005. UC-008 settled the same case with a second trigger and the system as actor (OQ-244). Readings: (a) a second trigger of UC-006 with the system as actor, and its own flows; (b) the job becomes a separate use case; (c) the text stays as it is.

**Answer:** daily removal should be periodic removal. The is based on globally configured period.  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-268: Which Layers line fits UC-006?

**Element:** UC-006  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Answered  

The Layers line says Service. The Platform Operator then has no entry point for the steps 1 to 13: list, select, override and capacity. UC-008 has the line API, and OQ-235 settled the same kind of case for UC-007. Readings: (a) API, because the operator calls it; (b) API and Service, because the daily job is in the service layer; (c) Service only, and a rule says that another interface exists.

**Answer:** Service layer  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-269: Which events and topics does the latest ingestion time of step 12 cover?

**Element:** UC-006 step 12  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Answered  

Step 12 reports the latest ingestion time from an Elasticsearch query. UC-008 BR-009 and BR-013 already own the ingestion time for each topic. UC-006 does not say which events or topics the value of step 12 covers. Readings: (a) the newest document in all indexes; (b) the value of UC-008 for each topic; (c) the newest document of the index that holds the data for the capacity estimate.

**Answer:** the ingestion times on messages will provide information to use in calculating the growth of the index.  
**Answered by:** Corneil du Plessis, 2026-12-09  

## OQ-270: Does UC-007 realize NFR-008?

**Element:** UC-007  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The Requirements line links NFR-008 (index capacity). No step, flow or rule of UC-007 uses the capacity. UC-006 realizes NFR-008. The link also carries OQ-245 onto UC-007. Readings: (a) remove the link from UC-007; (b) keep it, and add a rule that shows what UC-007 does with the capacity.

**Answer:** Capacity is checked by UC-008  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007, UC-008 BR-014  

## OQ-271: What does the Auditor see when the event is still missing after 5 seconds?

**Element:** UC-007 A3  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The author will see an observability metricl/span after asyn-task executed  

NFR-003 gives 5 seconds at the 95th percentile. A3 treats an empty answer within 5 seconds as a request to ask again. It does not say what happens when the event is still missing after the second request, or for the 5 percent of events that arrive later. Readings: (a) the system reports that the event is not in the index and that a delay is possible; (b) the system reports the event as a problem, as UC-008 A4 does; (c) the Auditor asks again, and the use case says nothing more.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-007 A3, UC-007 BR-010  

## OQ-272: Does A4 mark a missing message as a problem after 5 seconds?

**Element:** UC-008 A4  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** It is reported when the calculation runs, either periodically or ad-hoc when the endpoint is queried  

BR-004 does not mark a slow ingestion time as a problem, because about 5 percent of events take longer than 5 seconds (OQ-237). A4 marks a message that the index does not hold as a problem after 5 seconds. About 5 percent of normal messages could then show as problems. Readings: (a) the limit for a missing message is longer than 5 seconds, for example 30 seconds; (b) A4 stays, and the 5 percent are accepted; (c) a missing message is a problem only when it is still missing after two periods of the job.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008 A4, UC-008 BR-004  

## OQ-273: Do the replication rules BR-001, BR-002, BR-003, BR-005 and BR-007 belong in UC-008?

**Element:** UC-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Some of the rules can be copied as needed  

These rules describe how replication works. No step of UC-008 checks or enforces them. A test of UC-008 cannot reach them. UC-001 BR-007 configures the sinks. Readings: (a) the rules move to UC-001 or to the architecture decisions; (b) they stay as background, and a note says that no step checks them; (c) UC-008 gets steps that check them.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-09; Corneil du Plessis, 2026-12-11 (replication is configured at startup)  
**Resolved in:** UC-008 BR-003, UC-001 BR-007  

## OQ-274: Which Layers line fits UC-008?

**Element:** UC-008  
**Raised by:** Corneil du Plessis, 2026-12-09  
**Blocking:** No  
**Status:** Resolved  

The Layers line says API. The periodic run (A5) has no API call. It is a job in the service layer. /use-case-implement would build no entry for the job. Readings: (a) API and Service; (b) API only, and the job belongs to another use case; (c) Service only, and the status call is a report.

**Answer:** UC-008 has API endpoint and service layer functionality and shares the map of topics and messages and ingestion periods etc. with UC-001  
**Answered by:** Corneil du Plessis, 2026-12-09  
**Resolved in:** UC-008, UC-008 BR-008, UC-008 BR-012  

## OQ-275: Does the application resource hold more than the current version of an event type?

**Element:** FR-025  
**Raised by:** /requirements, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The resource holds one current entry for each event type. Version history is deferred.  

The MVP has no run-time change of an event type. An event still carries a version (FR-012).
Readings: (a) one current entry; (b) all versions with their valid periods.

**Answer:** The version is assigned 1 by default and version history is deferred  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** FR-029  

## OQ-276: Does the MVP record changes of the application resource?

**Element:** FR-124  
**Raised by:** /requirements, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The audit trail, the file log and the registry status events are deferred (FR-032, FR-118, FR-124).  

A new release can change the resource. The system keeps no state to compare with.
Readings: (a) record nothing; (b) send an audit record at start for each changed entry.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** FR-032, FR-118, FR-124  

## OQ-277: Which subscription audit change types does the MVP use?

**Element:** FR-125  
**Raised by:** /requirements, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** CREATE only. DELETE, RE-ESTABLISH and TIMEOUT are deferred.  

UC-004 has no flow that deletes a subscription. Without a removal, subscriptions stay in the cluster.
Readings: (a) CREATE only; (b) also DELETE by the Platform Operator.

**Answer:** RE-ESTABLISH will be the cases when an application using async listener starts and the subscription already exists.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** FR-125  

## OQ-278: Does the MVP run a query service for an asynchronous subscriber?

**Element:** NFR-006  
**Raised by:** /requirements, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Yes. NFR-006, NFR-010 and NFR-012 stay as they are.  

The synchronous subscriber is deferred. The three rows speak of the query service.
Readings: (a) the query service stays; (b) the library does all query work, so the rows name the library or are deferred.

**Answer:** the queries are still applied.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** Glossary: Query Service  

## OQ-279: Does NFR-005 still hold when the system checks all criteria except the age on each message?

**Element:** NFR-005  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

NFR-005 permits at most 10 retrieved messages for each returned event. UC-004 BR-006 applies only the age to the subscription. A selective query on a busy topic can retrieve far more messages.
Readings: (a) NFR-005 is deferred or rejected; (b) NFR-005 limits the read to the age window only; (c) the subscription must apply more criteria.

**Answer:** The read is limited to the age window only. The limit of 10 times is removed.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** NFR-005  

## OQ-280: Which age applies when a registration gives none?

**Element:** UC-004 BR-018  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Zero. The listener receives only the events that follow the registration.  

FR-046 says that an age of zero gives only the events that follow the query.
Readings: (a) zero; (b) the permitted age of the event type; (c) the registration is not valid.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-018  

## OQ-281: Which permissions does the library need when it uses Pulsar only?

**Element:** FR-093  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** Yes  
**Status:** Resolved  

FR-093 gives a Subscriber permission on its own durable subscription only. The library of UC-004 creates that subscription. It also writes event deliveries to the status topic and an audit record to the audit topic.
Readings: (a) the Subscriber also gets produce permission on the status topic and the audit topic; (b) the query service does these writes for the library.

**Answer:** The library writes. The Subscriber also gets produce permission on the status topic and the subscription audit topic.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** FR-093  

## OQ-282: How does the library get the event registry to determine the topic?

**Element:** UC-004 step 3  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** Yes  
**Status:** Resolved  

The system loads the registry from an application resource and keeps it in memory. The library runs in the application of the Subscriber.
Readings: (a) the library reads the list of event types from the API (FR-119); (b) the library loads its own copy of the application resource.

**Answer:** The library loads its own copy of the application resource.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 step 3, UC-004 BR-025  

## OQ-283: How do the permission rules apply when the MVP authenticates no client?

**Element:** FR-096  
**Raised by:** /requirements, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

FR-096 is Deferred. Without an authenticated identity, the system cannot enforce FR-091, FR-093, FR-095 or FR-099.
Readings: (a) the permission rules are also deferred; (b) Pulsar and Elasticsearch keep their own authentication, and only the API accepts anonymous clients.

**Answer:** the api will accept the producer name for the publish event and async subscriber will accept the subscriber name as provided. Pulsar and Elasticsearch keep their own logins and permissions.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** FR-091, FR-096, FR-099  

## OQ-284: Which outcome does a publish give when the producer name or the event size is wrong?

**Element:** UC-002 BR-015  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** INVALID_INPUT for a producer that is not the owner (A9) and for an event that is too large (A5).  

FR-128 gives INVALID_INPUT for input that is missing or not valid. A9 is also a permission check, and the event log reports A5.
Readings: (a) INVALID_INPUT for both; (b) FAILED for both.

**Answer:** invalid produce will produce permission error and endpoint will return status code 403  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 A9, UC-002 BR-012  

## OQ-285: Does the event body also name the producer?

**Element:** UC-002 step 1  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The request parameter gives the name, and the system records it in the field `producer`.  

The answer to OQ-254 says that a request parameter identifies the producer. The event also has the field `producer`.
Readings: (a) the parameter only; (b) both, and the system rejects a difference.

**Answer:** (b)  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 step 1, UC-002 A9, UC-002 BR-016  

## OQ-287: What happens when the registry copy of the library differs from the copy of the service?

**Element:** UC-004 BR-025  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library and the service use the application resource of the same release.  

The library and the service each load their own copy. An older copy of the library can give another topic or another limit.
Readings: (a) the same release is a deployment rule; (b) the library compares its copy with the list of the API at start; (c) the library uses its copy and ignores a difference.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-025  

## OQ-290: How does the system measure the records added each day?

**Element:** UC-008 BR-014  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-008 BR-014  
**Assumed:** Elasticsearch gives the size of the data and the records of the last 24 hours by `ingested_at`. No growth gives an INFO observation.  

NFR-008 asks for the size of the records added each day and does not say how to measure it.
Readings: (a) the records of the last 24 hours; (b) the difference of the total size between two runs; (c) an average over several days.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  

## OQ-291: Does the index status report show the capacity estimate?

**Element:** UC-008 BR-015  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-008 BR-015, UC-008 step 7  
**Assumed:** Yes. The report gives the estimate, and each run also publishes it as an observation.  

NFR-008 names an observation only. UC-006, which showed the estimate to the Platform Operator, is mostly deferred.
Readings: (a) report and observation; (b) observation only.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  

## OQ-292: Does the index status check a permission in the MVP?

**Element:** UC-008 step 1  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Resolved in:** UC-008 step 1  
**Assumed:** No. FR-096 is deferred, so the flow for an operator without permission is removed.  

The earlier text refused a Platform Operator without permission. Without authentication, the system has no identity to check (OQ-283).
Readings: (a) no check in the MVP; (b) the endpoint keeps its own protection.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  

## OQ-293: Who creates the audit topic of the subscriptions and its sink?

**Element:** UC-001 step 8  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The service creates them at start.  

FR-123 requires a sink for each audit topic, and no use case created the topic. The library of the Subscriber publishes to it.
Readings: (a) the service at start; (b) the deployment, outside the system.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 step 8, UC-001 BR-020  

## OQ-294: What happens when a new release changes the topic or the indicator of an event type?

**Element:** UC-001 step 5  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system does not detect the change. It uses the new topic, and the old topic keeps its events.  

Topic migration is deferred, and the system keeps no state of the earlier release.
Readings: (a) a deployment rule forbids the change; (b) the system compares with the cluster and does not start.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-021  

## OQ-295: Which error does a difference between the two producer names give?

**Element:** UC-002 BR-016  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The same permission error as for a producer that is not the owner (A9).  

The answer to OQ-285 says that the system rejects a difference, and gives no error.
Readings: (a) a permission error with the status code 403; (b) an error for input that is not valid.

**Answer:** The difference between names is invalid input  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 A10, UC-002 BR-016, UC-002 BR-015  

## OQ-296: Which observability outcome do a permission error and a too large event give?

**Element:** UC-002 BR-015  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** INVALID_INPUT for the permission error (A9) and for the too large event (A5).  

The answer to OQ-284 gives the status code 403 and no outcome. FR-128 has SUCCESS, FAILED and INVALID_INPUT only.
Readings: (a) INVALID_INPUT for both; (b) FAILED for both; (c) a new outcome for a permission error, which changes FR-128.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 BR-015  

## OQ-301: What happens when two applications register the same subscriber name and the same criteria?

**Element:** UC-004 BR-003  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system makes no check. Both applications use the one subscription of that name.  

The system accepts the subscriber name as given (OQ-283). Two applications can then share one subscription, by intent or by mistake.
Readings: (a) the instances of one application share the events; (b) only one listener can attach, and the system rejects the second; (c) each listener receives all events.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-003, UC-004 BR-010  

## OQ-302: Which error does a request without the producer parameter give?

**Element:** UC-002 A2  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Input that is missing, with the outcome INVALID_INPUT and no permission error (A2).  

The answer to OQ-295 says that a difference between the two names is invalid input. It does not name a missing parameter.
Readings: (a) input that is missing (A2); (b) a permission error with the status code 403 (A9).

**Answer:** If the producer name is not one if the owner names of event-type then we respond with permission error and endpoint return status 403 and report to observability.  
if the producer name is different from owner name we report invalid input  
**Answered by:** Corneil du Plessis, 2026-12-11; Corneil du Plessis, 2026-12-11 (one owner for each event type; the publish request must specify a producer)  
**Resolved in:** UC-002 A2, UC-002 A9, UC-002 A10, UC-002 BR-016  

## OQ-303: What is the name of a dead-letter topic?

**Element:** UC-001 BR-007  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The name of the topic followed by `:dlq`, one for each topic.  

The service creates the dead-letter topics. No specification gave a name.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-007  

## OQ-304: Which permitted age applies to a query with several event types?

**Element:** UC-004 BR-021  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The smallest permitted age of those event types.  

Each event type can lower the permitted age.

**Answer:** The largest age is applied to the subscription  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-021  

## OQ-305: Which acknowledgement timeout applies to a batch with several event types?

**Element:** UC-004 BR-015  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The shortest timeout of the events in the batch.  

Each event type gives its own timeout, and one batch can hold several event types.

**Answer:** The shortest timeout in the batch.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-015  

## OQ-306: Who raises the alert for the delivery failure rate?

**Element:** UC-004 BR-024  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Monitoring raises it from the observability records of the library (NFR-021).  

The library logs and publishes each delivery failure.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-024  

## OQ-307: What does the MVP do with an event type that sets the indicator 'regulated-payload'?

**Element:** UC-001 BR-009  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The entry is not valid and the system does not start (A1).  

Regulated event types are out of scope for the MVP. Readings: (a) reject the entry; (b) ignore the indicator.
With (b), a payload that the owner meant to protect reaches the index.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-009, UC-001 A1  

## OQ-308: Does the system check the schema of an event type or use it to check a payload?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The system keeps the schema as text and checks neither the schema nor the payload.  

An entry can hold the complete schema in the property `schema`. C-014 says that the system does not define a payload schema.
Readings: (a) keep it only; (b) reject a schema that is not valid at start; (c) also check each payload at publish.

**Answer:** The service will validate that the schema is a valid schema.  
The service will use the schema to validate the payload on publish.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-019, UC-002 BR-017, UC-002 A11, FR-133, FR-134  

## OQ-309: What does the system do when an existing index has a different mapping?

**Element:** UC-001 BR-022  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system does not compare the mapping. It starts and leaves the index unchanged.  

A new release can need a new field. The strict mapping then refuses the documents, and the sink stops.
Readings: (a) leave the index; (b) do not start; (c) add the new fields to the mapping.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-022  

## OQ-310: How does the object `event-subscription` accept the property names of the criteria?

**Element:** UC-001 BR-022  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The property values are one flattened field inside the object. The other fields of the object are declared.  

The criteria can name any property, and a strict mapping refuses an unknown field.
Readings: (a) one flattened field for the property values; (b) the object accepts new fields; (c) the index keeps the object and does not index it.

**Answer:** the event-subscription will contain the following properties.  
optional topic: String  
optional event-types: String [] evaluated against event-type name  
optional age: String (duration) evaluated against publish time  
optional properties: Array [] of  
name: String  
optional operator: String default is ==  
value: String  
expressions: String [] each is a SpeL expression that is evaluated against the loaded Event object.  
**Answered by:** Corneil du Plessis, 2026-12-11; Corneil du Plessis, 2026-12-11 (ordering and match operators; keep the correlation identity and the name)  
**Resolved in:** UC-001 BR-022, UC-004 BR-018, UC-004 BR-019, UC-004 BR-023, FR-049, FR-125, FR-132  

## OQ-311: Does a message without a property meet a criterion on that property?

**Element:** UC-004 BR-019  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No, for each operator, also for `!=`.  

Readings: (a) it never meets the criterion; (b) it meets a `!=` criterion.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-019  

## OQ-312: What happens when an expression gives an error on a message?

**Element:** UC-004 A10  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The delivery fails: the system tries again and then moves the message to the dead-letter queue.  

Readings: (a) a failed delivery; (b) the status IGNORED.

**Answer:** Confirmed. Also log expression, message as JSON and error, publish error to observability  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 A10, UC-004 BR-026  

## OQ-313: Which JSON Schema draft applies, and may a schema refer to another document?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Draft 2020-12 unless the schema names another in `$schema`. A reference outside the schema is not valid.  

The entry holds the complete schema. Readings of the reference: (a) not valid; (b) the system loads the other document.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-019  

## OQ-314: Does an event without a payload match the schema of its event type?

**Element:** UC-002 BR-017  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** No. The system rejects it.  

The payload is optional in the entity model. Readings: (a) reject; (b) accept without a check.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 BR-017  

## OQ-315: Which names does an expression use for the attributes of an event?

**Element:** UC-004 BR-019  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The names of the loaded `Event` object in camel case, for example `eventType` and `correlationId`.  

The entity model writes `event_type` and `correlation_id`. Readings: (a) the names of the object; (b) the names of the entity model.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-019  

## OQ-316: What are the format and the property names of the application resource?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

BR-019 lists the values of an entry. It does not give the format, the names of the properties or the rule for an unknown property. Readings: (a) strict JSON; (b) strict YAML.

**Answer:** The resource is the JSON array `classpath:event-types.json`. An unknown property makes an entry not valid.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-019

## OQ-317: Which characters can a word of an event type name have?

**Element:** UC-001 BR-015  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

BR-015 gives a series of words that dots separate. It does not define a word. Readings: (a) letters, digits, `_` and `-`; (b) each character that Pulsar permits in a topic name.

**Answer:** A word has the letters A to Z and a to z, digits, `_` and `-`. An empty word is not valid.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-015

## OQ-318: Can an entry name a topic in another namespace?

**Element:** UC-001 BR-004  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

BR-007 refers to the namespace of the topic. No rule says if an entry gives a short name or a full name. Readings: (a) a short name in the event log namespace; (b) a full name in each namespace.

**Answer:** An entry gives a short name. The topic is in the event log namespace.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-004

## OQ-319: Which flow applies when the application resource is not correct JSON?

**Element:** UC-001 A6  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

A6 covers a resource that the system cannot read, and A1 covers an entry that is not valid. Readings: (a) A6 with the outcome FAILED; (b) A1 with the outcome INVALID_INPUT.

**Answer:** A6 applies to a resource that is not correct JSON.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 A6

## OQ-320: Which global values apply when the operator sets none?

**Element:** UC-001  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

The preconditions require global values, but state no value and no default. Readings: (a) the application gives defaults; (b) each value is a required property.

**Answer:** The defaults are:

- the event log namespace `public/default`
- a maximum retention and a maximum age of 30 days
- a retry limit of 3
- an acknowledgement timeout of 30 s
- topics without partitions
- the audit topic `subscription-audit`

**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-023, UC-001 BR-020

## OQ-321: Which retention do the status topic, the dead-letter topic and the audit topic get?

**Element:** UC-001 BR-010  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The status topic and the dead-letter topic get the retention of their topic. The audit topic gets the global maximum.  

BR-010 gives the retention of a topic only. Without a retention, Pulsar can delete a dead letter that no subscription holds.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-010

## OQ-322: Can the topic of an entry have the name of a status topic, a dead-letter topic or the audit topic?

**Element:** UC-001 BR-007  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

An event type `a-status` has the same topic as the status topic of the event type `a`. No rule rejects this. Readings: (a) the entry is not valid; (b) the system accepts it. The code accepts it.

**Answer:** we will have a rule that a subscription, owner, producer, topic name and event-type name may not contain ':' or '/' or whitespace and then use <topic>:status and <topic>:dlq and 'subscription:audit' so that it is not possible for the system to create those names based on topic  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-007, UC-001 BR-014, UC-001 BR-015, UC-001 BR-020, UC-002 BR-016, UC-004 BR-018

## OQ-323: Are the property names of an entry correct?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The names are those of the entity model, for example `max_retry`.  

No answer gives the names. Readings: (a) the names of the entity model; (b) other names.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-019

## OQ-324: What happens to a producer name or a correlation identity that is too long?

**Element:** UC-002 A12  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system rejects the event.  

The entity model gives a length of 100 characters, and no flow handled a longer value. Readings: (a) reject; (b) shorten.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 A12, UC-002 BR-016

## OQ-325: How many retries does the library do before it reports a problem?

**Element:** UC-004 BR-016  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The default of `message-bus-max-retries` is 5.  

The answer on the defaults gives the delays of 5 s to 60 s, but not the number of retries.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-016

## OQ-326: Where does the library get its global values?

**Element:** UC-004 BR-025  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library has its own configuration with the same defaults, and applies the checks of UC-001.  

The library loads the registry itself, so it needs the global values. Readings: (a) its own configuration with the same defaults; (b) the service gives them.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-004 BR-025

## OQ-327: Which alarm period applies to the index capacity?

**Element:** UC-008 BR-014  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The alarm period is 30 days.  

The answer on the defaults gives the period of the job and the amount of data, but not the alarm period.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-008 BR-014

## OQ-328: How does a job period of 1 hour give a metric with 1-minute resolution?

**Element:** UC-008 BR-004  
**Raised by:** /use-case-spec, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

NFR-019 requires the index delay of each topic with 1-minute resolution. The default period of the job is 1 hour (UC-008 BR-012). Readings: (a) a different source gives the metric each minute; (b) the default period becomes 1 minute; (c) NFR-019 changes.

**Answer:** NFR-019 changes. The metric follows the period of the job.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** NFR-019

## OQ-329: How does the service apply the rule on TLS?

**Element:** UC-001 BR-007  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

BR-007 requires TLS for each connection. Local runs and tests use plain connections. Readings: (a) TLS addresses as defaults; (b) the service refuses a plain address; (c) the operator configures TLS.

**Answer:** The operator configures TLS at deployment. The service does not check it.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-001 BR-007  

## OQ-330: How does a publish request carry the event?

**Element:** UC-002 step 1  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

The specification names a request parameter for the producer and an event with fields. It does not give the form of the request. Readings: (a) a JSON body that holds the whole event; (b) the body is the payload, and request parameters give the other values.

**Answer:** The request is a POST. The body is the payload. The request parameters `producer`, `event-type` and `correlation-id` give those values. All other request parameters are properties.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 step 1, UC-002 BR-018  

## OQ-331: Does the system still compare two producer names?

**Element:** UC-002 BR-016  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

BR-016, A2 and A10 name a field `producer` of the event and a request parameter. With the request form of OQ-330, a request gives one producer name only. So A10 cannot occur.

**Answer:** The request parameter `producer` is the only producer name. This follows from the answer to OQ-330.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 BR-016, UC-002 A2  

## OQ-332: How does the system read an occurred time without a time zone?

**Element:** UC-002 BR-002  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

An ISO 8601 date and time can have no zone. Readings: (a) the system rejects it; (b) the system reads it as UTC.

**Answer:** The system reads it as UTC.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 BR-002  

## OQ-333: What does the system do with an empty correlation identity?

**Element:** UC-002 A12  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

The specification does not name an empty or blank correlation identity. Readings: (a) the system rejects it; (b) the system treats it as not given.

**Answer:** The system rejects it and names the field.  
**Answered by:** Corneil du Plessis, 2026-12-11  
**Resolved in:** UC-002 BR-002, UC-002 A12  

## OQ-334: What does the system do with a parameter that a request gives two times?

**Element:** UC-002 A3  
**Raised by:** /use-case-implement, 2026-12-11  
**Blocking:** No  
**Status:** Resolved  

With the request form of OQ-330, each parameter value is a string. A request can give one property two times. Readings: (a) the system rejects it with A3; (b) the system joins the values; (c) the system uses one of the values. The code follows reading (a). Confirm or change it.

**Answer:** A request parameter that occurs twice is seen as a list. If it is one of the known values like correlation-id then multiple values is an error. if it is to become a property then the property values becomes a comma separated string.  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-003, UC-002 BR-018, UC-002 A12  

## OQ-335: Where can the system read a schema from, and what happens when it cannot?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-spec, 2026-12-12  
**Blocking:** No  
**Status:** Resolved  

The property `schema` can give a URI. Readings of the URI schemes: (a) `classpath`, `file` and `https`; (b) `classpath` and `file` only; (c) `https` only. Readings of a document that the system cannot read: (a) the entry is not valid; (b) the system falls back to a JSON Schema.

**Answer:** The schemes are `classpath`, `file` and `https`. A document that the system cannot read or that is not a valid JSON Schema makes the entry not valid, and the system does not start.  
**Answered by:** Corneil du Plessis, 2026-12-12  
**Resolved in:** UC-001 BR-019  

## OQ-336: How does the system tell a URI from an inline schema?

**Element:** UC-001 BR-019  
**Raised by:** /use-case-spec, 2026-12-12  
**Blocking:** No  
**Status:** Resolved  

Readings: (a) a string is a URI and an object is a schema; (b) a string is first a URI, and a string that is not a URI is the text of a schema.

**Answer:** An object is a JSON Schema. A string is tried as a URI. A string that is not a URI is parsed as the text of a JSON Schema.  
**Answered by:** Corneil du Plessis, 2026-12-12  
**Resolved in:** UC-001 BR-019  

## OQ-337: How does the system join the values of a property that contain a comma?

**Element:** UC-002 BR-003  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system joins the values in the order of the request, with a comma and no space. It does not escape a comma in a value.  

A request can give a property two times or more (OQ-334). A value can contain a comma. Then a subscriber cannot separate the values again. Readings: (a) the system does not escape a comma; (b) the system escapes a comma in a value; (c) the system rejects a value with a comma when the property occurs two times or more.

**Answer:** The system rejects the event with A12 and names the property, when a property occurs two times or more and one of its values contains a comma.  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-003, UC-002 A12  

## OQ-338: Which outcome does the observability record get for an unknown event type or version?

**Element:** UC-001 A9  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The outcome is INVALID_INPUT.  

A request can name an event type or a version that the registry does not hold. BR-018 has no outcome for a result that is not found. Readings: (a) INVALID_INPUT; (b) SUCCESS, because the system ends normally; (c) a new outcome NOT_FOUND.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 A9, UC-001 BR-018  

## OQ-339: What does the system do with a value of schema or versions that it does not know?

**Element:** UC-001 BR-024  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A value of `schema` other than `true`, or of `versions` other than `all`, has no effect.  

A request can give `schema=false`, `schema=yes` or `versions=latest`. Readings: (a) the value has no effect; (b) the system rejects the request as input that is not valid.

**Answer:** schema=false results in response that doesn't include schema.  
versions with value other than all should be rejected with invalid input.  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 BR-024, UC-001 A10  

## OQ-340: In which form does the response give a period?

**Element:** UC-001 BR-024  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The response gives the retention, the maximum age and the acknowledgement timeout as ISO 8601 durations, as the application resource does (BR-019).  

Readings: (a) ISO 8601 durations, for example `P30D`; (b) a number of seconds; (c) a number of milliseconds.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 BR-024  

## OQ-341: What does the response give for the schema of an event type without a schema?

**Element:** UC-001 BR-024  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** When the request has `schema=true` and the event type has no schema, the response has no schema.  

Readings: (a) the response has no property `schema`; (b) the response has the property `schema` with the value null.

**Answer:** The event-type response schema will be null unless schema is true and the schema is present in the registry. The event-type response should not render null values.  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 BR-024  

## OQ-342: What does the system do with a value of schema other than true or false?

**Element:** UC-001 BR-024  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A value of `schema` other than `true` or `false` has the same effect as `schema=false`. The response has no schema.  

The answer to OQ-339 decides `schema=false` and a value of `versions` other than `all`. It does not decide a value such as `schema=yes`. Readings: (a) the value has the same effect as `schema=false`; (b) the system rejects the request as input that is not valid (A10), as for `versions`.

**Answer:** A value that cannot be converted to a boolean will result in a failure  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 BR-024, UC-001 A10  

## OQ-350: Does the system reject a request parameter with a percent code that is not valid before the checks of BR-016?

**Element:** UC-002 BR-016  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system rejects the request with A12 while it reads the request parameters, before the first check of BR-016.  

A coverage audit found that the code rejects such a request before the check order of BR-016. The specification did not state it. Readings: (a) the system rejects it with A12 before the checks; (b) the system rejects it with A12 at the check of the form of a field; (c) the system reads the parameter as plain text.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-016, UC-002 A12  

## OQ-351: Does the year of an occurred time have to be from 0 to 9999?

**Element:** UC-002 BR-002  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The year of an occurred time is from 0 to 9999. The system rejects a different year with A12, because the event index accepts a year of four digits only.  

A coverage audit found that the code rejects an occurred time with a year outside this range. ISO 8601 permits a longer year. Readings: (a) the system rejects the event with A12; (b) the system accepts the event, and the event index does not hold it.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-002, UC-002 A12  

## OQ-352: Is a payload with a JSON member name that occurs two times not valid?

**Element:** UC-002 BR-017  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A payload that gives a member name two times in one JSON object is not valid. The system rejects the event with A11, because the event index refuses such a document.  

A coverage audit found that the code rejects such a payload. The specification did not state it. Readings: (a) the system rejects the event with A11; (b) the system accepts the event, and the event index does not hold it.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-017, UC-002 A11  

## OQ-353: Does the topic of an event type hold the full name or the short name?

**Element:** Entity: EVENT_TYPE.topic  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  

The attribute table says the topic is the full name, including its namespace. UC-001 BR-004 and BR-024 now say that the registry, the application resource and the response keep the short name. The system adds the tenant and the namespace only when it gives a topic to Pulsar.

**Answer:** The topic in the JSON and in the event type response stays without the namespace. The system adds the namespace from the global configuration only when it gives the topic to Pulsar.  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** Entity: EVENT_TYPE.topic, UC-001 BR-004  

## OQ-354: Are `version` and `versions=all` valid together on one event type?

**Element:** UC-001 BR-024  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The request is not valid (A10), because one request cannot ask for one version and for all versions.  

The user said that `versions=all` also works for the request for one event type. The specification already had `version` to select one version. Readings: (a) not valid together; (b) `versions=all` wins; (c) `version` wins.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-001 A10, UC-001 BR-024  

## OQ-355: Is a request parameter for a field that the system sets rejected?

**Element:** UC-002 BR-018  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** A request parameter `event-id`, `event-version`, `published-at`, `ingested-at`, `properties` or `payload` is not valid (A4). Two parameters that give the same property name after the conversion to lower camel case are one property, and the values join with commas (BR-003).  

The user said that a request parameter with the kebab case name of an event field is that field, and that each other parameter becomes a property in lower camel case. Some fields cannot come from the producer. Readings: (a) reject the parameter; (b) ignore it; (c) treat it as a property.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-14  
**Resolved in:** UC-002 BR-018, UC-002 A4  

## OQ-356: Does each run of UC-008 read the last N messages of a topic, or always the last 2?

**Element:** UC-008 BR-008  
**Raised by:** /use-case-spec, 2026-12-14  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** Each run reads the last N messages of each topic, with the same N as the map. N is 2 by default.  

The user said that the number of events tracked for the calculation of the ingestion duration is 2 by default and can be configured globally. BR-008 also said that each run reads the last 2 messages of each topic. Readings: (a) the run reads the last N messages; (b) the run always reads the last 2 messages and only the map holds N.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-15  
**Resolved in:** UC-008 BR-008  

## OQ-357: What happens to other listeners of a subscription that a registration recreates?

**Element:** UC-004 BR-004  
**Raised by:** /use-case-spec, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The system deletes the subscription and creates it again at the age, and sends the audit record with the change type CREATE. A listener with the same subscription name continues on the new subscription.  

The user said that the Subscriber can ask to recreate the subscriptions when the listener starts, and that the default is to use the existing subscription as it is. Listeners with the same subscriber name and the same query share one subscription (BR-003). A deletion can affect them. Readings: (a) the system deletes the subscription and the other listeners continue on the new one; (b) the system rejects the recreation while another listener uses the subscription; (c) the recreation applies to the listener that asks only.

**Answer:** A DELETE and a CREATE will be sent with a re-creation.  
Existing listeners with same name will continue with the same subscription.  
**Answered by:** Corneil du Plessis, 2026-12-15  
  
**Resolved in:** UC-004 A12, UC-004 BR-004, UC-004 BR-023  

## OQ-358: How does the system send the audit record, when its field names have hyphens?

**Element:** UC-004 BR-023  
**Raised by:** /use-case-implement, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library sends the audit record as a JSON string with the schema STRING. The sink of the audit topic has `schemaEnable: false`. The other sinks keep `schemaEnable: true`.  

The audit record uses the names `change-type`, `event-subscription`, `event-types` and `correlation-id`. A JSON schema of Avro does not permit a hyphen in a name, so the sink cannot read the record with a schema. The design note sets `schemaEnable: true` for each sink. Readings: (a) the audit topic has no schema, the library sends the record as a JSON string and the sink of the audit topic has `schemaEnable: false`; (b) the names in the index and in the record change to names without a hyphen.

The first answer, by Corneil du Plessis on 2026-12-15, was: all attribute names should be converted to camelCase before sending to audit topics. UC-004 BR-023 took it in. The answer below replaces it.

**Answer:** the attribute names in messages to topics that are kebab-case should be changed to snake_case.  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 BR-023    

## OQ-359: What does the retry limit count?

**Element:** UC-004 BR-008  
**Raised by:** /use-case-implement, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The first call does not count. A retry limit of 3 gives 4 calls in total, and the event delivery with the status DEAD_LETTERED has the attempt number 4.  

BR-008 says that the system tries again until the retry limit of the event type. The text does not say if the first call counts. Readings: (a) the first call and then up to the retry limit of retries, so a limit of 3 gives 4 calls; (b) a limit of 3 gives 3 calls in total.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-15  
**Resolved in:** UC-004 BR-008  


## OQ-360: What happens to a message that is not a valid event?

**Element:** UC-004 step 6  
**Raised by:** /use-case-implement, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library moves the message to the dead-letter topic, acknowledges it, logs an error and publishes an observability record with the outcome FAILED. It creates no event delivery.  

A11 handles an event type that the registry does not hold. No flow handles a message in the event log that has no readable event, for example a message that another program published. The event delivery needs an event identity, which such a message does not have. Readings: (a) the library moves the message to the dead-letter topic, acknowledges it and logs an error, with no event delivery; (b) the library stops the listener; (c) the library acknowledges the message and logs an error.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-15  
**Resolved in:** UC-004 A13  


## OQ-361: Which type of subscription do listeners that share a subscription use?

**Element:** UC-004 BR-003  
**Raised by:** /use-case-implement, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The library uses a failover subscription. One listener of a subscription receives the events in order, and another takes over when it stops.  

BR-003 says that listeners with the same subscriber name and the same query share the subscription and its events. BR-005 says that the function receives the events in the order of the subscription. A shared Pulsar subscription splits the events between the listeners and does not keep the order. Readings: (a) a failover subscription: one listener receives the events, the others wait and take over; (b) a shared subscription: the listeners split the events, without order.

**Answer:** A shared subscription.  
**Answered by:** Corneil du Plessis, 2026-12-15  
**Resolved in:** UC-004 BR-003, UC-004 BR-005  

## OQ-362: Is the subscriber name of the marker required?

**Element:** UC-004 BR-027  
**Raised by:** /use-case-spec, 2026-12-15  
**Blocking:** No  
**Status:** Resolved  
**Assumed:** The subscriber name is the main value of the marker and has no default. A marker without it is not valid (A1).  

The request says that the main value of the marker is the subscriber name. BR-018 requires a subscriber name in each registration. A default name, for example the name of the function, is also possible. The use case takes the safer reading, so two functions never share a subscription by chance (BR-003).

**Answer:** The subscriber name is the first argument of the annotation and thus the 'default' argument but it is always required. All the other arguments are optional and should be named when used. The EventListenerService will stop configuration of an annotation doesn't have a topic or one or more eventTypes  
**Answered by:** Corneil du Plessis, 2026-12-15  
**Resolved in:** UC-004 BR-027  

## OQ-363: Does each message get a processing record, or only an event that passes the criteria?

**Element:** UC-004 BR-017  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** Only an event that passes the type and the criteria gets a processing record. A10 and A13 give a FAILED record of the expression or of the delivery.  

BR-017 requires a record for "the processing of an event". The library records the processing only when the event goes to the registered function. A message that gets IGNORED (step 7), UNKNOWN (A11), a dead letter after an expression error (A10) or a dead letter because it is not an event (A13) gets no processing record. BR-024 calls the A10 and A13 dead letters a delivery failure. Readings: (a) each message gets one processing record, with FAILED for the A10 and A13 dead letters; (b) only an event that goes to the function gets one, and BR-017 says so.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 BR-017, UC-004 A13  

## OQ-364: Does the limit of 1,000 live queries for each instance apply to the library?

**Element:** NFR-006  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The library has no limit of its own. Each listener uses one virtual thread and one Pulsar consumer.  

NFR-006 says that one query service instance holds 1,000 live queries. UC-004 links NFR-006, but in UC-004 the library of the Subscriber holds the listeners, not the query service. No test shows 1,000 listeners in one instance. Readings: (a) the limit applies to the library, and a load test shows it; (b) the limit applies to the query service only, and UC-004 does not link NFR-006.

**Answer:** Confirmed. NFR-006 does not apply to the library. It is Deferred until a query service runs apart from the library, and UC-004 does not link it.  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** NFR-006  

## OQ-365: Can the marker give the subscriber name with a second, named value?

**Element:** UC-004 BR-027  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The marker has the named value `subscriber` as a second name of the main value. A marker that gives two different names is not valid (A1).  

BR-027 says that the subscriber name is the main value of the marker. The marker also has the named value `subscriber`, and the library rejects a marker with two different names. BR-027 does not state this value or this rejection. Readings: (a) BR-027 states the second name and the rejection; (b) the marker has the main value only, and the library removes `subscriber`.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 BR-027  

## OQ-366: Does the library create the topics, the indexes and the sinks at start?

**Element:** UC-004 BR-025  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The library uses the start of the `core` module. So it creates the missing indexes, topics and sinks of UC-001 at start.  

BR-025 says that the library loads and checks its copy of the registry. BR-014 limits the library to its own subscription and to the status, dead-letter and audit topics. Pre-2 and Pre-3 say that UC-001 creates the topics. But the library also does the setup of UC-001 steps 6 to 8 at start. Readings: (a) BR-025 and BR-014 state that the library also does this setup; (b) the library does not do the setup, and only the service does it.

**Answer:** There should be a configuration class specifically for invoking the check/creation of topics. This can be explicitly included where needed.  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 BR-025  

## OQ-367: What does the listener do with an event version that the registry does not hold?

**Element:** UC-004 A11  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The listener uses the latest version of the event type in the registry copy.  

A11 covers an event type that the registry copy does not hold. No flow or rule covers a known event type with an unknown version. BR-025 says that each entry has the version 1, so this occurs only when the copies of the library and the service come from different releases. Readings: (a) the listener uses the latest version of the event type; (b) the listener handles it as A11, with the status UNKNOWN.

**Answer:** Confirmed  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 BR-025  

## OQ-368: Does the listener publish the event delivery before or after it acknowledges the message?

**Element:** UC-004 step 10  
**Raised by:** /use-case-coverage, 2026-12-16  
**Blocking:** Yes  
**Status:** Resolved  
**Assumed:** The listener publishes the event delivery first, and then acknowledges the message.  

Step 10 says that the system acknowledges the message and creates an event delivery, in this order. The library publishes the event delivery first. When Pulsar refuses the delivery, the message is not yet acknowledged, so the listener does not lose the delivery (A6, BR-016). Readings: (a) the delivery comes before the acknowledgement, and step 10 says so; (b) the acknowledgement comes first, as step 10 says now, and the library changes the order.

**Answer:** The listener publishes the event delivery first, and then acknowledges the message.  
**Answered by:** Corneil du Plessis, 2026-12-16  
**Resolved in:** UC-004 step 7, UC-004 step 10, UC-004 A3, UC-004 A4, UC-004 A10, UC-004 A11, UC-004 BR-012  
