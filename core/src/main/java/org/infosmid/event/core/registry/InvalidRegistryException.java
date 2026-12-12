package org.infosmid.event.core.registry;

import java.util.List;
import java.util.stream.Collectors;

/** The application resource has entries that are not valid (UC-001 A1, A2, A4). */
public class InvalidRegistryException extends RuntimeException {

    private final transient List<String> violations;

    public InvalidRegistryException(List<String> violations) {
        super(violations.stream().collect(Collectors.joining("\n- ",
                "The event registry is not valid:\n- ", "")));
        this.violations = List.copyOf(violations);
    }

    public List<String> violations() {
        return violations;
    }
}
