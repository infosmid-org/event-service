package org.infosmid.event.registry;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.infosmid.event.model.EventRegistry;
import org.infosmid.event.model.EventType;
import org.infosmid.event.model.InvalidRegistryException;
import org.infosmid.event.model.RegistryResourceException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads the event types from the application resource and checks them (UC-001). */
public final class EventRegistryLoader {

    private static final int VERSION = 1;
    private static final int MAX_NAME = 100;
    private static final int MAX_OWNER = 100;
    private static final int MAX_TOPIC = 300;
    private static final int MAX_SCHEMA = 65535;

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*");

    private static final Set<String> PROPERTIES = Set.of("name", "owner", "topic", "schema",
            "retention", "max_age", "max_retry", "ack_timeout");

    private final JsonMapper mapper = JsonMapper.builder().build();

    private final RegistryDefaults defaults;

    public EventRegistryLoader(RegistryDefaults defaults) {
        this.defaults = defaults;
    }

    /**
     * UC-001 steps 2 to 5: loads, checks and completes the event types.
     *
     * @throws org.infosmid.event.model.RegistryResourceException when the system cannot read the resource (A6)
     * @throws org.infosmid.event.model.InvalidRegistryException  when an entry is not valid (A1, A2, A4)
     */
    public EventRegistry load(Resource resource) {
        var content = bytes(resource);
        var root = read(resource, content);
        var violations = new ArrayList<String>();
        // UC-001 BR-019: An entry that gives a property two times is not valid.
        duplicates(content, root, violations);
        var eventTypes = new ArrayList<EventType>();
        var names = new HashSet<String>();
        var owned = new ArrayList<Owned>();
        int position = 0;
        for (JsonNode node : root) {
            position++;
            var entry = new Entry(position, node, violations);
            var eventType = parse(entry);
            var name = node.path("name").asString("");
            if (!name.isEmpty() && !names.add(name)) {
                entry.reject("name", "is the name of another entry");
            }
            if (eventType != null) {
                eventTypes.add(eventType);
            }
            // An entry with a different fault also takes part in the check of the prefixes.
            var owner = node.path("owner").asString("");
            if (NAME.matcher(name).matches() && !owner.isBlank()) {
                owned.add(new Owned(name, owner));
            }
        }
        checkPrefixes(owned, violations);
        // A partial registry never leaves this method.
        if (!violations.isEmpty()) {
            throw new InvalidRegistryException(violations);
        }
        return new EventRegistryLocal(eventTypes);
    }

    private static byte[] bytes(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new RegistryResourceException(
                    "Cannot read " + resource.getDescription() + ": " + e.getMessage(), e);
        }
    }

    private JsonNode read(Resource resource, byte[] content) {
        try {
            JsonNode root = mapper.readTree(content);
            if (!root.isArray()) {
                throw new RegistryResourceException("Cannot read " + resource.getDescription()
                        + ": the content is not a JSON array");
            }
            return root;
        } catch (JacksonException e) {
            throw new RegistryResourceException(
                    "Cannot read " + resource.getDescription() + ": " + e.getMessage(), e);
        }
    }

    /** Finds each name that an object of an entry has two times. */
    private void duplicates(byte[] content, JsonNode root, List<String> violations) {
        try (var parser = mapper.createParser(content)) {
            var names = new ArrayDeque<Set<String>>();
            String property = "";
            int position = 0;
            for (JsonToken token = parser.nextToken(); token != null;
                    token = parser.nextToken()) {
                switch (token) {
                    case START_OBJECT -> {
                        if (names.size() == 1) {
                            position++;
                        }
                        names.push(new HashSet<>());
                    }
                    case START_ARRAY -> names.push(new HashSet<>());
                    case END_OBJECT, END_ARRAY -> names.pop();
                    case PROPERTY_NAME -> {
                        var name = parser.currentName();
                        if (names.size() == 2) {
                            property = name;
                        }
                        // The first level holds the array, the second an entry.
                        if (names.size() >= 2 && !names.peek().add(name)) {
                            var label = names.size() == 2 ? name : property;
                            var entryName = entryName(root, position);
                            violations.add("entry %d%s: '%s' %s".formatted(position,
                                    entryName, label, names.size() == 2
                                            ? "is given two times"
                                            : "has the name '" + name + "' two times"));
                        }
                    }
                    default -> {
                    }
                }
            }
        } catch (JacksonException e) {
            // The read of the resource has reported this fault.
        }
    }

    private static String entryName(JsonNode root, int position) {
        var name = root.path(position - 1).path("name").asString("");
        return name.isEmpty() ? "" : " (" + name + ")";
    }

    private @Nullable EventType parse(Entry entry) {
        if (!entry.node.isObject()) {
            entry.reject("entry", "is not a JSON object");
            return null;
        }
        int before = entry.violations.size();
        // UC-001 BR-009: An entry with 'regulated-payload' is not valid in the MVP.
        entry.node.propertyNames().stream()
                .filter(property -> !PROPERTIES.contains(property))
                .forEach(property -> entry.reject(property, "is not a property of an entry"));

        // UC-001 BR-015: A name is a series of words that dots separate.
        var name = entry.text("name", true, MAX_NAME);
        if (name != null && !NAME.matcher(name).matches()) {
            entry.reject("name", "is not a series of words that dots separate");
        }
        // UC-001 BR-014: Each entry names an owner.
        var owner = entry.text("owner", true, MAX_OWNER);
        // UC-001 BR-014: An owner name has no ':', no '/' and no whitespace.
        if (owner != null && Names.hasForbiddenCharacter(owner)) {
            entry.reject("owner", "contains ':', '/' or whitespace");
        }

        var topic = entry.text("topic", false, MAX_TOPIC);
        if (topic != null && !NAME.matcher(topic).matches()) {
            entry.reject("topic", "is not a short topic name");
        }
        // UC-001 BR-004: Without a topic, the event type name is the topic.
        // UC-001 BR-001: An event type has one topic.
        var shortName = topic != null ? topic : name;
        // The registry keeps the short name. The system adds the namespace for Pulsar only.
        var fullTopic = shortName;
        if (fullTopic != null && defaults.topicName(fullTopic).length() > MAX_TOPIC) {
            entry.reject("topic", "has more than " + MAX_TOPIC + " characters");
        }

        // UC-001 BR-002: A retention or an age is not larger than the global maximum.
        var retention = entry.period("retention", defaults.maxRetention());
        var maxAge = entry.period("max_age", defaults.maxAge());
        // UC-001 BR-012: An event type can override the global values.
        var maxRetry = entry.retryLimit(defaults.maxRetry());
        var ackTimeout = entry.period("ack_timeout", null);
        var schema = schema(entry);

        if (entry.violations.size() > before || name == null || owner == null
                || fullTopic == null) {
            return null;
        }
        return new EventType(name, VERSION, fullTopic, owner,
                retention != null ? retention : defaults.maxRetention(),
                maxAge != null ? maxAge : defaults.maxAge(),
                maxRetry,
                ackTimeout != null ? ackTimeout : defaults.ackTimeout(),
                schema);
    }

    // UC-001 BR-019: A schema is a JSON object, a URI, or the text of a JSON Schema.
    private @Nullable String schema(Entry entry) {
        var node = entry.value("schema");
        if (node == null) {
            return null;
        }
        String text;
        if (node.isString()) {
            var value = node.asString();
            var uri = uri(value);
            try {
                text = uri == null ? value : read(uri);
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                entry.reject("schema", "cannot be read from " + value + ": " + e.getMessage());
                return null;
            }
            try {
                node = mapper.readTree(text);
            } catch (JacksonException e) {
                entry.reject("schema", "is not a valid JSON Schema: " + e.getOriginalMessage());
                return null;
            }
        } else {
            text = node.toString();
        }
        if (text.length() > MAX_SCHEMA) {
            entry.reject("schema", "has more than " + MAX_SCHEMA + " characters");
            return null;
        }
        SchemaCheck.check(node).ifPresent(reason -> entry.reject("schema", reason));
        return node.toString();
    }

    /** Gives the URI of a value, or null when the value is not a URI with a scheme. */
    private static @Nullable URI uri(String value) {
        try {
            var uri = new URI(value);
            return uri.getScheme() == null ? null : uri;
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    // The system reads the document of a URI once, at start.
    private String read(URI uri) throws IOException, InterruptedException {
        byte[] content;
        switch (uri.getScheme().toLowerCase(java.util.Locale.ROOT)) {
            case "classpath" -> {
                var path = uri.getSchemeSpecificPart().replaceFirst("^/+", "");
                try (var in = EventRegistryLoader.class.getClassLoader()
                        .getResourceAsStream(path)) {
                    if (in == null) {
                        throw new IOException("the resource does not exist");
                    }
                    content = in.readNBytes(MAX_SCHEMA * 4 + 1);
                }
            }
            case "file" -> content = Files.readAllBytes(Path.of(uri));
            case "https" -> {
                var response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                        .followRedirects(HttpClient.Redirect.NEVER).build()
                        .send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) {
                    throw new IOException("the status is " + response.statusCode());
                }
                content = response.body();
            }
            default -> throw new IOException("the scheme '" + uri.getScheme()
                    + "' is not classpath, file or https");
        }
        return new String(content, StandardCharsets.UTF_8);
    }

    // UC-001 BR-015: Event types whose prefixes overlap belong to one owner.
    private void checkPrefixes(List<Owned> entries, List<String> violations) {
        for (int i = 0; i < entries.size(); i++) {
            for (int j = i + 1; j < entries.size(); j++) {
                var first = entries.get(i);
                var second = entries.get(j);
                var a = prefix(first.name());
                var b = prefix(second.name());
                if (a != null && b != null && overlap(a, b)
                        && !first.owner().equals(second.owner())) {
                    violations.add(("prefix '%s' of event type '%s' (owner '%s') overlaps "
                            + "prefix '%s' of event type '%s' (owner '%s')").formatted(
                            a, first.name(), first.owner(), b, second.name(), second.owner()));
                }
            }
        }
    }

    private static @Nullable String prefix(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? null : name.substring(0, dot);
    }

    // UC-001 BR-019: A period has years, months, weeks, days and a time.
    static Duration parsePeriod(String text) {
        // A year is 365 days and a month is 30 days. Java gives no fixed length to them.
        int time = text.indexOf('T');
        var datePart = time < 0 ? text : text.substring(0, time);
        var result = Duration.ZERO;
        // A text with a time only, such as PT5S, has no date part.
        if (time < 0 || datePart.length() > (datePart.startsWith("-") ? 2 : 1)) {
            var date = Period.parse(datePart);
            result = Duration.ofDays(
                    date.getYears() * 365L + date.getMonths() * 30L + date.getDays());
        }
        if (time >= 0) {
            var sign = text.startsWith("-") ? "-" : "";
            result = result.plus(Duration.parse(sign + "P" + text.substring(time)));
        }
        return result;
    }

    private static boolean overlap(String a, String b) {
        return a.equals(b) || a.startsWith(b + ".") || b.startsWith(a + ".");
    }

    private record Owned(String name, String owner) {
    }

    /** One entry of the resource with the violations of all entries. */
    private final class Entry {

        private final int position;
        private final JsonNode node;
        private final List<String> violations;

        private Entry(int position, JsonNode node, List<String> violations) {
            this.position = position;
            this.node = node;
            this.violations = violations;
        }

        void reject(String field, String reason) {
            var name = node.path("name").asString("");
            var label = name.isEmpty() ? "" : " (" + name + ")";
            violations.add("entry %d%s: '%s' %s".formatted(position, label, field, reason));
        }

        @Nullable JsonNode value(String field) {
            var value = node.get(field);
            return value == null || value.isNull() ? null : value;
        }

        @Nullable String text(String field, boolean required, int maxLength) {
            var value = value(field);
            if (value == null) {
                if (required) {
                    reject(field, "is missing");
                }
                return null;
            }
            if (!value.isString() || value.asString().isBlank()) {
                reject(field, "is not a text with a value");
                return null;
            }
            if (value.asString().length() > maxLength) {
                reject(field, "has more than " + maxLength + " characters");
                return null;
            }
            return value.asString();
        }

        @Nullable Duration period(String field, @Nullable Duration maximum) {
            var value = value(field);
            if (value == null) {
                return null;
            }
            Duration period;
            try {
                period = parsePeriod(value.asString(""));
            } catch (DateTimeParseException | ArithmeticException e) {
                reject(field, "is not an ISO 8601 duration");
                return null;
            }
            if (!period.isPositive()) {
                reject(field, "is not a period above zero");
                return null;
            }
            if (maximum != null && period.compareTo(maximum) > 0) {
                reject(field, "of " + period + " is larger than the global maximum " + maximum);
                return null;
            }
            return period;
        }

        int retryLimit(int fallback) {
            var value = value("max_retry");
            if (value == null) {
                return fallback;
            }
            if (!value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 0) {
                reject("max_retry", "is not a whole number of 0 or more");
                return fallback;
            }
            return value.asInt();
        }
    }
}
