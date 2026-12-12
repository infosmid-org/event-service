package org.infosmid.event.pulsar;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.pulsar.core.ProducerBuilderCustomizer;

/** The settings of the producers that Spring Boot has no property for. */
@Configuration(proxyBeanMethods = false)
class ProducerConfiguration {

    // UC-002 BR-007: A full queue holds the caller. It does not discard the event.
    @Bean
    ProducerBuilderCustomizer<byte[]> holdWhenFull() {
        return producer -> producer.blockIfQueueFull(true);
    }
}
