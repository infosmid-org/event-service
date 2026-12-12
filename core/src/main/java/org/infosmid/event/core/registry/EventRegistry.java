package org.infosmid.event.core.registry;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The event types in memory. The registry does not change after the load. */
public final class EventRegistry {

    private final Map<String, EventType> eventTypes;

    public EventRegistry(List<EventType> eventTypes) {
        var byName = new LinkedHashMap<String, EventType>();
        eventTypes.forEach(eventType -> byName.put(eventType.name(), eventType));
        this.eventTypes = byName;
    }

    /** Gives all event types, in the sequence of the application resource. */
    public List<EventType> eventTypes() {
        return List.copyOf(eventTypes.values());
    }

    public Optional<EventType> find(String name) {
        return Optional.ofNullable(eventTypes.get(name));
    }

    /** Gives the retention that each topic of the registry needs. */
    public Map<String, Duration> topicRetentions() {
        var retentions = new LinkedHashMap<String, Duration>();
        // UC-001 BR-010: A shared topic has the largest retention of its event types.
        eventTypes.values().forEach(eventType -> retentions.merge(eventType.topic(),
                eventType.retention(), (a, b) -> a.compareTo(b) >= 0 ? a : b));
        return retentions;
    }
}
