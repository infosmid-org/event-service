package org.infosmid.event.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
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
    @Override
    public Event publish(String eventTypeName, String producer,
            @Nullable String correlationId, @Nullable Instant occurredAt,
            @Nullable Map<String, String> properties, byte @Nullable [] payload) {
        return Outcome.observe(observations, "event.publish", () -> execute(eventTypeName,
                producer, correlationId, occurredAt,
                properties == null ? Map.of() : properties, payload));
    }

    private Event execute(String eventTypeName, String producer,
            @Nullable String correlationId, @Nullable Instant occurredAt,
            Map<String, String> properties, byte @Nullable [] payload) {
        var receivedAt = clock.instant();
        // UC-002 BR-016: The checks run in the order that the rule gives.
        // UC-002 BR-008: An event carries its event type and its producer.
        requireFields(eventTypeName, producer);
        checkProducer(producer);
        checkCorrelationId(correlationId);
        checkOccurredAt(occurredAt);
        checkPropertyNames(properties);
        var eventType = eventType(eventTypeName);
        // UC-002 BR-012: Only the owner of an event type publishes its events.
        if (!eventType.owner().equals(producer)) {
            throw new NotEventOwnerException(eventType.name());
        }
        checkReserved(properties);
        var checked = payloads.check(eventType, payload == null ? new byte[0] : payload);

        // UC-002 BR-010: Each request is a new event with a new identity.
        var eventId = identities.next();
        // UC-002 BR-002: Without a value, the time of receipt and the event identity.
        var event = new Event(eventId, eventType.name(), eventType.version(), producer,
                correlationId != null ? correlationId : eventId,
                occurredAt != null ? occurredAt : receivedAt,
                clock.instant(), Collections.unmodifiableMap(new LinkedHashMap<>(properties)),
                checked);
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

    // UC-002 BR-016: A missing field is the first check (A2).
    private static void requireFields(String eventTypeName, String producer) {
        var missing = new ArrayList<String>();
        if (eventTypeName.isEmpty()) {
            missing.add("event-type");
        }
        if (producer.isEmpty()) {
            missing.add("producer");
        }
        if (!missing.isEmpty()) {
            throw new MissingFieldException(missing);
        }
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
    private static void checkCorrelationId(@Nullable String value) {
        if (value == null) {
            return;
        }
        if (value.isBlank()) {
            throw new InvalidFieldException("correlation-id", "is empty");
        }
        if (value.length() > MAX_CORRELATION_ID) {
            throw new InvalidFieldException("correlation-id",
                    "has more than " + MAX_CORRELATION_ID + " characters");
        }
    }

    // UC-002 BR-002: The index accepts a year of four digits only.
    private static void checkOccurredAt(@Nullable Instant value) {
        if (value == null) {
            return;
        }
        int year = value.atOffset(ZoneOffset.UTC).getYear();
        if (year < 0 || year > 9999) {
            throw new InvalidFieldException("occurred-at",
                    "is not an ISO 8601 date and time");
        }
    }

    private EventType eventType(String name) {
        // The registry gives the versions in ascending order; a publish uses the latest.
        var versions = registry.find(name);
        if (versions.isEmpty()) {
            throw new UnknownEventTypeException(name);
        }
        return versions.get(versions.size() - 1);
    }

    // UC-002 BR-018: A property has a name.
    private static void checkPropertyNames(Map<String, String> properties) {
        if (properties.containsKey("")) {
            throw new InvalidFieldException("property", "has no name");
        }
    }

    // UC-002 BR-009: A reserved name, also the form of an event field, is A4.
    private static void checkReserved(Map<String, String> properties) {
        properties.keySet().forEach(name -> {
            if (RESERVED.contains(name)) {
                throw new ReservedPropertyException(name);
            }
        });
    }
}
