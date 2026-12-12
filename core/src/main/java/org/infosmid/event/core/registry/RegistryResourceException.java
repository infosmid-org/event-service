package org.infosmid.event.core.registry;

/** The system cannot read the application resource (UC-001 A6). */
public class RegistryResourceException extends RuntimeException {

    public RegistryResourceException(String message) {
        super(message);
    }

    public RegistryResourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
