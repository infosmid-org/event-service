package org.infosmid.event.model;

import java.time.Duration;

import org.jspecify.annotations.Nullable;

/**
 * One registry entry with the global values applied. See the entity {@code EVENT_TYPE}.
 *
 * @param name       the name of the event type
 * @param version    the version of the registration
 * @param topic      the short name of the topic, without a tenant and a namespace (UC-001 BR-004)
 * @param owner      the name of the event owner
 * @param retention  the retention of the events
 * @param maxAge     the largest age of a query
 * @param maxRetry   the retry limit of the registered function
 * @param ackTimeout the acknowledgement timeout of a listener
 * @param schema     the JSON Schema of the payload, or {@code null} when the entry has none
 */
public record EventType(
        String name,
        int version,
        String topic,
        String owner,
        Duration retention,
        Duration maxAge,
        int maxRetry,
        Duration ackTimeout,
        @Nullable String schema) {
}
