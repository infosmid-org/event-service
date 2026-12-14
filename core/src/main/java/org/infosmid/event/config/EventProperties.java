package org.infosmid.event.config;

import java.time.Duration;

import org.infosmid.event.registry.RegistryDefaults;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

/** The global configuration of the service. The file application.properties gives the values. */
@ConfigurationProperties("event")
public record EventProperties(Registry registry, Log log, Index index, Sink sink) {

    /** The application resource with the event types. */
    public record Registry(Resource resource) {
    }

    /** The event log namespace, its limits and the defaults of a new topic. */
    public record Log(
            String namespace,
            Duration maxRetention,
            Duration maxAge,
            int maxRetry,
            Duration ackTimeout,
            int partitions) {
    }

    /** The names of the indexes and of the ingest pipeline. */
    public record Index(
            String events,
            String eventDeliveries,
            String subscriptionChanges,
            String pipeline) {
    }

    /** The configuration of the sinks. The user can write to the indexes only. */
    public record Sink(
            String archive,
            String elasticsearchUrl,
            String username,
            String password) {
    }

    // UC-001 BR-023: The operator can change each default in application.properties.
    public RegistryDefaults registryDefaults() {
        return new RegistryDefaults(log.namespace(), log.maxRetention(), log.maxAge(),
                log.maxRetry(), log.ackTimeout());
    }
}
