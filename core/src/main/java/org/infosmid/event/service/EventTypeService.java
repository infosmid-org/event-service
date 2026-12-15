package org.infosmid.event.service;

import java.util.Comparator;
import java.util.List;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.EventTypeNotFoundException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Reads the event registry. The caller checks and converts the request parameters, and passes
 * the converted values.
 */
@Service
public class EventTypeService {

    private static final String LIST = "event.registry.list";
    private static final String GET = "event.registry.get";

    private final EventRegistry registry;
    private final ObservationRegistry observations;

    public EventTypeService(EventRegistry registry, ObservationRegistry observations) {
        this.registry = registry;
        this.observations = observations;
    }

    /**
     * UC-001 steps 9 and 10, and A7: lists the event types, without the schema.
     *
     * @param allVersions {@code true} for each version of each event type, otherwise the latest
     *                    version only. {@code null} means {@code false}
     */
    // UC-001 BR-013: A request for the list changes nothing.
    public List<EventType> list(@Nullable Boolean allVersions) {
        return Outcome.observe(observations, LIST, () -> {
            // UC-001 BR-024: The list never gives the schema.
            return registry.eventTypes(Boolean.TRUE.equals(allVersions)).stream()
                    .map(EventTypeService::withoutSchema).toList();
        });
    }

    /**
     * UC-001 A8 and A9: lists one event type. The result holds each version when
     * {@code allVersions} is true, the given version, or the latest version.
     *
     * @param eventName     the name of the event type
     * @param version       the version to show, or {@code null} for the latest version
     * @param allVersions   {@code true} for each version. {@code null} means {@code false}
     * @param includeSchema {@code true} to include the schema. {@code null} means {@code false}
     * @throws EventTypeNotFoundException when the registry holds no such event type or version (A9)
     */
    // UC-001 BR-013: A request for one event type changes nothing.
    public List<EventType> listEventType(String eventName, @Nullable Integer version,
            @Nullable Boolean allVersions, @Nullable Boolean includeSchema) {
        return Outcome.observe(observations, GET, () -> {
            // UC-001 BR-024: For one event type, the registry gives each version.
            var found = registry.find(eventName);
            if (found.isEmpty()) {
                throw new EventTypeNotFoundException(eventName, version);
            }
            List<EventType> shown;
            if (Boolean.TRUE.equals(allVersions)) {
                shown = found;
            } else if (version != null) {
                shown = found.stream().filter(e -> e.version() == version).limit(1).toList();
                if (shown.isEmpty()) {
                    throw new EventTypeNotFoundException(eventName, version);
                }
            } else {
                // UC-001 BR-024: The latest version has the highest number.
                shown = List.of(found.stream()
                        .max(Comparator.comparingInt(EventType::version)).get());
            }
            var withSchema = Boolean.TRUE.equals(includeSchema);
            return shown.stream().map(e -> withSchema ? e : withoutSchema(e)).toList();
        });
    }

    private static EventType withoutSchema(EventType e) {
        return new EventType(e.name(), e.version(), e.topic(), e.owner(), e.retention(),
                e.maxAge(), e.maxRetry(), e.ackTimeout(), null);
    }
}
