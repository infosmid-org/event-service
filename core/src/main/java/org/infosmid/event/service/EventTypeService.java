package org.infosmid.event.service;

import java.util.List;
import java.util.Locale;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.EventTypeNotFoundException;
import org.infosmid.event.model.InvalidRequestParameterException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Reads the event registry. */
@Service
public class EventTypeService {

    private final EventRegistry registry;
    private final ObservationRegistry observations;

    public EventTypeService(EventRegistry registry, ObservationRegistry observations) {
        this.registry = registry;
        this.observations = observations;
    }

    /**
     * UC-001 steps 9 and 10, and A7: lists the event types, without the schema.
     *
     * @param versions the value of the request parameter {@code versions}, or {@code null}
     * @throws org.infosmid.event.model.InvalidRequestParameterException when {@code versions} is not {@code all} (A10)
     */
    // UC-001 BR-013: A request for the list changes nothing.
    public List<EventType> list(@Nullable String versions) {
        return Outcome.observe(observations, "event.registry.list", () -> {
            var all = allVersions(versions);
            // UC-001 BR-024: The list never gives the schema.
            return registry.eventTypes(all).stream().map(EventTypeService::withoutSchema)
                    .toList();
        });
    }

    /**
     * UC-001 A8, A9 and A10: gives one event type.
     *
     * @param name     the name of the event type
     * @param version  the value of the request parameter {@code version}, or {@code null}
     * @param versions the value of the request parameter {@code versions}, or {@code null}
     * @param schema   the value of the request parameter {@code schema}, or {@code null}
     * @throws org.infosmid.event.model.InvalidRequestParameterException when a request parameter is not valid (A10)
     * @throws org.infosmid.event.model.EventTypeNotFoundException       when the registry holds no such event type or version (A9)
     */
    // UC-001 BR-013: A request for one event type changes nothing.
    public EventTypeLookup get(String name, @Nullable String version, @Nullable String versions,
            @Nullable String schema) {
        return Outcome.observe(observations, "event.registry.get", () -> {
            // UC-001 BR-024: The request parameters version and versions do not occur together.
            if (version != null && versions != null) {
                throw new InvalidRequestParameterException(
                        "The request parameters 'version' and 'versions' do not occur together.");
            }
            var all = allVersions(versions);
            var number = version(version);
            var withSchema = schema(schema);
            // UC-001 BR-024: For one event type, the registry gives each version.
            var found = registry.find(name);
            if (found.isEmpty()) {
                throw new EventTypeNotFoundException(name, number);
            }
            List<EventType> shown;
            if (all) {
                shown = found;
            } else if (number != null) {
                shown = found.stream().filter(e -> e.version() == number).limit(1).toList();
                if (shown.isEmpty()) {
                    throw new EventTypeNotFoundException(name, number);
                }
            } else {
                // UC-001 BR-024: The latest version has the highest number.
                shown = List.of(found.stream()
                        .max(java.util.Comparator.comparingInt(EventType::version)).get());
            }
            return new EventTypeLookup(all, shown.stream()
                    .map(e -> withSchema ? e : withoutSchema(e)).toList());
        });
    }

    // UC-001 BR-024: A value of versions other than 'all' is not valid.
    private static boolean allVersions(@Nullable String versions) {
        if (versions == null) {
            return false;
        }
        if (!versions.equals("all")) {
            throw new InvalidRequestParameterException("versions", versions,
                    "is not valid. The value is 'all'");
        }
        return true;
    }

    // UC-001 BR-024: A version is a whole number of 1 or more.
    private static @Nullable Integer version(@Nullable String version) {
        if (version == null) {
            return null;
        }
        try {
            int number = Integer.parseInt(version);
            if (number >= 1) {
                return number;
            }
        } catch (NumberFormatException e) {
            // The rejection follows.
        }
        throw new InvalidRequestParameterException("version", version,
                "is not valid. A version is a whole number of 1 or more");
    }

    // UC-001 BR-024: The system ignores upper and lower case in the value of schema.
    private static boolean schema(@Nullable String schema) {
        if (schema == null) {
            return false;
        }
        return switch (schema.toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new InvalidRequestParameterException("schema", schema,
                    "is not valid. The value is 'true' or 'false'");
        };
    }

    private static EventType withoutSchema(EventType e) {
        return new EventType(e.name(), e.version(), e.topic(), e.owner(), e.retention(),
                e.maxAge(), e.maxRetry(), e.ackTimeout(), null);
    }
}
