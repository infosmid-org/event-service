package org.infosmid.event.service;

import java.util.List;
import java.util.Map;

/**
 * An event as the event producer sends it, before a check. A list holds each value that
 * the request gives for one name. An empty list means that the request gives none.
 *
 * @param eventType     the values of the event type
 * @param producer      the values of the producer name
 * @param correlationId the values of the correlation identity
 * @param occurredAt    the values of the occurred time
 * @param properties    the values of each property
 * @param payload       the bytes of the payload. An empty array means no payload
 */
public record PublishRequest(
        List<String> eventType,
        List<String> producer,
        List<String> correlationId,
        List<String> occurredAt,
        Map<String, List<String>> properties,
        byte[] payload) {
}
