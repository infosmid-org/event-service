package org.infosmid.event.service;

import org.infosmid.event.elasticsearch.IndexSetup;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.pulsar.TopicSetup;

/** UC-001 steps 6 to 8: creates the missing indexes, topics and sinks of the registry. */
class EventLogSetup {

    private final IndexSetup indexes;
    private final TopicSetup topics;

    EventLogSetup(IndexSetup indexes, TopicSetup topics) {
        this.indexes = indexes;
        this.topics = topics;
    }

    void createMissing(EventRegistry registry) {
        // UC-001 BR-022: The system creates the indexes before it creates a sink.
        indexes.createMissing();
        // UC-001 BR-021: The system uses the topic of the entry. It detects no change.
        topics.createMissing(registry);
    }
}
