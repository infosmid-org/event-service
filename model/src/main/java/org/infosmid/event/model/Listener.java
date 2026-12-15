package org.infosmid.event.model;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * UC-004 BR-027: marks a function as a listener. The function has the same parameter and result
 * as {@link EventListener#processEvent(Event)}: it takes one {@link Event} and gives one
 * {@link EventResult}. At start, the system registers the function with the query that the
 * values of this marker give. An empty text or an empty list means that the value is not given.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Listener {

    /** Gives the subscriber name. It is the same as {@link #subscriber()}. One of them is required. */
    String value() default "";

    /** Gives the subscriber name (UC-004 BR-018). */
    String subscriber() default "";

    /** Gives the short name of the topic of the query (UC-004 BR-020). */
    String topic() default "";

    /** Gives the names of the event types of the query (UC-004 BR-020). */
    String[] eventTypes() default {};

    /**
     * Gives the age of the query as text, for example {@code 30s}, {@code 5m}, {@code 2h},
     * {@code 1d} or {@code PT30S}. A number without a unit is in ms (UC-004 BR-027).
     */
    String age() default "";

    /** Tells the system to recreate the subscription at the age (UC-004 BR-004). */
    boolean replaySubscription() default false;
}
