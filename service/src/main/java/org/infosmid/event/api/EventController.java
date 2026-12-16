package org.infosmid.event.api;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.infosmid.event.model.EventRejectedException;
import org.infosmid.event.model.EventService;
import org.infosmid.event.model.InvalidFieldException;
import org.infosmid.event.model.MissingFieldException;
import org.infosmid.event.service.PropertyNames;
import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The publish of an event. The body of the request is the payload. The query parameters
 * {@code event-type}, {@code producer}, {@code correlation-id} and {@code occurred-at}
 * give those values. Each other query parameter gives a property, and its name is
 * in lower camel case. A parameter whose converted name is a reserved property name is
 * not valid (UC-002 BR-018, BR-009, A4). The controller checks and converts the request
 * parameters. The service gets the converted values.
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private static final Set<String> SETTABLE = Set.of("event-type", "producer",
            "correlation-id", "occurred-at");

    private final EventService service;
    private final ObservationRegistry observations;

    public EventController(EventService service, ObservationRegistry observations) {
        this.service = service;
        this.observations = observations;
    }

    /**
     * UC-002 steps 1 to 8, A1, A2, A4 to A7, A9, A11 and A12: publishes one event. The response
     * holds the complete event.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse publish(HttpServletRequest request) throws IOException {
        // The system reads the body first. The container then parses the query string only,
        // and the body stays complete for each content type, also for a form.
        var body = request.getInputStream().readAllBytes();
        Values values;
        try {
            values = convert(request, body);
        } catch (EventRejectedException e) {
            // UC-002 BR-015, A12: The rejection gets an observability record.
            RejectedRequests.record(observations, "event.publish", e);
            throw e;
        }
        var event = service.publish(values.eventType(), values.producer(),
                values.correlationId(), values.occurredAt(), values.properties(),
                values.payload());
        return EventResponse.from(event);
    }

    /** The values of the request after the checks of the controller. */
    private record Values(String eventType, String producer, @Nullable String correlationId,
            @Nullable Instant occurredAt, Map<String, String> properties, byte[] payload) {
    }

    private static Values convert(HttpServletRequest request, byte[] body) {
        var parameters = parameters(request);
        var eventTypes = take(parameters, "event-type");
        var producers = take(parameters, "producer");
        // UC-002 BR-016: A missing field is the first check (A2).
        requireFields(eventTypes, producers);
        var eventType = single("event-type", eventTypes);
        var producer = single("producer", producers);
        var correlationId = optional("correlation-id", take(parameters, "correlation-id"));
        var occurredAt = occurredAt(take(parameters, "occurred-at"));
        var properties = properties(parameters);
        return new Values(eventType, producer, correlationId, occurredAt, properties, body);
    }

    private static List<String> take(Map<String, List<String>> parameters, String name) {
        var values = parameters.remove(name);
        return values == null ? List.of() : values;
    }

    private static void requireFields(List<String> eventTypes, List<String> producers) {
        var missing = new ArrayList<String>();
        if (absent(eventTypes)) {
            missing.add("event-type");
        }
        if (absent(producers)) {
            missing.add("producer");
        }
        if (!missing.isEmpty()) {
            throw new MissingFieldException(missing);
        }
    }

    private static boolean absent(List<String> values) {
        return values.isEmpty() || values.size() == 1 && values.getFirst().isEmpty();
    }

    // UC-002 BR-018: A request gives each of the four parameters at most one time.
    private static String single(String field, List<String> values) {
        if (values.size() != 1) {
            throw new InvalidFieldException(field, "has more than one value");
        }
        return values.getFirst();
    }

    private static @Nullable String optional(String field, List<String> values) {
        return values.isEmpty() ? null : single(field, values);
    }

    // UC-002 BR-002: An occurred time is an ISO 8601 date and time.
    private static @Nullable Instant occurredAt(List<String> values) {
        var value = optional("occurred-at", values);
        if (value == null) {
            return null;
        }
        try {
            var time = DateTimeFormatter.ISO_DATE_TIME.parseBest(value,
                    OffsetDateTime::from, LocalDateTime::from);
            // A time without a zone is a UTC time.
            return time instanceof OffsetDateTime offset ? offset.toInstant()
                    : ((LocalDateTime) time).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            throw new InvalidFieldException("occurred-at",
                    "is not an ISO 8601 date and time");
        }
    }

    // UC-002 BR-018: Two request names that give one name are one property.
    private static Map<String, String> properties(Map<String, List<String>> parameters) {
        var properties = new LinkedHashMap<String, String>();
        parameters.forEach((name, values) -> {
            if (name.isEmpty()) {
                throw new InvalidFieldException("property", "has no name");
            }
            properties.put(name, join(name, values));
        });
        return properties;
    }

    // UC-002 BR-003: A repeated property joins its values with commas.
    private static String join(String name, List<String> values) {
        if (values.size() == 1) {
            return values.getFirst();
        }
        // UC-002 BR-003: A repeated property cannot have a value with a comma.
        if (values.stream().anyMatch(value -> value.contains(","))) {
            throw InvalidFieldException.property(name, "occurs more than once"
                    + " and has a value that contains a comma");
        }
        return String.join(",", values);
    }

    private static Map<String, List<String>> parameters(HttpServletRequest request) {
        var parameters = new LinkedHashMap<String, List<String>>();
        request.getParameterMap().forEach((parameter, values) -> {
            // UC-002 BR-018: A name that is not an event field gives a property name.
            var name = SETTABLE.contains(parameter) ? parameter
                    : PropertyNames.lowerCamelCase(parameter);
            parameters.computeIfAbsent(name, key -> new ArrayList<>()).addAll(List.of(values));
        });
        return parameters;
    }
}
