package org.infosmid.event.service;

import java.util.List;

import org.infosmid.event.model.EventType;

/**
 * The result of a request for one event type (UC-001 A8).
 *
 * @param allVersions {@code true} when the request asked for each version
 * @param eventTypes  the event types to show, with the schema only when the request asked for it
 */
public record EventTypeLookup(boolean allVersions, List<EventType> eventTypes) {
}
