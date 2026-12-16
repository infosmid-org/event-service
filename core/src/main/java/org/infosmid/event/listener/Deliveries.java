package org.infosmid.event.listener;

import java.nio.charset.StandardCharsets;
import java.time.Clock;

import org.apache.pulsar.client.api.Message;
import org.apache.pulsar.client.api.Schema;
import org.infosmid.event.model.PropertyCriterion;
import org.infosmid.event.service.EventIdentities;
import org.jspecify.annotations.Nullable;
import org.springframework.pulsar.core.PulsarTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Publishes the event deliveries, the dead letters and the audit records of the library. */
final class Deliveries {

    // UC-001 BR-020: The audit topic has this name in the event log namespace.
    static final String AUDIT_TOPIC = "subscription:audit";

    private static final int MAX_REASON = 500;

    private static final Schema<byte[]> STATUS_SCHEMA = new JsonBytesSchema("EventDelivery", """
            {"type":"record","name":"EventDelivery","namespace":"org.infosmid.event","fields":[
              {"name":"id","type":"string"},
              {"name":"event_id","type":"string"},
              {"name":"status_topic","type":"string"},
              {"name":"subscriber_id","type":"string"},
              {"name":"subscription","type":"string"},
              {"name":"status","type":"string"},
              {"name":"acknowledged","type":"boolean"},
              {"name":"attempt","type":"int"},
              {"name":"reason","type":["null","string"],"default":null},
              {"name":"status_at","type":"string"}
            ]}""");

    // The sink reads a message without a schema as a JSON string.
    private static final Schema<byte[]> STRING_SCHEMA = new StringBytesSchema();

    private final PulsarTemplate<byte[]> template;
    private final EventIdentities identities;
    private final Clock clock;
    private final JsonMapper mapper = JsonMapper.builder().build();

    Deliveries(PulsarTemplate<byte[]> template, EventIdentities identities, Clock clock) {
        this.template = template;
        this.identities = identities;
        this.clock = clock;
    }

    /**
     * UC-004 BR-012: publishes one event delivery to the status topic of the topic. It
     * waits for the acknowledgement of Pulsar.
     */
    // UC-004 BR-011: Each event delivery carries the subscriber name.
    void status(String fullTopic, String subscriber, String subscription, String eventId,
            DeliveryStatus status, int attempt, boolean acknowledged, @Nullable String reason) {
        var statusTopic = fullTopic + ":status";
        var value = mapper.createObjectNode()
                .put("id", identities.next())
                .put("event_id", eventId)
                .put("status_topic", statusTopic)
                .put("subscriber_id", subscriber)
                .put("subscription", subscription)
                .put("status", status.name())
                .put("acknowledged", acknowledged)
                .put("attempt", attempt)
                .put("status_at", clock.instant().toString());
        if (reason == null) {
            value.putNull("reason");
        } else {
            value.put("reason", reason.length() > MAX_REASON
                    ? reason.substring(0, MAX_REASON) : reason);
        }
        template.newMessage(mapper.writeValueAsBytes(value)).withTopic(statusTopic)
                .withSchema(STATUS_SCHEMA)
                .withMessageCustomizer(message -> message.key(eventId)).send();
    }

    /** UC-004 A3: moves the message to the dead-letter topic of its topic. */
    void deadLetter(String fullTopic, Message<byte[]> message) {
        var key = message.getKey();
        template.newMessage(message.getValue()).withTopic(fullTopic + ":dlq")
                .withSchema(Schema.BYTES)
                .withMessageCustomizer(builder -> {
                    if (key != null) {
                        builder.key(key);
                    }
                    builder.properties(message.getProperties());
                }).send();
    }

    /**
     * UC-004 BR-023: publishes one audit record to the subscription audit topic. The field
     * names are in snake_case. The record goes as JSON without a schema.
     */
    void audit(String auditTopic, String changeType, String subscription, ListenerQuery query) {
        var value = mapper.createObjectNode()
                .put("id", identities.next())
                .put("timestamp", clock.instant().toString())
                .put("change_type", changeType);
        ObjectNode subscriptionNode = value.putObject("event_subscription");
        subscriptionNode.put("name", subscription).put("topic", query.topic());
        if (!query.eventTypes().isEmpty()) {
            var types = subscriptionNode.putArray("event_types");
            query.eventTypes().forEach(types::add);
        }
        if (!query.age().isZero()) {
            subscriptionNode.put("age", query.age().toString());
        }
        if (query.correlationId() != null) {
            subscriptionNode.put("correlation_id", query.correlationId());
        }
        if (!query.properties().isEmpty()) {
            var properties = subscriptionNode.putArray("properties");
            for (PropertyCriterion criterion : query.properties()) {
                properties.addObject().put("name", criterion.name())
                        .put("operator", criterion.operator().symbol())
                        .put("value", criterion.value());
            }
        }
        if (!query.expressions().isEmpty()) {
            var expressions = subscriptionNode.putArray("expressions");
            query.expressions().forEach(expressions::add);
        }
        template.newMessage(mapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8))
                .withTopic(auditTopic).withSchema(STRING_SCHEMA).send();
    }

    /** Sends the bytes of a UTF-8 text as a message with the schema STRING. */
    private static final class StringBytesSchema implements Schema<byte[]> {

        @Override
        public byte[] encode(byte[] message) {
            return message;
        }

        @Override
        public byte[] decode(byte[] bytes) {
            return bytes;
        }

        @Override
        public org.apache.pulsar.common.schema.SchemaInfo getSchemaInfo() {
            return Schema.STRING.getSchemaInfo();
        }

        @Override
        public Schema<byte[]> clone() {
            return this;
        }
    }
}
