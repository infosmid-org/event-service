package org.infosmid.event.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.pulsar.annotation.PulsarListener;
import org.springframework.pulsar.core.PulsarTemplate;

@SpringBootTest(properties = "spring.pulsar.consumer.subscription.initial-position=earliest")
@Import({TestcontainersConfiguration.class, PulsarContainerIT.ListenerConfiguration.class})
class PulsarContainerIT {

    private static final String TOPIC = "client-smoke-test";

    @Autowired
    private PulsarTemplate<String> pulsarTemplate;

    @Autowired
    private Listener listener;

    @Test
    void listenerReceivesAMessage() throws Exception {
        pulsarTemplate.send(TOPIC, "ping");

        assertThat(listener.received.await(30, TimeUnit.SECONDS)).isTrue();
    }

    static class Listener {

        final CountDownLatch received = new CountDownLatch(1);

        @PulsarListener(subscriptionName = "client-smoke-test", topics = TOPIC)
        void onMessage(String message) {
            received.countDown();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ListenerConfiguration {

        @Bean
        Listener listener() {
            return new Listener();
        }
    }
}
