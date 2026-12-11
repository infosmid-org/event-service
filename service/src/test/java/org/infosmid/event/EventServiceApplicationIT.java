package org.infosmid.event;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.pulsar.core.PulsarTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EventServiceApplicationIT {

    @Autowired
    private PulsarTemplate<String> pulsarTemplate;

    @Autowired
    private ElasticsearchOperations elasticsearchOperations;

    @Test
    void publishesToPulsar() {
        assertThat(pulsarTemplate.send("service-smoke-test", "ping")).isNotNull();
    }

    @Test
    void createsAnElasticsearchIndex() {
        var index = elasticsearchOperations.indexOps(IndexCoordinates.of("service-smoke-test"));

        assertThat(index.create()).isTrue();
        assertThat(index.exists()).isTrue();
    }
}
