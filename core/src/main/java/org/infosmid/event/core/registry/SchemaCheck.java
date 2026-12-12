package org.infosmid.event.core.registry;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import tools.jackson.databind.JsonNode;

/** Checks that a value is a valid JSON Schema that needs no other document. */
final class SchemaCheck {

    private SchemaCheck() {
    }

    /** Gives the reason why the schema is not valid, or empty when it is valid. */
    static Optional<String> check(JsonNode schema) {
        if (!schema.isObject() && !schema.isBoolean()) {
            return Optional.of("is not a JSON Schema");
        }
        // UC-001 BR-019: A schema without $schema uses the draft 2020-12.
        var dialect = schema.path("$schema")
                .asString(SpecificationVersion.DRAFT_2020_12.getDialectId());
        if (SpecificationVersion.fromDialectId(dialect).isEmpty()) {
            return Optional.of("uses an unknown $schema '" + dialect + "'");
        }
        // The library has its own copy of each meta-schema.
        var metaSchemas = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        // UC-001 BR-019: A schema that refers to a document outside itself is not valid.
        var isolated = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaLoader(loader -> loader.block(iri -> true)));
        var external = external(schema, ids(schema, new HashSet<>()));
        if (external != null) {
            return Optional.of("refers to the document '" + external + "' outside itself");
        }
        try {
            Schema metaSchema = metaSchemas.getSchema(SchemaLocation.of(dialect));
            var errors = metaSchema.validate(schema);
            if (!errors.isEmpty()) {
                return Optional.of("is not a valid JSON Schema: " + errors);
            }
            isolated.getSchema(schema).initializeValidators();
            return Optional.empty();
        } catch (RuntimeException e) {
            return Optional.of("is not a valid JSON Schema: " + e.getMessage());
        }
    }

    private static Set<String> ids(JsonNode node, Set<String> ids) {
        if (node.isObject()) {
            if (node.path("$id").isString()) {
                ids.add(node.path("$id").asString());
            }
            node.forEach(child -> ids(child, ids));
        } else if (node.isArray()) {
            node.forEach(child -> ids(child, ids));
        }
        return ids;
    }

    // UC-001 BR-019: Also an unused definition must not refer to another document.
    private static String external(JsonNode node, Set<String> ids) {
        if (node.isObject()) {
            for (var name : new String[] { "$ref", "$dynamicRef" }) {
                var ref = node.path(name);
                if (ref.isString() && !ref.asString().startsWith("#")
                        && !ids.contains(ref.asString().split("#", 2)[0])) {
                    return ref.asString();
                }
            }
        }
        if (node.isObject() || node.isArray()) {
            for (var child : node) {
                var found = external(child, ids);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
