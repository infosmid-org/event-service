package org.infosmid.event.listener;

import java.time.Clock;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import io.micrometer.observation.ObservationRegistry;
import org.apache.pulsar.client.api.PulsarClient;
import org.infosmid.event.config.EventProperties;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.model.Listener;
import org.infosmid.event.model.SubscriptionNotCreatedException;
import org.infosmid.event.service.EventIdentities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.pulsar.core.PulsarAdministration;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.pulsar.core.PulsarTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;

/**
 * UC-004: registers the listeners of the Subscriber. For each listener it checks the query,
 * establishes the durable subscription with its audit record, and starts one thread that
 * passes the events to the registered function. A listener stops when the Subscriber stops
 * it and when the application closes. The durable subscription stays.
 */
@Service
public class EventListenerService
        implements ApplicationListener<ContextClosedEvent>, SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(EventListenerService.class);

    private final EventProperties eventProperties;
    private final ListenerProperties listenerProperties;
    private final EventRegistry registry;
    private final QueryResolver resolver;
    private final Subscriptions subscriptions;
    private final Deliveries deliveries;
    private final PulsarClient client;
    private final ObservationRegistry observations;
    private final ApplicationContext context;

    // The key is the listener object. Two listeners can have one subscription (UC-004 BR-003).
    private final Map<EventListener, ListenerRun> registeredListeners =
            Collections.synchronizedMap(new IdentityHashMap<>());

    EventListenerService(EventRegistry registry, EventProperties eventProperties,
            ListenerProperties listenerProperties, PulsarAdministration administration,
            PulsarClient client, PulsarTemplate<byte[]> template, EventIdentities identities,
            Clock clock, ObservationRegistry observations,
            ApplicationContext context) {
        this.registry = registry;
        this.eventProperties = eventProperties;
        this.listenerProperties = listenerProperties;
        this.resolver = new QueryResolver(registry, eventProperties);
        this.subscriptions = new Subscriptions(administration, clock);
        this.deliveries = new Deliveries(template, identities, clock);
        this.client = client;
        this.observations = observations;
        this.context = context;
    }

    @Override
    public void afterSingletonsInstantiated() {
        configure();
    }

    /**
     * UC-004 BR-028: registers the listeners of the application. It registers each bean that is
     * a listener, and each function with the {@link Listener} marker in a bean (BR-027).
     *
     * @throws InvalidListenerException when a registration is not permitted (A1). The start of
     *                                  the application stops
     */
    // UC-004 BR-028: The system registers each listener bean and each marked function at start.
    public void configure() {
        // The key names the component and the function of each listener.
        var found = new LinkedHashMap<String, EventListener>();
        context.getBeansOfType(EventListener.class)
                .forEach((name, bean) -> found.put("the bean '" + name + "'", bean));
        markedFunctions(found);
        found.forEach((where, listener) -> {
            try {
                addListener(listener);
            } catch (InvalidListenerException e) {
                throw invalid(where, e);
            }
        });
    }

    // UC-004 BR-028: A registration that is not valid names the component and the function.
    private static InvalidListenerException invalid(String where, InvalidListenerException e) {
        return new InvalidListenerException("The listener of " + where + " is not valid: "
                + e.getMessage(), e);
    }

    private void markedFunctions(Map<String, EventListener> found) {
        for (var name : context.getBeanNamesForType(Object.class)) {
            var type = context.getType(name);
            if (type == null || name.startsWith("scopedTarget.") || !context.isSingleton(name)
                    || type.getName().startsWith("org.springframework.")) {
                continue;
            }
            var methods = MethodIntrospector.selectMethods(ClassUtils.getUserClass(type),
                    (MethodIntrospector.MetadataLookup<Listener>) method ->
                            AnnotatedElementUtils.findMergedAnnotation(method, Listener.class));
            if (!methods.isEmpty()) {
                var bean = context.getBean(name);
                // UC-004 BR-027: The system creates one listener for each marked function.
                methods.forEach((method, marker) -> {
                    var where = "the bean '" + name + "', function "
                            + SimpleEventListener.describe(method);
                    try {
                        found.put(where, SimpleEventListener.of(bean, method, marker));
                    } catch (InvalidListenerException e) {
                        // UC-004 A1 and BR-017: A marker that is not valid gives INVALID_INPUT.
                        ListenerObservations.invalid(observations, ListenerObservations.REGISTER,
                                marker.value().isEmpty() ? marker.subscriber() : marker.value(),
                                e);
                        throw invalid(where, e);
                    }
                });
            }
        }
    }

    /**
     * UC-004 steps 1 to 4: registers a listener. The listener receives events when this method
     * returns.
     *
     * @throws InvalidListenerException         when a part of the registration is not
     *                                          permitted (A1)
     * @throws SubscriptionNotCreatedException  when the system cannot create the subscription
     *                                          or send its audit record (A2). The Subscriber can
     *                                          register the listener again
     */
    public void addListener(EventListener listener) {
        ListenerObservations.observe(observations, ListenerObservations.REGISTER,
                listener.subscriber(), () -> {
            synchronized (registeredListeners) {
                if (registeredListeners.containsKey(listener)) {
                    return null;
                }
                // UC-004 BR-025: The library checks the event types with its registry copy.
                // UC-004 steps 2 and 3: The system checks the registration and the age.
                var query = resolver.resolve(listener);
                var name = query.subscriptionName(listener.subscriber());
                establish(listener, query, name);
                var run = new ListenerRun(listener, query, name, client, registry, deliveries,
                        listenerProperties, observations);
                registeredListeners.put(listener, run);
                run.start();
            }
            return null;
        });
    }

    /** UC-004 steps 11 and 12: stops the listener. The system keeps the subscription. */
    public void stopListener(EventListener listener) {
        var run = registeredListeners.remove(listener);
        if (run != null) {
            run.stop();
        }
    }

    /** UC-004 A7: The system stops each listener at shutdown. It keeps the subscriptions. */
    @Override
    public void onApplicationEvent(ContextClosedEvent event) {
        handleShutdownEvent();
    }

    void handleShutdownEvent() {
        synchronized (registeredListeners) {
            registeredListeners.values().forEach(ListenerRun::stop);
            registeredListeners.clear();
        }
    }

    // UC-004 step 4, A2, A9 and A12.
    private void establish(EventListener listener, ListenerQuery query, String name) {
        var topic = query.fullTopic();
        var auditTopic = eventProperties.registryDefaults().topicName(Deliveries.AUDIT_TOPIC);
        var created = false;
        try {
            var exists = subscriptions.exists(topic, name);
            if (exists && !listener.replaySubscription()) {
                // UC-004 A9 and BR-004: The system uses the subscription at its position.
                deliveries.audit(auditTopic, "RE-ESTABLISH", name, query);
                return;
            }
            if (exists) {
                // UC-004 A12: The system deletes the subscription, then sends the record.
                subscriptions.delete(topic, name);
                deliveries.audit(auditTopic, "DELETE", name, query);
            }
            // UC-004 BR-021: The system applies the age when it creates the subscription.
            subscriptions.create(topic, name, query.age());
            created = true;
            deliveries.audit(auditTopic, "CREATE", name, query);
        } catch (Exception e) {
            // UC-004 A2: The system removes a subscription that it created.
            if (created) {
                try {
                    subscriptions.delete(topic, name);
                } catch (Exception removal) {
                    log.warn("The subscription {} stays after a failed registration: {}", name,
                            removal.toString());
                }
            }
            throw new SubscriptionNotCreatedException(topic, e);
        }
    }
}
