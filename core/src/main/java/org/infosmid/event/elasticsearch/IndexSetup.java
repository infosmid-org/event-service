package org.infosmid.event.elasticsearch;

import java.io.IOException;
import java.io.InputStream;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.json.JsonData;
import org.infosmid.event.model.SetupException;
import org.infosmid.event.config.EventProperties;
import org.springframework.core.io.ClassPathResource;

/**
 * Creates the ingest pipeline and the indexes. It never deletes or changes an index. Only an
 * application that includes {@link org.infosmid.event.service.EnableEventLogSetup} has this
 * bean.
 */
public class IndexSetup {

    private final ElasticsearchClient client;
    private final EventProperties.Index names;

    public IndexSetup(ElasticsearchClient client, EventProperties properties) {
        this.client = client;
        this.names = properties.index();
    }

    /** UC-001 step 6: creates what is missing in Elasticsearch. */
    public void createMissing() {
        configurePipeline();
        // UC-001 BR-022: The system creates each missing index with a strict mapping.
        create(names.events(), "elasticsearch/events.json");
        create(names.eventDeliveries(), "elasticsearch/event-deliveries.json");
        create(names.subscriptionChanges(), "elasticsearch/subscription-changes.json");
    }

    // UC-001 BR-007: The ingest pipeline adds ingested_at.
    private void configurePipeline() {
        try {
            client.ingest().putPipeline(request -> request
                    .id(names.pipeline())
                    .processors(processor -> processor.set(set -> set
                            .field("ingested_at")
                            .value(JsonData.of("{{{_ingest.timestamp}}}")))));
        } catch (IOException | RuntimeException e) {
            throw new SetupException("the ingest pipeline " + names.pipeline(), e);
        }
    }

    private void create(String index, String definition) {
        try (InputStream mapping = new ClassPathResource(definition).getInputStream()) {
            if (client.indices().exists(request -> request.index(index)).value()) {
                return;
            }
            client.indices().create(request -> request
                    .index(index)
                    .withJson(mapping)
                    // Each write to the index goes through the pipeline.
                    .settings(settings -> settings.defaultPipeline(names.pipeline())));
        } catch (ElasticsearchException e) {
            // A different instance can create the index at the same time.
            if (!"resource_already_exists_exception".equals(e.error().type())) {
                throw new SetupException("the index " + index, e);
            }
        } catch (IOException | RuntimeException e) {
            throw new SetupException("the index " + index, e);
        }
    }
}
