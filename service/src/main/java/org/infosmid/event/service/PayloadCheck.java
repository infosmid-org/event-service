package org.infosmid.event.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.infosmid.event.core.registry.EventRegistry;
import org.infosmid.event.core.registry.EventType;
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

    private final Map<String, Schema> schemas = new HashMap<>();

    PayloadCheck(EventRegistry registry) {
        var schemaRegistry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaLoader(loader -> loader.block(iri -> true)));
        registry.eventTypes().forEach(eventType -> {
            var schema = eventType.schema();
            if (schema != null) {
                var compiled = schemaRegistry.getSchema(mapper.readTree(schema));
                compiled.initializeValidators();
                schemas.put(eventType.name(), compiled);
            }
        });
    }

    // UC-002 BR-017: A payload is JSON and matches the schema of its event type.
    @Nullable JsonNode check(EventType eventType, byte[] payload) {
        var schema = schemas.get(eventType.name());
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
