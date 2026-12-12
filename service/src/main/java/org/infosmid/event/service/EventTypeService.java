package org.infosmid.event.service;

import java.util.List;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.core.registry.EventRegistry;
import org.infosmid.event.core.registry.EventType;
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

    /** UC-001 steps 9 and 10: lists the event types. */
    // UC-001 BR-013: A request for the list changes nothing.
    public List<EventType> list() {
        return Outcome.observe(observations, "event.registry.list", registry::eventTypes);
    }
}
