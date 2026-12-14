package org.infosmid.event.registry;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.networknt.schema.Schema;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.jspecify.annotations.Nullable;

/** The event types in memory. The registry does not change after the load. */
public final class EventRegistryLocal implements EventRegistry {

    private final Map<String, List<EventType>> eventTypes;

    private final Map<EventType, Schema> schemas = new HashMap<>();

    public EventRegistryLocal(List<EventType> eventTypes) {
        var byName = new LinkedHashMap<String, List<EventType>>();
        eventTypes.forEach(eventType -> byName
                .computeIfAbsent(eventType.name(), name -> new ArrayList<>()).add(eventType));
        byName.replaceAll((name, versions) -> versions.stream()
                .sorted(Comparator.comparingInt(EventType::version)).toList());
        this.eventTypes = byName;
        // UC-001 BR-019: The registry keeps the parsed schema of each event type that has one.
        eventTypes.forEach(eventType -> {
            if (eventType.schema() != null) {
                schemas.put(eventType, SchemaCheck.compile(eventType.schema()));
            }
        });
    }

    // UC-001 BR-019: A publish asks the registry for the parsed schema (UC-002 BR-017).
    @Override
    public @Nullable Schema parsedSchema(EventType eventType) {
        return schemas.get(eventType);
    }

    /** Gives the event types in the sequence of the application resource. */
    @Override
    public List<EventType> eventTypes(boolean allVersions) {
        // UC-001 BR-024: The latest version is the version with the highest number.
        return eventTypes.values().stream()
                .flatMap(versions -> allVersions ? versions.stream()
                        : Stream.of(versions.getLast()))
                .toList();
    }

    // UC-001 BR-024: For one event type, the registry gives each version.
    @Override
    public List<EventType> find(String name) {
        return eventTypes.getOrDefault(name, List.of());
    }

    /** Gives the retention that each topic of the registry needs. */
    @Override
    public Map<String, Duration> topicRetentions() {
        var retentions = new LinkedHashMap<String, Duration>();
        // UC-001 BR-010: A shared topic has the largest retention of its event types.
        eventTypes.values().stream().flatMap(List::stream).forEach(eventType -> retentions.merge(eventType.topic(),
                eventType.retention(), (a, b) -> a.compareTo(b) >= 0 ? a : b));
        return retentions;
    }
}
