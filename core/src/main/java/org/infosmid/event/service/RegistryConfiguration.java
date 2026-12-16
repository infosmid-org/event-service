package org.infosmid.event.service;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.config.EventProperties;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.registry.EventRegistryLoader;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * UC-001 steps 1 to 8: puts the event types into force when the application starts. The
 * registry bean exists only after a complete setup. A failure stops the start before the
 * application accepts a request. The setup of steps 6 to 8 runs only in an application that
 * includes {@link EnableEventLogSetup} (UC-004 BR-025).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EventProperties.class)
class RegistryConfiguration {

    // UC-002 BR-011: The registry loads at start. Without it, no start.
    @Bean
    EventRegistry eventRegistry(EventProperties properties, ObjectProvider<EventLogSetup> setup,
            ObservationRegistry observations) {
        return Outcome.observe(observations, "event.registry.load", () -> {
            var registry = new EventRegistryLoader(properties.registryDefaults())
                    .load(properties.registry().resource());
            // UC-001 BR-007: The system creates topics only after all checks pass.
            // UC-004 BR-025: Only an application that includes the setup creates topics.
            setup.ifAvailable(s -> s.createMissing(registry));
            return registry;
        });
    }
}
