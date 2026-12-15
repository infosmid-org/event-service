package org.infosmid.event.api;

import java.util.List;
import java.util.Locale;

import io.micrometer.observation.ObservationRegistry;
import org.infosmid.event.model.InvalidRequestParameterException;
import org.infosmid.event.service.EventTypeService;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * UC-001: the list of the event types and one event type. The controller checks and converts
 * the request parameters. The service gets the converted values (UC-001 A10).
 */
@RestController
@RequestMapping("/api/event-types")
public class EventTypeController {

    private final EventTypeService service;
    private final ObservationRegistry observations;

    public EventTypeController(EventTypeService service, ObservationRegistry observations) {
        this.service = service;
        this.observations = observations;
    }

    /** UC-001 steps 9 and 10, A7 and A10. */
    // UC-001 BR-013: The API has no operation that changes an event type.
    @GetMapping
    public List<EventTypeResponse> list(@RequestParam(required = false) @Nullable String versions) {
        boolean allVersions;
        try {
            allVersions = allVersions(versions);
        } catch (InvalidRequestParameterException e) {
            RejectedRequests.record(observations, "event.registry.list", e);
            throw e;
        }
        return service.list(allVersions).stream().map(EventTypeResponse::of).toList();
    }

    /** UC-001 A8, A9 and A10: one event type, or each version of it when {@code versions=all}. */
    // UC-001 BR-024: The path gives the latest version, a version, or each version.
    @GetMapping("/{name}")
    public Object get(@PathVariable String name,
            @RequestParam(required = false) @Nullable String version,
            @RequestParam(required = false) @Nullable String versions,
            @RequestParam(required = false) @Nullable String schema) {
        boolean allVersions;
        Integer number;
        boolean includeSchema;
        try {
            // UC-001 BR-024: The request parameters version and versions do not occur together.
            if (version != null && versions != null) {
                throw new InvalidRequestParameterException(
                        "The request parameters 'version' and 'versions' do not occur together.");
            }
            allVersions = allVersions(versions);
            number = version(version);
            includeSchema = includeSchema(schema);
        } catch (InvalidRequestParameterException e) {
            RejectedRequests.record(observations, "event.registry.get", e);
            throw e;
        }
        var responses = service.listEventType(name, number, allVersions, includeSchema).stream()
                .map(EventTypeResponse::of).toList();
        // UC-001 BR-024: Each version gives a list. Otherwise the response is one event type.
        return allVersions ? responses : responses.getFirst();
    }

    // UC-001 BR-024: A value of versions other than 'all' is not valid.
    private static boolean allVersions(@Nullable String versions) {
        if (versions == null) {
            return false;
        }
        if (!versions.equals("all")) {
            throw new InvalidRequestParameterException("versions", versions,
                    "is not valid. The value is 'all'");
        }
        return true;
    }

    // UC-001 BR-024: A version is a whole number of 1 or more.
    private static @Nullable Integer version(@Nullable String version) {
        if (version == null) {
            return null;
        }
        try {
            int number = Integer.parseInt(version);
            if (number >= 1) {
                return number;
            }
        } catch (NumberFormatException e) {
            // The rejection follows.
        }
        throw new InvalidRequestParameterException("version", version,
                "is not valid. A version is a whole number of 1 or more");
    }

    // UC-001 BR-024: The system ignores upper and lower case in the value of schema.
    private static boolean includeSchema(@Nullable String schema) {
        if (schema == null) {
            return false;
        }
        return switch (schema.toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new InvalidRequestParameterException("schema", schema,
                    "is not valid. The value is 'true' or 'false'");
        };
    }
}
