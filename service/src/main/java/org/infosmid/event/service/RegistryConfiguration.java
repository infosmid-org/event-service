package org.infosmid.event.service;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.EventProperties;
import org.infosmid.event.core.registry.EventRegistry;
import org.infosmid.event.core.registry.EventRegistryLoader;
import org.infosmid.event.elasticsearch.IndexSetup;
import org.infosmid.event.pulsar.TopicSetup;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * UC-001 steps 1 to 8: puts the event types into force when the application starts. The
 * registry bean exists only after a complete setup. A failure stops the start before the
 * application accepts a request.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EventProperties.class)
class RegistryConfiguration {

    // UC-002 BR-011: The registry loads at start. Without it, no start.
    @Bean
    EventRegistry eventRegistry(EventProperties properties, IndexSetup indexes,
            TopicSetup topics, ObservationRegistry observations) {
        return Outcome.observe(observations, "event.registry.load", () -> {
            var registry = new EventRegistryLoader(properties.registryDefaults())
                    .load(properties.registry().resource());
            // UC-001 BR-007: The system creates topics only after all checks pass.
            // UC-001 BR-022: The system creates the indexes before it creates a sink.
            indexes.createMissing();
            // UC-001 BR-021: The system uses the topic of the entry. It detects no change.
            topics.createMissing(registry);
            return registry;
        });
    }
}
