package org.infosmid.event.api;

import java.util.List;

import org.infosmid.event.service.EventTypeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** UC-001: the list of the event types. */
@RestController
@RequestMapping("/api/event-types")
public class EventTypeController {

    private final EventTypeService service;

    public EventTypeController(EventTypeService service) {
        this.service = service;
    }

    /** UC-001 steps 9 and 10. */
    // UC-001 BR-013: The API has no operation that changes an event type.
    @GetMapping
    public List<EventTypeResponse> list() {
        return service.list().stream().map(EventTypeResponse::of).toList();
    }
}
