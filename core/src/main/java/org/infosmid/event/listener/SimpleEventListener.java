package org.infosmid.event.listener;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;

import org.infosmid.event.model.Event;
import org.infosmid.event.model.EventListener;
import org.infosmid.event.model.EventResult;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.model.Listener;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.util.ReflectionUtils;

/**
 * UC-004 BR-027: a listener that the system creates from a function with the {@link Listener}
 * marker. It calls the function for each event.
 */
final class SimpleEventListener implements EventListener {

    private final Object bean;
    private final Method method;
    private final String subscriber;
    private final Optional<String> topic;
    private final Set<String> eventTypes;
    private final Duration age;
    private final boolean replaySubscription;

    private SimpleEventListener(Object bean, Method method, Listener marker) {
        this.bean = bean;
        this.method = method;
        this.subscriber = subscriber(marker, method);
        this.topic = marker.topic().isBlank() ? Optional.empty() : Optional.of(marker.topic());
        this.eventTypes = Set.copyOf(java.util.Arrays.asList(marker.eventTypes()));
        this.age = age(marker.age(), method);
        this.replaySubscription = marker.replaySubscription();
    }

    /**
     * Creates the listener of a marked function.
     *
     * @throws InvalidListenerException when the marker or the function is not permitted (A1)
     */
    static SimpleEventListener of(Object bean, Method method, Listener marker) {
        // UC-004 BR-027: The marker is valid only on a function with one event and one result.
        if (method.getParameterCount() != 1 || method.getParameterTypes()[0] != Event.class
                || method.getReturnType() != EventResult.class
                || java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
            throw new InvalidListenerException("The function " + describe(method)
                    + " must take one Event and give one EventResult.");
        }
        return new SimpleEventListener(bean, method, marker);
    }

    private static String subscriber(Listener marker, Method method) {
        var value = marker.value();
        var named = marker.subscriber();
        if (!value.isBlank() && !named.isBlank() && !value.equals(named)) {
            throw new InvalidListenerException("The function " + describe(method)
                    + " gives two different subscriber names.");
        }
        var name = value.isBlank() ? named : value;
        if (name.isBlank()) {
            throw new InvalidListenerException("The function " + describe(method)
                    + " gives no subscriber name.");
        }
        return name;
    }

    // UC-004 BR-027: The age is a simple duration or an ISO-8601 duration. Ms is the unit.
    private static Duration age(String text, Method method) {
        if (text.isBlank()) {
            return Duration.ZERO;
        }
        try {
            return DurationStyle.detectAndParse(text.strip());
        } catch (IllegalArgumentException e) {
            throw new InvalidListenerException("The age '" + text + "' of the function "
                    + describe(method) + " is not a duration.");
        }
    }

    static String describe(Method method) {
        return method.getDeclaringClass().getName() + "." + method.getName();
    }

    @Override
    public String subscriber() {
        return subscriber;
    }

    @Override
    public Duration age() {
        return age;
    }

    @Override
    public boolean replaySubscription() {
        return replaySubscription;
    }

    @Override
    public Optional<String> topic() {
        return topic;
    }

    @Override
    public Set<String> eventTypes() {
        return eventTypes;
    }

    @Override
    public EventResult processEvent(Event event) {
        var invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
        ReflectionUtils.makeAccessible(invocable);
        try {
            return (EventResult) invocable.invoke(bean, event);
        } catch (InvocationTargetException e) {
            // An exception of the function starts a retry (UC-004 A3).
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "listener " + subscriber + " at " + describe(method);
    }
}
