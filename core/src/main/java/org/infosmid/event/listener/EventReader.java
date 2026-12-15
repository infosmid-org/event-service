package org.infosmid.event.listener;

import java.time.Instant;
import java.util.LinkedHashMap;

import org.infosmid.event.model.Event;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Creates an event from the value of a message of the event log. */
final class EventReader {

    private final JsonMapper mapper = JsonMapper.builder().build();

    /** Reads the event. The payload is the parsed JSON: a map, a list, a string, a number or a boolean. */
    Event read(byte[] value) {
        JsonNode node = mapper.readTree(value);
        var properties = new LinkedHashMap<String, String>();
        var source = node.path("properties");
        source.propertyNames().forEach(name -> properties.put(name, source.get(name).asString()));
        Object payload = null;
        if (node.has("payload") && !node.get("payload").isNull()) {
            payload = mapper.treeToValue(node.get("payload"), Object.class);
        }
        return new Event(text(node, "event_id"), text(node, "event_type"),
                node.path("event_version").asInt(1), text(node, "producer"),
                text(node, "correlation_id"), Instant.parse(text(node, "occurred_at")),
                Instant.parse(text(node, "published_at")), properties, payload);
    }

    private static String text(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isString()) {
            throw new IllegalArgumentException("The message has no field '" + field + "'.");
        }
        return value.asString();
    }
}
