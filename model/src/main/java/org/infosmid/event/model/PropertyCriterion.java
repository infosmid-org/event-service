package org.infosmid.event.model;

import java.util.Objects;

/**
 * One property criterion of a query (UC-004 BR-018, BR-019).
 *
 * @param name     the name of the property
 * @param operator the operator. The default is {@link PropertyOperator#EQUAL}
 * @param value    the value to compare. It is a string
 */
public record PropertyCriterion(String name, PropertyOperator operator, String value) {

    public PropertyCriterion {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(operator, "operator");
        Objects.requireNonNull(value, "value");
    }

    /** Creates a criterion with the default operator. */
    public PropertyCriterion(String name, String value) {
        this(name, PropertyOperator.EQUAL, value);
    }
}
