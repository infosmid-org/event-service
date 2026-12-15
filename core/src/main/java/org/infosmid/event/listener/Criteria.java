package org.infosmid.event.listener;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.infosmid.event.model.Event;
import org.infosmid.event.model.InvalidListenerException;
import org.infosmid.event.model.PropertyCriterion;
import org.infosmid.event.model.PropertyOperator;
import org.jspecify.annotations.Nullable;
import org.springframework.context.expression.MapAccessor;
import org.springframework.expression.Expression;
import org.springframework.expression.ParseException;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

/** The criteria of a query, checked on each received message (UC-004 BR-006, BR-019). */
final class Criteria {

    // UC-004 BR-019: An expression has a maximum of 1,024 characters.
    static final int MAX_EXPRESSION = 1024;

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();

    // The expression reads the event and changes nothing.
    private static final PropertyAccessor READ_ONLY_MAP = new MapAccessor() {
        @Override
        public boolean canWrite(org.springframework.expression.EvaluationContext context,
                @Nullable Object target, String name) {
            return false;
        }
    };

    private final Set<String> eventTypes;
    private final @Nullable String correlationId;
    private final Map<String, List<Compiled>> equalByName = new LinkedHashMap<>();
    private final List<Compiled> others = new ArrayList<>();
    private final Map<String, Expression> expressions = new LinkedHashMap<>();

    private record Compiled(PropertyCriterion criterion, @Nullable Pattern pattern) {
    }

    private Criteria(Set<String> eventTypes, @Nullable String correlationId) {
        this.eventTypes = eventTypes;
        this.correlationId = correlationId;
    }

    /**
     * Checks and compiles the criteria of a query.
     *
     * @throws InvalidListenerException when a criterion or an expression is not valid (UC-004 A1)
     */
    static Criteria compile(Set<String> eventTypes, @Nullable String correlationId,
            List<PropertyCriterion> properties, List<String> expressions) {
        var criteria = new Criteria(new LinkedHashSet<>(eventTypes), correlationId);
        for (var criterion : properties) {
            if (criterion.name().isBlank()) {
                throw new InvalidListenerException("A property criterion has no name.");
            }
            Pattern pattern = null;
            if (criterion.operator() == PropertyOperator.MATCHES) {
                // UC-004 BR-019: The system rejects a pattern that is not valid.
                try {
                    pattern = Pattern.compile(criterion.value());
                } catch (PatternSyntaxException e) {
                    throw new InvalidListenerException("The pattern '" + criterion.value()
                            + "' of the property '" + criterion.name() + "' is not valid: "
                            + e.getDescription() + ".");
                }
            }
            var compiled = new Compiled(criterion, pattern);
            // UC-004 BR-019: An OR condition joins the == criteria of one property name.
            if (criterion.operator() == PropertyOperator.EQUAL) {
                criteria.equalByName.computeIfAbsent(criterion.name(), k -> new ArrayList<>())
                        .add(compiled);
            } else {
                criteria.others.add(compiled);
            }
        }
        for (var text : expressions) {
            // UC-004 BR-019: The system rejects an expression that is too long.
            if (text.length() > MAX_EXPRESSION) {
                throw new InvalidListenerException("An expression has " + text.length()
                        + " characters. The maximum is " + MAX_EXPRESSION + ".");
            }
            // UC-004 BR-019: The system rejects an expression with a bad syntax.
            try {
                criteria.expressions.put(text, PARSER.parseExpression(text));
            } catch (ParseException e) {
                throw new InvalidListenerException("The expression '" + text
                        + "' is not valid: " + e.getSimpleMessage() + ".");
            }
        }
        return criteria;
    }

    /**
     * Tells if the event meets all the criteria of the query.
     *
     * @throws ExpressionFailure when an expression gives an error (UC-004 A10)
     */
    boolean matches(Event event) {
        // UC-004 BR-019: An OR condition joins the event types.
        if (!eventTypes.isEmpty() && !eventTypes.contains(event.eventType())) {
            return false;
        }
        // UC-004 BR-019: The correlation identity compares equality.
        if (correlationId != null && !correlationId.equals(event.correlationId())) {
            return false;
        }
        for (var group : equalByName.values()) {
            if (group.stream().noneMatch(c -> meets(c, event))) {
                return false;
            }
        }
        // UC-004 BR-019: An AND condition joins all other criteria.
        if (!others.stream().allMatch(c -> meets(c, event))) {
            return false;
        }
        return expressions.isEmpty() || expressionsHold(event);
    }

    // UC-004 BR-019: A message without the property does not meet the criterion.
    private static boolean meets(Compiled compiled, Event event) {
        var criterion = compiled.criterion();
        var actual = event.properties().get(criterion.name());
        if (actual == null) {
            return false;
        }
        var expected = criterion.value();
        return switch (criterion.operator()) {
            case EQUAL -> actual.equals(expected);
            case NOT_EQUAL -> !actual.equals(expected);
            // UC-004 BR-019: An ordering operator compares text.
            case LESS -> actual.compareTo(expected) < 0;
            case LESS_OR_EQUAL -> actual.compareTo(expected) <= 0;
            case GREATER -> actual.compareTo(expected) > 0;
            case GREATER_OR_EQUAL -> actual.compareTo(expected) >= 0;
            // UC-004 BR-019: The pattern must match the whole value.
            case MATCHES -> compiled.pattern().matcher(actual).matches();
        };
    }

    private boolean expressionsHold(Event event) {
        var context = SimpleEvaluationContext.forPropertyAccessors(READ_ONLY_MAP)
                .withRootObject(view(event)).withInstanceMethods().build();
        for (var entry : expressions.entrySet()) {
            Boolean result;
            try {
                result = entry.getValue().getValue(context, Boolean.class);
            } catch (RuntimeException e) {
                throw new ExpressionFailure(entry.getKey(), e);
            }
            if (result == null) {
                throw new ExpressionFailure(entry.getKey(),
                        new IllegalStateException("The expression gives no true or false"));
            }
            if (!result) {
                return false;
            }
        }
        return true;
    }

    // UC-004 BR-019: An expression reads each attribute of the loaded event.
    private static Map<String, Object> view(Event event) {
        var view = new LinkedHashMap<String, Object>();
        view.put("eventId", event.eventId());
        view.put("eventType", event.eventType());
        view.put("eventVersion", event.eventVersion());
        view.put("producer", event.producer());
        view.put("correlationId", event.correlationId());
        view.put("occurredAt", event.occurredAt());
        view.put("publishedAt", event.publishedAt());
        view.put("properties", event.properties());
        view.put("payload", event.payload());
        return view;
    }
}
