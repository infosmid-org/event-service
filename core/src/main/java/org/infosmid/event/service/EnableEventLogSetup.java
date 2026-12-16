package org.infosmid.event.service;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.context.annotation.Import;

/**
 * Includes the setup of UC-001 steps 6 to 8 in an application: the indexes, the ingest
 * pipeline, the topics and the sinks. The event service includes it. A Subscriber Application
 * that only registers listeners does not include it (UC-004 BR-025).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(EventLogSetupConfiguration.class)
public @interface EnableEventLogSetup {
}
