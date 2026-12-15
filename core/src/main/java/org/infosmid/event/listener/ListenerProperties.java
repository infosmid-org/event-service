package org.infosmid.event.listener;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The configuration of the library of the Subscriber (UC-004 BR-016).
 *
 * @param messageBusMaxRetries the permitted number of retries of an operation on Pulsar
 * @param retryDelay           the delay before the first retry
 * @param maxRetryDelay        the longest delay. The delay doubles after each retry
 * @param idleWait             the time that a thread waits for the next message before it
 *                             passes a batch that is not full
 */
@ConfigurationProperties("event.listener")
public record ListenerProperties(
        @DefaultValue("5") int messageBusMaxRetries,
        @DefaultValue("5s") Duration retryDelay,
        @DefaultValue("60s") Duration maxRetryDelay,
        @DefaultValue("50ms") Duration idleWait) {
}
