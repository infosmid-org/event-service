package org.infosmid.event.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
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
import org.infosmid.event.model.EventNotConfirmedException;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventRejectedException;
import org.infosmid.event.model.EventTooLargeException;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.InvalidFieldException;
import org.infosmid.event.model.MissingFieldException;
import org.infosmid.event.model.NotEventOwnerException;
import org.infosmid.event.model.ReservedPropertyException;
import org.infosmid.event.model.UnknownEventTypeException;
import org.infosmid.event.registry.Names;
import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventService;
import org.infosmid.event.pulsar.EventLog;
import org.infosmid.event.pulsar.MessageTooLargeException;
import org.infosmid.event.pulsar.NotAcknowledgedException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Publishes an event to the event log of its event type. */
@Service
public class EventPublishService implements EventService {

    private static final int MAX_PRODUCER = 100;
    private static final int MAX_CORRELATION_ID = 100;

    // UC-002 BR-009: A property cannot have the name of an event field.
    private static final Set<String> RESERVED = Set.of("event_id", "event_type",
            "event_version", "producer", "correlation_id", "occurred_at", "published_at",
            "ingested_at", "properties", "payload", "eventId", "eventType",
            "eventVersion", "correlationId", "occurredAt", "publishedAt", "ingestedAt");

    private final EventRegistry registry;
    private final PayloadCheck payloads;
    private final EventIdentities identities;
    private final EventLog log;
    private final LastEvents lastEvents;
    private final Clock clock;
    private final ObservationRegistry observations;

    EventPublishService(EventRegistry registry, PayloadCheck payloads,
            EventIdentities identities, EventLog log, LastEvents lastEvents, Clock clock,
            ObservationRegistry observations) {
        this.registry = registry;
        this.payloads = payloads;
        this.identities = identities;
        this.log = log;
        this.lastEvents = lastEvents;
        this.clock = clock;
        this.observations = observations;
    }

    /**
     * UC-002 steps 2 to 8: checks the event, places it in the event log and returns it.
     * A rejected event is an {@link org.infosmid.event.model.EventRejectedException} (A1, A2, A4, A5, A9, A11, A12).
     * An event without an acknowledgement is an {@link org.infosmid.event.model.EventNotConfirmedException} (A7).
     */
    // UC-002 BR-015: Each execution publishes one observability record.
    public Event publish(PublishRequest request) {
        return Outcome.observe(observations, "event.publish", () -> execute(request));
    }

    /**
     * UC-002 A12: records the rejection of a request that the caller cannot parse, for
     * example a request parameter with a percent code that is not valid. The rejection
     * gets an observability record with the outcome INVALID_INPUT, and it is thrown.
     */
    // UC-002 BR-015: Also a request that is rejected before the checks has a record.
    public void reject(EventRejectedException rejection) {
        Outcome.observe(observations, "event.publish", () -> {
            throw rejection;
        });
    }

    @Override
    public Event publish(String eventTypeName, String producer,
            @Nullable String correlationId, @Nullable Instant occurredAt,
            @Nullable Map<String, String> properties, @Nullable String payload) {
        var values = new LinkedHashMap<String, List<String>>();
        if (properties != null) {
            properties.forEach((name, value) -> values.put(name, List.of(value)));
        }
        return publish(new PublishRequest(List.of(eventTypeName), List.of(producer),
                correlationId == null ? List.of() : List.of(correlationId),
                occurredAt == null ? List.of() : List.of(occurredAt.toString()),
                values,
                payload == null ? new byte[0]
                        : payload.getBytes(StandardCharsets.UTF_8)));
    }

    private Event execute(PublishRequest request) {
        var receivedAt = clock.instant();
        // UC-002 BR-016: The checks run in the order that the rule gives.
        // UC-002 BR-008: An event carries its event type and its producer.
        requireFields(request);
        var producer = single("producer", request.producer());
        checkProducer(producer);
        var correlationId = correlationId(request.correlationId());
        var occurredAt = occurredAt(request.occurredAt());
        var eventTypeName = single("event-type", request.eventType());
        // UC-002 BR-016: The form of the properties is a form check (A12).
        var properties = properties(request.properties());
        var eventType = eventType(eventTypeName);
        // UC-002 BR-012: Only the owner of an event type publishes its events.
        if (!eventType.owner().equals(producer)) {
            throw new NotEventOwnerException(eventType.name());
        }
        checkReserved(properties);
        var payload = payloads.check(eventType, request.payload());

        // UC-002 BR-010: Each request is a new event with a new identity.
        var eventId = identities.next();
        // UC-002 BR-002: Without a value, the time of receipt and the event identity.
        var event = new Event(eventId, eventType.name(), eventType.version(), producer,
                correlationId != null ? correlationId : eventId,
                occurredAt != null ? occurredAt : receivedAt,
                clock.instant(), properties, payload);
        place(eventType, event);
        return event;
    }

    private void place(EventType eventType, Event event) {
        try {
            log.append(eventType.topic(), event);
        } catch (MessageTooLargeException e) {
            throw new EventTooLargeException(e.limit(), e);
        } catch (NotAcknowledgedException e) {
            throw new EventNotConfirmedException(e);
        }
        // UC-002 BR-013: The map gets an event only after the acknowledgement.
        lastEvents.add(eventType.topic(), event.eventId(), event.publishedAt());
    }

    private static void requireFields(PublishRequest request) {
        var missing = new ArrayList<String>();
        if (absent(request.eventType())) {
            missing.add("event-type");
        }
        if (absent(request.producer())) {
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

    // UC-002 BR-016: A producer name has no ':', '/' or whitespace, at most 100.
    private static void checkProducer(String producer) {
        if (Names.hasForbiddenCharacter(producer)) {
            throw new InvalidFieldException("producer", "contains ':', '/' or whitespace");
        }
        if (producer.length() > MAX_PRODUCER) {
            throw new InvalidFieldException("producer",
                    "has more than " + MAX_PRODUCER + " characters");
        }
    }

    // UC-002 BR-002: A correlation identity has a maximum of 100 characters.
    private static @Nullable String correlationId(List<String> values) {
        if (values.isEmpty()) {
            return null;
        }
        var value = single("correlation-id", values);
        if (value.isBlank()) {
            throw new InvalidFieldException("correlation-id", "is empty");
        }
        if (value.length() > MAX_CORRELATION_ID) {
            throw new InvalidFieldException("correlation-id",
                    "has more than " + MAX_CORRELATION_ID + " characters");
        }
        return value;
    }

    // UC-002 BR-002: An occurred time is an ISO 8601 date and time.
    private static @Nullable Instant occurredAt(List<String> values) {
        if (values.isEmpty()) {
            return null;
        }
        var value = single("occurred-at", values);
        try {
            var time = DateTimeFormatter.ISO_DATE_TIME.parseBest(value,
                    OffsetDateTime::from, LocalDateTime::from);
            // A time without a zone is a UTC time.
            var utc = time instanceof OffsetDateTime offset
                    ? offset.withOffsetSameInstant(ZoneOffset.UTC)
                    : ((LocalDateTime) time).atOffset(ZoneOffset.UTC);
            // The index accepts a year of four digits only.
            if (utc.getYear() >= 0 && utc.getYear() <= 9999) {
                return utc.toInstant();
            }
        } catch (DateTimeParseException e) {
            // The rejection follows.
        }
        throw new InvalidFieldException("occurred-at",
                "is not an ISO 8601 date and time");
    }

    private EventType eventType(String name) {
        // The registry gives the versions in ascending order; a publish uses the latest.
        var versions = registry.find(name);
        if (versions.isEmpty()) {
            throw new UnknownEventTypeException(name);
        }
        return versions.get(versions.size() - 1);
    }

    // UC-002 BR-018: The request names are in lower camel case already. Two request
    // names that give one name are one property, so the values merge here.
    private static Map<String, String> properties(Map<String, List<String>> values) {
        var properties = new LinkedHashMap<String, String>();
        values.forEach((name, value) -> {
            if (name.isEmpty()) {
                throw new InvalidFieldException("property", "has no name");
            }
            properties.put(name, join(name, value));
        });
        return properties;
    }

    // UC-002 BR-009: A reserved name, also the form of an event field, is A4.
    private static void checkReserved(Map<String, String> properties) {
        properties.keySet().forEach(name -> {
            if (RESERVED.contains(name)) {
                throw new ReservedPropertyException(name);
            }
        });
    }

    // UC-002 BR-003: A repeated property joins its values in order with commas.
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
}
