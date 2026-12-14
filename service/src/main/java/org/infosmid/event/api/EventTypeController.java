package org.infosmid.event.api;

import java.util.List;

import org.infosmid.event.service.EventTypeService;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** UC-001: the list of the event types and one event type. */
@RestController
@RequestMapping("/api/event-types")
public class EventTypeController {

    private final EventTypeService service;

    public EventTypeController(EventTypeService service) {
        this.service = service;
    }

    /** UC-001 steps 9 and 10, and A7. */
    // UC-001 BR-013: The API has no operation that changes an event type.
    @GetMapping
    public List<EventTypeResponse> list(@RequestParam(required = false) @Nullable String versions) {
        return service.list(versions).stream().map(EventTypeResponse::of).toList();
    }

    /** UC-001 A8: one event type, or each version of it when {@code versions=all}. */
    // UC-001 BR-024: The path gives the latest version, a version, or each version.
    @GetMapping("/{name}")
    public Object get(@PathVariable String name,
            @RequestParam(required = false) @Nullable String version,
            @RequestParam(required = false) @Nullable String versions,
            @RequestParam(required = false) @Nullable String schema) {
        var lookup = service.get(name, version, versions, schema);
        var responses = lookup.eventTypes().stream().map(EventTypeResponse::of).toList();
        return lookup.allVersions() ? responses : responses.getFirst();
    }
}
