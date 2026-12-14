package org.infosmid.event.pulsar;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.apache.pulsar.client.api.PulsarClientException;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.common.schema.SchemaInfo;
import org.apache.pulsar.common.schema.SchemaType;
import org.infosmid.event.config.EventProperties;
import org.infosmid.event.model.Event;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.pulsar.PulsarException;
import org.springframework.pulsar.core.PulsarTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Places an event in the event log. It does not send a failed event again. */
@Component
public class EventLog {

    // The payload is any JSON value, so the definition cannot give it a type.
    private static final String DEFINITION = """
            {"type":"record","name":"Event","namespace":"org.infosmid.event","fields":[
              {"name":"event_id","type":"string"},
              {"name":"event_type","type":"string"},
              {"name":"event_version","type":"int"},
              {"name":"producer","type":"string"},
              {"name":"correlation_id","type":"string"},
              {"name":"occurred_at","type":"string"},
              {"name":"published_at","type":"string"},
              {"name":"properties","type":{"type":"map","values":"string"}}
            ]}""";

    private static final Schema<byte[]> SCHEMA = new EventSchema();

    private static final Pattern LIMIT = Pattern.compile("(?:exceeds|bigger than) (\\d+) bytes");

    private final PulsarTemplate<byte[]> template;
    private final JsonMapper mapper = JsonMapper.builder().build();

    private final Duration sendTimeout;
    private final EventProperties properties;

    public EventLog(PulsarTemplate<byte[]> template, EventProperties properties,
            @Value("${spring.pulsar.producer.send-timeout:30s}") Duration sendTimeout) {
        this.template = template;
        this.properties = properties;
        this.sendTimeout = sendTimeout;
    }

    /**
     * Sends the event and waits for the acknowledgement of the event log.
     *
     * @throws MessageTooLargeException  when the message is above the size limit
     * @throws NotAcknowledgedException when the event log does not acknowledge it
     */
    public void append(String topic, Event event) {
        var value = mapper.writeValueAsBytes(value(event));
        // The send timeout of the client does not limit the creation of a producer. So
        // the send runs on its own thread, and the caller waits for the send timeout.
        var send = CompletableFuture.runAsync(() -> send(topic, event, value),
                task -> Thread.ofVirtual().name("publish").start(task));
        // UC-002 BR-014: The send timeout is the longest wait. Zero means no limit.
        if (sendTimeout.isPositive()) {
            send = send.orTimeout(sendTimeout.toNanos(), TimeUnit.NANOSECONDS);
        }
        try {
            send.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof PulsarException failure) {
                throw translate(failure);
            }
            throw new NotAcknowledgedException(e.getCause());
        }
    }

    // UC-002 BR-007: The send returns only after the event log acknowledges.
    private void send(String topic, Event event, byte[] value) {
        template.newMessage(value)
                // UC-001 BR-004: The system adds the namespace to the short topic name.
                .withTopic(properties.registryDefaults().topicName(topic))
                .withSchema(SCHEMA)
                // UC-002 BR-004: One correlation identity stays in one partition.
                .withMessageCustomizer(message -> message
                        .key(event.correlationId())
                        .properties(event.properties()))
                .send();
    }

    // UC-002 BR-005: The event log refuses a message above its size limit.
    private static RuntimeException translate(PulsarException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof PulsarClientException.InvalidMessageException) {
                var limit = LIMIT.matcher(String.valueOf(cause.getMessage()));
                return new MessageTooLargeException(limit.find()
                        ? Long.parseLong(limit.group(1)) : null, failure);
            }
        }
        return new NotAcknowledgedException(failure);
    }

    private ObjectNode value(Event event) {
        var value = mapper.createObjectNode()
                .put("event_id", event.eventId())
                .put("event_type", event.eventType())
                .put("event_version", event.eventVersion())
                .put("producer", event.producer())
                .put("correlation_id", event.correlationId())
                .put("occurred_at", event.occurredAt().toString())
                .put("published_at", event.publishedAt().toString());
        var properties = value.putObject("properties");
        event.properties().forEach(properties::put);
        if (event.payload() instanceof JsonNode payload) {
            value.set("payload", payload);
        }
        return value;
    }

    /** Sends the bytes as they are and tells the sink that they are JSON. */
    private static final class EventSchema implements Schema<byte[]> {

        private static final SchemaInfo INFO = SchemaInfo.builder()
                .name("Event")
                .type(SchemaType.JSON)
                .schema(DEFINITION.getBytes(StandardCharsets.UTF_8))
                .build();

        @Override
        public byte[] encode(byte[] message) {
            return message;
        }

        @Override
        public byte[] decode(byte[] bytes) {
            return bytes;
        }

        @Override
        public SchemaInfo getSchemaInfo() {
            return INFO;
        }

        @Override
        public Schema<byte[]> clone() {
            return this;
        }
    }
}
