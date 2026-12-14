package org.infosmid.event.service;

import java.util.List;

import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.PayloadMismatchException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks that a payload is JSON and matches the schema of its event type. */
@Component
class PayloadCheck {

    // The index refuses a document that has one name two times. A number keeps its value.
    private final JsonMapper mapper = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .build();

    private final EventRegistry registry;

    PayloadCheck(EventRegistry registry) {
        this.registry = registry;
    }

    // UC-002 BR-017: A payload is JSON and matches the schema of its event type.
    @Nullable JsonNode check(EventType eventType, byte[] payload) {
        var schema = registry.parsedSchema(eventType);
        if (payload.length == 0) {
            if (schema != null) {
                throw new PayloadMismatchException(eventType.name(),
                        List.of("the event has no payload"));
            }
            return null;
        }
        JsonNode value;
        try {
            value = mapper.readTree(payload);
        } catch (JacksonException e) {
            throw new PayloadMismatchException(eventType.name(),
                    List.of("it is not JSON: " + e.getOriginalMessage()));
        }
        if (value.isMissingNode()) {
            throw new PayloadMismatchException(eventType.name(), List.of("it is not JSON"));
        }
        // UC-002 BR-017: A JSON null is no payload, as an empty payload is none.
        if (value.isNull()) {
            if (schema != null) {
                throw new PayloadMismatchException(eventType.name(),
                        List.of("the event has no payload"));
            }
            return null;
        }
        if (schema != null) {
            var violations = schema.validate(value);
            if (!violations.isEmpty()) {
                throw new PayloadMismatchException(eventType.name(),
                        violations.stream().map(Object::toString).toList());
            }
        }
        return value;
    }
}
