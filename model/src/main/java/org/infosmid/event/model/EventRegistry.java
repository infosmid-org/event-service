package org.infosmid.event.model;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.networknt.schema.Schema;
import org.jspecify.annotations.Nullable;

/** The event types in memory (UC-001). */
public interface EventRegistry {

    /**
     * Gives the event types in the sequence of the application resource.
     *
     * @param allVersions {@code true} for each version of each event type, {@code false} for the
     *                    latest version of each event type
     */
    List<EventType> eventTypes(boolean allVersions);

    /** Gives each version of the event type, the lowest version first. The list is empty when the name is unknown. */
    List<EventType> find(String name);

    /** Gives the retention that each topic needs. The key is the short topic name. */
    Map<String, Duration> topicRetentions();

    /**
     * Gives the parsed JSON Schema of the event type, which the registry keeps from the load.
     *
     * @return the schema, or {@code null} when the event type has no schema
     */
    @Nullable Schema parsedSchema(EventType eventType);
}
