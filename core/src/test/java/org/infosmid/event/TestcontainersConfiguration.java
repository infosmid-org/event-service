package org.infosmid.event;

import java.util.Map;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.Network;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.pulsar.PulsarContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * One Pulsar and one Elasticsearch for all tests of the module. Pulsar has the functions
 * worker and the Elasticsearch connector, because the service creates sinks at start. The
 * containers stay up until the test process ends, so a test can start the application
 * again. Pulsar does not delete an idle topic.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    DynamicPropertyRegistrar containerProperties() {
        return registry -> properties()
                .forEach((name, value) -> registry.add(name, () -> value));
    }

    /** Gives the properties that connect the application to the containers. */
    public static Map<String, String> properties() {
        return Containers.PROPERTIES;
    }

    /** Gives the network of the containers. Pulsar has the name {@code pulsar} on it. */
    public static Network network() {
        properties();
        return Containers.NETWORK;
    }

    private static final class Containers {

        private static final Network NETWORK = Network.newNetwork();

        private static final Map<String, String> PROPERTIES = start();

        private static Map<String, String> start() {
            var network = NETWORK;
            // The tests use plain HTTP without authentication.
            var elasticsearch = new ElasticsearchContainer(DockerImageName
                    .parse("docker.elastic.co/elasticsearch/elasticsearch:9.2.8"))
                    .withNetwork(network)
                    .withNetworkAliases("elasticsearch")
                    .withEnv("xpack.security.enabled", "false")
                    .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m");
            var pulsar = new PulsarContainer(
                    DockerImageName.parse("apachepulsar/pulsar:5.0.1"))
                    .withNetwork(network)
                    .withNetworkAliases("pulsar")
                    .withFunctionsWorker()
                    // Pulsar keeps an idle topic. A test that needs a topic to be absent
                    // deletes it.
                    .withEnv("PULSAR_PREFIX_brokerDeleteInactiveTopicsEnabled", "false")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath(PulsarElasticsearchConnector.file()),
                            "/pulsar/connectors/" + PulsarElasticsearchConnector.FILE);
            elasticsearch.start();
            pulsar.start();
            return Map.of(
                    "spring.pulsar.client.service-url", pulsar.getPulsarBrokerUrl(),
                    "spring.pulsar.admin.service-url", pulsar.getHttpServiceUrl(),
                    "spring.elasticsearch.uris",
                    "http://" + elasticsearch.getHttpHostAddress(),
                    // A sink runs in the Pulsar container, so it uses the network name.
                    "event.sink.elasticsearch-url", "http://elasticsearch:9200");
        }
    }
}
