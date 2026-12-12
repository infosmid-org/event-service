package org.infosmid.event.core.registry;

/** The rule for the name of an owner and of a producer. */
public final class Names {

    private Names() {
    }

    /** Tells if a name contains ':', '/' or whitespace. */
    public static boolean hasForbiddenCharacter(String name) {
        return name.codePoints().anyMatch(c -> c == ':' || c == '/'
                || Character.isWhitespace(c) || Character.isSpaceChar(c));
    }
}
