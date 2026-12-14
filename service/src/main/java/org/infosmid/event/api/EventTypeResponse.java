package org.infosmid.event.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.infosmid.event.model.EventType;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One event type with its values in force (UC-001 BR-024). A value that is null is not shown.
 * The durations are ISO 8601 durations. The topic is the short name.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventTypeResponse(String name, int version, String topic, String owner,
        String retention, String maxAge, int maxRetry, String ackTimeout,
        @Nullable JsonNode schema) {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    static EventTypeResponse of(EventType e) {
        return new EventTypeResponse(e.name(), e.version(), e.topic(), e.owner(),
                e.retention().toString(), e.maxAge().toString(), e.maxRetry(),
                e.ackTimeout().toString(),
                // UC-001 BR-024: The schema is a JSON object, not text.
                e.schema() == null ? null : MAPPER.readTree(e.schema()));
    }
}
