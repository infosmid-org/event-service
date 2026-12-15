# Use Case: Manage Stale Subscriptions and Message Retention

## Overview

**Use Case ID:** UC-006  
**Use Case Name:** Manage Stale Subscriptions and Message Retention  
**Primary Actor:** Platform Operator  
**Goal:** Remove the subscriptions that no reader uses. Change the event type overrides of the retention and the stale period. The cluster then keeps no unused subscription and no message longer than its policy permits. Show the estimated growth of the index and warn when it can exceed the configured amount  
**Trigger:** Platform Operator starts a review of the subscriptions and the retention  
**Status:** Draft  

**Requirements:** [FR-004, FR-005, FR-007, FR-008, FR-114, FR-115, FR-116, FR-117, FR-124, FR-125, FR-128, NFR-008, C-005, C-017, C-020](../requirements.md)  
**Layers:** Service

UC-006 is one maintenance goal of the Platform Operator, the upkeep of what the cluster keeps (subscriptions and messages), and not two use cases.

## Preconditions

- Platform Operator is authenticated
- Every query of UC-003 and UC-004 has a durable subscription. The Subscriber name and a fingerprint of the criteria give its name. The subscription carries its query identity and its Subscriber identity
- The global stale period, the global retention and the global message deletion of the 'regulated' namespace are configuration properties of the application. The Platform Operator sets them in the configuration, outside this use case. The application applies them at the next start or reload (FR-114, FR-116, FR-117)
- An event type may override the stale period (FR-114) and the retention with a smaller value (FR-116, UC-001 BR-012)
- The event log namespace and the 'regulated' namespace exist (UC-001)
- The amount of index data is configured as a global value

## Main Success Scenario

1. Platform Operator asks for the subscriptions of the queries.
2. System lists each subscription. The list shows the topic, the query identity, the Subscriber identity and the time of the last activity. It also shows whether a reader is attached and the number of messages that the Subscriber has not acknowledged. It marks the subscriptions that were idle longer than their stale period.
3. Platform Operator selects the stale subscriptions to delete.
4. System checks each selected subscription. It checks that the subscription belongs to a query, that no reader is attached and that it is still idle longer than its stale period. It skips each subscription that fails a check (A2, A3).
5. System deletes each subscription that passed the checks, with its unacknowledged messages. After each deletion completes, it sends the audit record with the change type DELETE (UC-003 BR-015, BR-005). When it cannot send the record, the request fails (A10). When a deletion fails, it logs the error and continues with the next subscription (A7).
6. Platform Operator asks for the retention, the message deletion and the stale periods.
7. System lists the global values from the configuration and the overrides. It lists the retention, the message deletion and the stale period of the 'regulated' namespace. It lists the global stale period and the overrides of the event types for the stale period and the retention. It marks the overrides that the Platform Operator can change.
8. Platform Operator changes any event type override of the stale period or of the retention.
9. System checks the new override against the global values and the rules of the namespace. The override takes precedence for that event type. The change needs no check of the owner. The system writes a new version of the event type under an optimistic lock. It sends the audit record with the change type UPDATE (UC-001 BR-016, BR-010). When it cannot send the record, the request fails (A11).
10. System removes each stale subscription that no reader uses once each day, as steps 4 and 5 say. It sends the audit record with the change type TIMEOUT (BR-009).
11. Platform Operator asks for the index capacity.
12. System asks Elasticsearch for the amount of index data and the latest ingestion time. It updates the estimate of the growth and compares it with the configured amount of index data (BR-008).
13. System shows the current amount, the estimate and the latest ingestion time. It shows each duration as a number in the unit of its largest magnitude. The use case changes no index data.

## Alternative Flows

### A1: No Subscription Is Stale

**Trigger:** No subscription has been idle longer than its stale period (step 2)  
**Flow:**

1. System tells that no subscription is stale.
2. Use case continues at step 6.

### A2: Subscription Is Still in Use

**Trigger:** A reader is attached to a selected subscription, or the subscription has had activity within its stale period since the listing (step 4)  
**Flow:**

1. System keeps the subscription and names the reader or the activity that keeps it in use.
2. Use case continues at step 5 for the other selected subscriptions, or at step 6 when none is left.

### A3: Subscription Does Not Belong to a Query

**Trigger:** A selected subscription is not the subscription of a query, such as the subscription of the sink (step 4)  
**Flow:**

1. System refuses to delete it and names the owner of the subscription.
2. Use case continues at step 5 for the other selected subscriptions, or at step 6 when none is left.

### A4: Subscriber Resumes After the Deletion

**Trigger:** A Subscriber sends the query again after the system deleted its subscription (step 5)  
**Flow:**

1. System creates a new subscription for the query as UC-003 or UC-004 describes, and sends the audit record with the change type RE-ESTABLISH (UC-003 BR-015). The messages that the deleted subscription had not acknowledged are gone with it and the new subscription does not receive them as unacknowledged messages. The event log keeps the events, so the Subscriber fetches them again from the position that its new query gives.
2. Use case ends.

### A5: Estimated Growth Exceeds the Configured Amount

**Trigger:** The estimated growth of the index data can exceed the configured amount (step 12)  
**Flow:**

1. System warns the Platform Operator. The warning names the configured amount, the current amount and the estimate as a duration.
2. Use case continues at step 13.

### A6: New Value Is Refused

**Trigger:** The rules of the namespace or Pulsar refuse the new override (step 9)  
**Flow:**

1. System reports an error that names the value and the reason, and changes nothing.
2. Use case ends.

### A7: Deletion Fails

**Trigger:** The system cannot delete a subscription (step 5)  
**Flow:**

1. System logs the error and keeps the subscription.
2. Use case continues at step 5 with the next subscription, or at step 6 when none is left.

### A8: Event Type Changed at the Same Time

**Trigger:** Another change of the event type was written since the system loaded it (step 9)  
**Flow:**

1. System rejects the change, writes nothing and shows the current registry entry.
2. Use case ends.

### A9: Index Is Not Available

**Trigger:** Elasticsearch does not answer (step 12)  
**Flow:**

1. System reports that it cannot reach the index and shows no estimate.
2. Use case ends.

### A10: Audit Record Cannot Be Sent for a Deletion

**Trigger:** The system cannot send the audit record of a deletion (step 5)  
**Flow:**

1. System deletes no further subscription. The whole request fails.
2. System tells Platform Operator that the request failed and names the subscription.
3. Use case ends.

### A11: Audit Record Cannot Be Sent for an Override

**Trigger:** The system cannot send the audit record of the change of an override (step 9)  
**Flow:**

1. System rolls back the new version. The whole request fails.
2. System tells Platform Operator that the change was not made.
3. Use case ends.

## Postconditions

### Success Postconditions

- The system holds none of the stale and unused subscriptions that the Platform Operator selected and that passed the checks. It holds none of their unacknowledged messages
- Each deleted subscription has an audit record
- A new event type override takes precedence over the global value for its own event type
- Each deletion of a subscription and each change of an event type override has an audit record. A change of a global value is a change of the configuration and has no record of the system (BR-005)
- The Platform Operator sees the current amount, the estimate and the latest ingestion time of the index data on request. The Platform Operator gets a warning when the estimate can exceed the configured amount

### Failure Postconditions

- The system never deletes a subscription to which a reader is attached
- The system never deletes a subscription of the sink or of another component
- The system never changes the retention or the message deletion of a topic in the event log namespace
- The system never changes an event type override without its audit record. When the system cannot send the record of a deleted subscription, it reports the subscription (A10)
- The system never deletes an event of the event log before the retention of its topic ends
- The system deletes no index data to stay within the configured amount

## Business Rules

### BR-001: Stale Subscription

A subscription is idle when no reader (Subscriber or listener) is attached to it and it has had no activity. It is stale when it belongs to a query and has been idle longer than its stale period (FR-115). A Subscriber that never returned after UC-003 and a listener that never unregistered (UC-004) leave such subscriptions.

### BR-002: Event Log Is Not Changed

The event log namespace has a configured maximum retention and is never unlimited (UC-001 BR-007, OQ-172). Platform Operator cannot change the retention or the message deletion of its topics. The system never deletes an event of the event log before the retention of its topic ends (FR-004, FR-005, FR-008). Only the 'regulated' namespace takes its own retention and message deletion (C-017). The status topics are cleaned up after the copy to the index is confirmed (UC-008 BR-005), not by this use case.

### BR-003: Delete Only Unused Subscriptions

The system deletes a subscription only when no reader is attached to it.

### BR-004: Global Values for the Regulated Namespace

The retention, the message deletion and the stale period of the 'regulated' namespace are global values that apply to all its topics (C-017, FR-116, FR-117). They are configuration properties of the application. The Platform Operator changes them in the configuration and not through an API call. The application applies them at the next start or reload (OQ-223). An event type can lower the retention (FR-116) and can override the stale period (FR-117) in the 'regulated' namespace, as in the other namespaces (OQ-151). The Platform Operator sets no value for a single topic. Event Owner changes an override of its event type through UC-001 (BR-012). Platform Operator can change any override here as well, without a check of the owner (OQ-232). The change uses an optimistic lock, so a change at the same time fails (A8, OQ-198, OQ-218).

### BR-005: Record of the Change

The system sends an audit record for every deletion of a subscription and for every change of an event type override. The actor of each record is `system`. The use case keeps no identity of the Platform Operator (OQ-230). When the system cannot send the record, the whole request fails (OQ-229, UC-001 BR-017). The daily removal of BR-009 then logs the error. The record of a deletion is sent to the subscription change index with the change type DELETE or TIMEOUT (FR-125, OQ-199). The record of a change of an override is the audit record of the event type with the change type UPDATE (FR-124). The global values of the 'regulated' namespace are configuration properties of the application, and the namespaces are configured in Pulsar. A change of them is a change of the configuration, and the system records none (OQ-219, OQ-223).

### BR-006: Stale Period

The stale period is a global value. An event type can override it (FR-114). The stale period of a subscription to a topic of the 'regulated' namespace is the global value of that namespace. The event type of the query can override it (FR-117). A subscription whose query names several event types takes the longest of their stale periods (OQ-150). An event type override applies to the 'regulated' namespace as to the other namespaces (OQ-151).

### BR-007: Unacknowledged Messages Go With the Subscription

When the system deletes a subscription, its unacknowledged messages are deleted with it. The event log keeps the events.

### BR-008: Index Capacity

A global configuration gives the amount of index data (NFR-008). The request of Platform Operator causes a query to Elasticsearch. The query updates the estimate and the latest ingestion time (OQ-228). The system calculates the estimate as a duration and shows it in the unit of its largest magnitude (OQ-231, OQ-245). It warns when the estimate can exceed the configured amount. The request does not delete data.

### BR-009: Daily Removal of Stale Subscriptions

Once each day the system removes each stale subscription that no reader uses, by the checks of step 4. It does not wait for a selection of Platform Operator. It sends the audit record with the change type TIMEOUT. (OQ-212).

### BR-010: Observability Record

The system publishes one observability record for each execution of this use case, with Micrometer (FR-128, C-020). The record holds the timestamp, the duration and the outcome. The outcome is SUCCESS when the execution ends normally. It is FAILED when a method catches an exception. The daily removal of BR-009 has its own record (OQ-240, OQ-241).
