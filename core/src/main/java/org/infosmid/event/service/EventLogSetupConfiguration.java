package org.infosmid.event.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.infosmid.event.config.EventProperties;
import org.infosmid.event.elasticsearch.IndexSetup;
import org.infosmid.event.pulsar.TopicSetup;
import org.springframework.context.annotation.Bean;
import org.springframework.pulsar.core.PulsarAdministration;

/**
 * The beans of the setup of UC-001 steps 6 to 8. The class has no {@code @Configuration}, so
 * the component scan does not find it. Only {@link EnableEventLogSetup} includes it.
 */
class EventLogSetupConfiguration {

    @Bean
    IndexSetup indexSetup(ElasticsearchClient client, EventProperties properties) {
        return new IndexSetup(client, properties);
    }

    @Bean
    TopicSetup topicSetup(PulsarAdministration administration, EventProperties properties) {
        return new TopicSetup(administration, properties);
    }

    @Bean
    EventLogSetup eventLogSetup(IndexSetup indexes, TopicSetup topics) {
        return new EventLogSetup(indexes, topics);
    }
}
