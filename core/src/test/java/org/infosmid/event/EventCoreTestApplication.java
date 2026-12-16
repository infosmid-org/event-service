package org.infosmid.event;

import org.infosmid.event.service.EnableEventLogSetup;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Starts the functions of the module {@code core} without the API, for the tests of this
 * module. Like the event service, it includes the setup of UC-001 steps 6 to 8, so the
 * topics of UC-004 Pre-2 and Pre-3 exist.
 */
@SpringBootApplication
@EnableEventLogSetup
public class EventCoreTestApplication {
}
