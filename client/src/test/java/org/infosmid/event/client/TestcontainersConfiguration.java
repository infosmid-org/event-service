package org.infosmid.event.client;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.pulsar.PulsarContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PulsarContainer pulsarContainer() {
        return new PulsarContainer(DockerImageName.parse("apachepulsar/pulsar:5.0.1"))
                // Pulsar keeps an idle topic. A test that needs a topic to be absent
                // deletes it.
                .withEnv("PULSAR_PREFIX_brokerDeleteInactiveTopicsEnabled", "false");
    }
}
