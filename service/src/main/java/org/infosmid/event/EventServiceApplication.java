package org.infosmid.event;

import org.springframework.boot.SpringApplication;
import org.infosmid.event.service.EnableEventLogSetup;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** The event service. It includes the setup of UC-001 steps 6 to 8 (UC-004 BR-025). */
@SpringBootApplication
@EnableEventLogSetup
public class EventServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EventServiceApplication.class, args);
    }
}
