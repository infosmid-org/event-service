package org.infosmid.event.api;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import org.infosmid.event.service.EventPublishService;
import org.infosmid.event.model.InvalidFieldException;
import org.infosmid.event.service.PropertyNames;
import org.infosmid.event.service.PublishRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The publish of an event. The body of the request is the payload. The query parameters
 * {@code event-type}, {@code producer}, {@code correlation-id} and {@code occurred-at}
 * give those values. Each other query parameter gives a property, and its name is
 * in lower camel case. A parameter with the kebab case name of another event field is
 * reserved (UC-002 BR-018, BR-009, A4).
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private static final Set<String> SETTABLE = Set.of("event-type", "producer",
            "correlation-id", "occurred-at");

    private final EventPublishService service;

    public EventController(EventPublishService service) {
        this.service = service;
    }

    /** UC-002 steps 1 to 8, A1, A2, A4 to A7, A9, A11 and A12: publishes one event. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse publish(HttpServletRequest request) throws IOException {
        // Only the query string holds parameters. The body stays complete for each
        // content type, also for a form.
        Map<String, List<String>> parameters;
        try {
            parameters = parameters(request.getQueryString());
        } catch (InvalidFieldException e) {
            // UC-002 BR-015, A12: The rejection gets an observability record.
            service.reject(e);
            throw e;
        }
        var eventType = take(parameters, "event-type");
        var producer = take(parameters, "producer");
        var correlationId = take(parameters, "correlation-id");
        var occurredAt = take(parameters, "occurred-at");
        var event = service.publish(new PublishRequest(eventType, producer, correlationId,
                occurredAt, parameters, request.getInputStream().readAllBytes()));
        return new EventResponse(event.eventId());
    }

    private static List<String> take(Map<String, List<String>> parameters, String name) {
        var values = parameters.remove(name);
        return values == null ? List.of() : values;
    }

    private static Map<String, List<String>> parameters(String query) {
        var parameters = new LinkedHashMap<String, List<String>>();
        if (query == null) {
            return parameters;
        }
        for (var pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            var name = decode(equals < 0 ? pair : pair.substring(0, equals));
            // UC-002 BR-018: A name that is not an event field gives a property name.
            if (!SETTABLE.contains(name)) {
                name = PropertyNames.lowerCamelCase(name);
            }
            var value = equals < 0 ? "" : decode(pair.substring(equals + 1));
            parameters.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
        }
        return parameters;
    }

    private static String decode(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new InvalidFieldException(text, "has a percent code that is not valid");
        }
    }
}
