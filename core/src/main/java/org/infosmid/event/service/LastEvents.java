package org.infosmid.event.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/** The map of the last events of each topic, in memory (UC-008 BR-008). */
@Component
public class LastEvents {

    private static final int SIZE = 2;

    private final Map<String, List<LastEvent>> topics = new ConcurrentHashMap<>();

    // UC-002 BR-013: The map keeps the last 2 events of each topic.
    void add(String topic, String eventId, Instant publishedAt) {
        topics.merge(topic, List.of(new LastEvent(eventId, publishedAt)), (old, added) -> {
            var events = new ArrayList<>(old);
            events.addAll(added);
            return List.copyOf(events.subList(Math.max(0, events.size() - SIZE),
                    events.size()));
        });
    }

    /** Gives the last events of a topic, the oldest first. */
    public List<LastEvent> of(String topic) {
        return topics.getOrDefault(topic, List.of());
    }

    public record LastEvent(String eventId, Instant publishedAt) {
    }
}
