package org.infosmid.event.pulsar;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.pulsar.client.admin.PulsarAdmin;
import org.apache.pulsar.client.admin.PulsarAdminException;
import org.apache.pulsar.client.api.PulsarClientException;
import org.apache.pulsar.common.functions.FunctionConfig;
import org.apache.pulsar.common.io.SinkConfig;
import org.apache.pulsar.common.naming.TopicName;
import org.apache.pulsar.common.policies.data.RetentionPolicies;
import org.infosmid.event.model.SetupException;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.config.EventProperties;
import org.springframework.pulsar.core.PulsarAdministration;
import org.springframework.stereotype.Component;

/**
 * Creates the topics and their sinks, and raises a retention. It never deletes or compacts
 * a topic. A failed call is not tried again.
 */
@Component
public class TopicSetup {

    // UC-001 BR-020: No topic of an event type can have this name, because of the ':'.
    private static final String AUDIT_TOPIC = "subscription:audit";

    private final PulsarAdministration administration;
    private final EventProperties properties;

    public TopicSetup(PulsarAdministration administration, EventProperties properties) {
        this.administration = administration;
        this.properties = properties;
    }

    /** UC-001 steps 6 to 8: creates what is missing for the topics of the registry. */
    public void createMissing(EventRegistry registry) {
        try (PulsarAdmin admin = administration.createAdminClient()) {
            var index = properties.index();
            // UC-001 BR-007: Each topic has a status topic, a dead-letter topic and sinks.
            registry.topicRetentions().forEach((shortTopic, retention) -> {
                // UC-001 BR-004: The system adds the namespace when it gives a topic to Pulsar.
                var topic = properties.registryDefaults().topicName(shortTopic);
                var status = topic + ":status";
                createTopic(admin, topic, retention);
                createTopic(admin, status, retention);
                createTopic(admin, topic + ":dlq", retention);
                createSink(admin, topic, index.events(), "event_id", true);
                createSink(admin, status, index.eventDeliveries(), "id", true);
            });
            // UC-001 BR-020: The audit topic is in the event log namespace and has a sink.
            var audit = properties.registryDefaults().topicName(AUDIT_TOPIC);
            createTopic(admin, audit, properties.log().maxRetention());
            // UC-004 BR-023: The audit record has field names with hyphens. A schema of Avro
            // does not permit them, so the audit topic has no schema and the sink reads JSON.
            createSink(admin, audit, index.subscriptionChanges(), "id", false);
        } catch (PulsarClientException e) {
            throw new SetupException("the Pulsar administration client", e);
        }
    }

    private void createTopic(PulsarAdmin admin, String topic, Duration retention) {
        try {
            try {
                if (properties.log().partitions() > 0) {
                    admin.topics().createPartitionedTopic(topic, properties.log().partitions());
                } else {
                    admin.topics().createNonPartitionedTopic(topic);
                }
            } catch (PulsarAdminException.ConflictException e) {
                // The topic exists.
            }
            raiseRetention(admin, topic, retention);
        } catch (PulsarAdminException e) {
            throw new SetupException("the topic " + topic, e);
        }
    }

    // UC-001 BR-010: The system raises a retention and never shortens it.
    private void raiseRetention(PulsarAdmin admin, String topic, Duration retention)
            throws PulsarAdminException {
        // Pulsar counts a retention in minutes. A value below zero is unlimited.
        // The system rounds up, so a retention is never shorter than the registry says.
        var whole = retention.toMinutes();
        int minutes = Math.toIntExact(
                retention.equals(Duration.ofMinutes(whole)) ? whole : whole + 1);
        var current = admin.topicPolicies().getRetention(topic, true);
        if (current != null) {
            int time = current.getRetentionTimeInMinutes();
            // UC-001 BR-010: A longer or unlimited retention stays as it is.
            if (time < 0 || time >= minutes) {
                return;
            }
        }
        // UC-001 BR-007: The system never sets an unlimited retention.
        admin.topicPolicies().setRetention(topic, new RetentionPolicies(minutes, -1));
    }

    private void createSink(PulsarAdmin admin, String topic, String index, String idField,
            boolean schema) {
        var name = TopicName.get(topic);
        var sink = name.getLocalName() + "-sink";
        try {
            if (sinks(admin, name).contains(sink)) {
                return;
            }
            var config = sinkConfig(name, sink, index, idField, schema);
            try {
                admin.sinks().createSink(config, config.getArchive());
            } catch (PulsarAdminException e) {
                // A different instance can create the sink at the same time.
                if (!sinks(admin, name).contains(sink)) {
                    throw e;
                }
            }
        } catch (PulsarAdminException e) {
            throw new SetupException("the sink " + sink, e);
        }
    }

    private static List<String> sinks(PulsarAdmin admin, TopicName topic)
            throws PulsarAdminException {
        return admin.sinks().listSinks(topic.getTenant(), topic.getNamespacePortion());
    }

    private SinkConfig sinkConfig(TopicName topic, String sink, String index, String idField,
            boolean schema) {
        var settings = properties.sink();
        Map<String, Object> configs = new HashMap<>();
        configs.put("elasticSearchUrl", settings.elasticsearchUrl());
        configs.put("indexName", index);
        // The service creates each index with its strict mapping.
        configs.put("createIndexIfNeeded", false);
        configs.put("schemaEnable", schema);
        configs.put("keyIgnore", true);
        // The index keeps the payload as the event producer sends it (FR-038).
        configs.put("stripNulls", false);
        // A second read of one record overwrites its own document (FR-015).
        configs.put("primaryFields", idField);
        configs.put("malformedDocAction", "FAIL");

        var config = SinkConfig.builder()
                .tenant(topic.getTenant())
                .namespace(topic.getNamespacePortion())
                .name(sink)
                .archive(settings.archive())
                .inputs(List.of(topic.toString()))
                .processingGuarantees(FunctionConfig.ProcessingGuarantees.ATLEAST_ONCE)
                .parallelism(1)
                .configs(configs)
                .build();
        // UC-001 BR-007: The system gives the index user of the operator to each sink.
        if (!settings.username().isBlank()) {
            config.setSecrets(Map.of(
                    "username", settings.username(),
                    "password", settings.password()));
        }
        return config;
    }
}
