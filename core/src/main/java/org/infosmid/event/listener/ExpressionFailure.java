package org.infosmid.event.listener;

/** An expression of a query gives an error on a received message (UC-004 A10). */
final class ExpressionFailure extends RuntimeException {

    private final String expression;

    ExpressionFailure(String expression, Throwable cause) {
        super(cause.getMessage(), cause);
        this.expression = expression;
    }

    String expression() {
        return expression;
    }
}
