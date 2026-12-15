package org.infosmid.event.listener;

import java.time.Clock;
import java.time.Duration;

import org.apache.pulsar.client.admin.PulsarAdminException;
import org.apache.pulsar.client.api.MessageId;
import org.apache.pulsar.client.api.PulsarClientException;
import org.springframework.pulsar.core.PulsarAdministration;

/** The durable subscriptions of the queries on the event log (UC-004 steps 4 and A12). */
final class Subscriptions {

    private final PulsarAdministration administration;
    private final Clock clock;

    Subscriptions(PulsarAdministration administration, Clock clock) {
        this.administration = administration;
        this.clock = clock;
    }

    boolean exists(String topic, String name) throws PulsarClientException,
            PulsarAdminException {
        try (var admin = administration.createAdminClient()) {
            return admin.topics().getSubscriptions(topic).contains(name);
        }
    }

    /** Creates the subscription with its start at the age on the publish time (UC-004 BR-021). */
    void create(String topic, String name, Duration age) throws PulsarClientException,
            PulsarAdminException {
        try (var admin = administration.createAdminClient()) {
            // UC-004 BR-018: Without an age, the subscription gives the next events only.
            admin.topics().createSubscription(topic, name, MessageId.latest);
            if (!age.isZero()) {
                admin.topics().resetCursor(topic, name, clock.instant().minus(age).toEpochMilli());
            }
        }
    }

    /** Deletes the subscription also when a consumer uses it. It deletes no event (UC-004 BR-004). */
    void delete(String topic, String name) throws PulsarClientException,
            PulsarAdminException {
        try (var admin = administration.createAdminClient()) {
            admin.topics().deleteSubscription(topic, name, true);
        }
    }
}
