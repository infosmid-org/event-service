package org.infosmid.event.listener;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.SortedSet;

import org.infosmid.event.model.PropertyCriterion;
import org.jspecify.annotations.Nullable;

/**
 * The query of a listener after the system checked it (UC-004 steps 2 and 3).
 *
 * @param topic         the short name of the one topic of the query (BR-020)
 * @param fullTopic     the name of the topic in the event log namespace
 * @param eventTypes    the names of the event types of the query
 * @param correlationId the correlation identity, or {@code null}
 * @param properties    the property criteria
 * @param expressions   the expressions
 * @param age           the age on the publish time
 * @param criteria      the compiled criteria
 */
record ListenerQuery(
        String topic,
        String fullTopic,
        SortedSet<String> eventTypes,
        @Nullable String correlationId,
        List<PropertyCriterion> properties,
        List<String> expressions,
        Duration age,
        Criteria criteria) {

    // UC-004 BR-003: The subscriber name and a fingerprint of the query give the name.
    String subscriptionName(String subscriber) {
        return subscriber + "-" + fingerprint();
    }

    // UC-004 BR-003: The fingerprint has the topic, the event types, the correlation
    // identity, the property criteria and the expressions. It has no age and no order.
    String fingerprint() {
        var text = new StringBuilder("topic=").append(topic).append('\n');
        eventTypes.forEach(t -> text.append("type=").append(t).append('\n'));
        text.append("correlation=").append(correlationId == null ? "" : correlationId)
                .append('\n');
        properties.stream()
                .sorted(Comparator.comparing(PropertyCriterion::name)
                        .thenComparing(c -> c.operator().symbol())
                        .thenComparing(PropertyCriterion::value))
                .forEach(c -> text.append("property=").append(c.name()).append('\u0000')
                        .append(c.operator().symbol()).append('\u0000').append(c.value())
                        .append('\n'));
        expressions.stream().sorted()
                .forEach(e -> text.append("expression=").append(e).append('\n'));
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
