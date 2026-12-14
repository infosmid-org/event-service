package org.infosmid.event.service;

/** The conversion of a request parameter name to a property name. */
public final class PropertyNames {

    private PropertyNames() {
    }

    /**
     * UC-002 BR-018: removes each hyphen and writes the letter after it in upper case.
     * The name {@code order-number} gives {@code orderNumber}.
     */
    public static String lowerCamelCase(String name) {
        var result = new StringBuilder(name.length());
        var upper = false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '-') {
                upper = true;
            } else {
                result.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return result.toString();
    }
}
