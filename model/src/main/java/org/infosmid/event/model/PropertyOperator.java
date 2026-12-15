package org.infosmid.event.model;

import java.util.Arrays;

/** The operator of a property criterion (UC-004 BR-019). */
public enum PropertyOperator {

    EQUAL("=="),
    NOT_EQUAL("!="),
    LESS("<"),
    LESS_OR_EQUAL("<="),
    GREATER(">"),
    GREATER_OR_EQUAL(">="),
    MATCHES("matches");

    private final String symbol;

    PropertyOperator(String symbol) {
        this.symbol = symbol;
    }

    /** Gives the text of the operator, as the query and the audit record write it. */
    public String symbol() {
        return symbol;
    }

    /**
     * Gives the operator for its text.
     *
     * @throws InvalidListenerException when the text is not an operator
     */
    public static PropertyOperator of(String symbol) {
        return Arrays.stream(values()).filter(o -> o.symbol.equals(symbol)).findFirst()
                .orElseThrow(() -> new InvalidListenerException(
                        "The operator '" + symbol + "' is not permitted."));
    }
}
