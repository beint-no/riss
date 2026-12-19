package no.beint.riss.mcp;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

final class SchemaCheck {
    private static final String[] COMBINATORS = {"allOf", "anyOf", "oneOf"};

    private SchemaCheck() {}

    private static final class State {
        final boolean output;
        McpRuntime.SchemaDiagnostic diagnostic;
        State(boolean output) { this.output = output; }
        String property(String path, String key) { return path + (output ? "/" + pointer(key) : "." + key); }
        String index(String path, int index) { return path + (output ? "/" + index : "[" + index + "]"); }
        IllegalArgumentException fail(String message, String path, String keyword, String expected, Object value) {
            diagnostic = new McpRuntime.SchemaDiagnostic(path, keyword, expected,
                    keyword.equals("required") ? "missing" : typeOf(value));
            return new IllegalArgumentException(message);
        }
    }

    static McpRuntime.SchemaDiagnostic diagnostic(Object value, Map<String, Object> schema) {
        var state = new State(true);
        try { check(value, schema, schema, "", 0, state); return null; }
        catch (IllegalArgumentException failure) {
            return state.diagnostic != null ? state.diagnostic
                    : new McpRuntime.SchemaDiagnostic("", "schema", "compiled_contract", "unknown");
        }
    }

    private static String typeOf(Object value) {
        if (value == null) return "null";
        if (value instanceof Map<?, ?>) return "object";
        if (value instanceof List<?>) return "array";
        if (value instanceof String) return "string";
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Number) return matches(value, "integer") ? "integer" : "number";
        return "unknown";
    }

    private static String pointer(String key) { return key.replace("~", "~0").replace("/", "~1"); }

    static void validate(Object value, Map<String, Object> schema) { check(value, schema, schema, "arguments", 0, new State(false)); }

    private static void check(Object value, Object schemaValue, Map<String, Object> root, String path, int depth, State state) {
        if (depth > 96) throw state.fail(path + ": schema nesting limit exceeded", path, "depth", "maximum_depth", value);
        if (Boolean.TRUE.equals(schemaValue)) return;
        if (Boolean.FALSE.equals(schemaValue)) throw state.fail(path + ": value is not allowed", path, "false", "no_value", value);
        var schema = Json.object(schemaValue);
        if (schema.get("$ref") instanceof String ref) {
            if (!ref.startsWith("#/$defs/")) throw new IllegalArgumentException("Unsupported catalog schema reference");
            var key = ref.substring(8).replace("~1", "/").replace("~0", "~");
            check(value, Json.object(root.get("$defs")).get(key), root, path, depth + 1, state);
        }
        for (var keyword : COMBINATORS) {
            if (!(schema.get(keyword) instanceof List<?> variants)) continue;
            int matches = 0;
            for (var variant : variants) {
                try { check(value, variant, root, path, depth + 1, state); matches++; }
                catch (IllegalArgumentException failure) { if (state.output && keyword.equals("allOf")) throw failure; }
            }
            if (keyword.equals("allOf") && matches != variants.size() || keyword.equals("anyOf") && matches == 0
                    || keyword.equals("oneOf") && matches != 1)
                throw state.fail(path + ": does not satisfy " + keyword, path, keyword, "schema_constraint", value);
        }
        if (schema.get("type") instanceof String type && !matches(value, type))
            throw state.fail(path + ": expected " + type, path, "type", type, value);
        if (schema.get("type") instanceof List<?> types) {
            boolean matchedType = false;
            for (var type : types) {
                if (matches(value, Json.string(type))) { matchedType = true; break; }
            }
            if (!matchedType)
                throw state.fail(path + ": unexpected JSON type", path, "type", String.join("|", types.stream().map(Json::string).toList()), value);
        }
        if (schema.get("enum") instanceof List<?> values) {
            boolean matchedEnum = false;
            for (var candidate : values) {
                if (equivalent(candidate, value)) { matchedEnum = true; break; }
            }
            if (!matchedEnum)
                throw state.fail(path + ": value is outside the enum", path, "enum", "schema_constraint", value);
        }
        if (schema.containsKey("const") && !equivalent(schema.get("const"), value))
            throw state.fail(path + ": unexpected constant", path, "const", "schema_constraint", value);
        if (value instanceof Map<?, ?>) {
            var object = Json.object(value);
            if (schema.get("required") instanceof List<?> requiredList) {
                for (var required : requiredList)
                    if (!object.containsKey(required)) throw state.fail(path + ": missing " + required, state.property(path, Json.string(required)), "required", "present", null);
            } else if (schema.containsKey("required")) {
                Json.list(schema.get("required"));
            }
            var properties = Json.objectOrEmpty(schema.get("properties"));
            boolean hasAdditional = schema.containsKey("additionalProperties");
            var additional = hasAdditional ? schema.get("additionalProperties") : null;
            for (var entry : object.entrySet()) {
                var key = entry.getKey();
                var propSchema = properties.get(key);
                if (propSchema != null || properties.containsKey(key)) check(entry.getValue(), propSchema, root, state.property(path, key), depth + 1, state);
                else if (hasAdditional) check(entry.getValue(), additional, root, state.property(path, state.output ? "<additional-property>" : key), depth + 1, state);
            }
            size(object.size(), schema, "minProperties", "maxProperties", path, value, state);
        }
        if (value instanceof List<?> list) {
            size(list.size(), schema, "minItems", "maxItems", path, value, state);
            if (schema.containsKey("items")) {
                var itemSchema = schema.get("items");
                for (int i = 0; i < list.size(); i++) check(list.get(i), itemSchema, root, state.index(path, i), depth + 1, state);
            }
        }
        if (value instanceof String string && (schema.get("minLength") instanceof Number || schema.get("maxLength") instanceof Number)) {
            size(string.codePointCount(0, string.length()), schema, "minLength", "maxLength", path, value, state);
        }
        if (value instanceof Number number) {
            var min = schema.get("minimum") instanceof Number n ? n : null;
            var max = schema.get("maximum") instanceof Number n ? n : null;
            var exMin = schema.get("exclusiveMinimum") instanceof Number n ? n : null;
            var exMax = schema.get("exclusiveMaximum") instanceof Number n ? n : null;
            if (min != null || max != null || exMin != null || exMax != null) {
                var decimal = decimal(number);
                if (min != null) bound(decimal, min, "minimum", -1, false, path, value, state);
                if (max != null) bound(decimal, max, "maximum", 1, false, path, value, state);
                if (exMin != null) bound(decimal, exMin, "exclusiveMinimum", -1, true, path, value, state);
                if (exMax != null) bound(decimal, exMax, "exclusiveMaximum", 1, true, path, value, state);
            }
        }
    }

    private static void bound(BigDecimal value, Number bound, String key, int invalidDirection, boolean exclusive, String path, Object actual, State state) {
        int direction = value.compareTo(decimal(bound));
        if (direction == invalidDirection || exclusive && direction == 0) throw state.fail(path + ": violates " + key, path, key, "schema_constraint", actual);
    }

    private static void size(int value, Map<String, Object> schema, String min, String max, String path, Object actual, State state) {
        var minBound = schema.get(min) instanceof Number n ? n : null;
        var maxBound = schema.get(max) instanceof Number n ? n : null;
        if (minBound == null && maxBound == null) return;
        var decimal = BigDecimal.valueOf(value);
        if (minBound != null) bound(decimal, minBound, min, -1, false, path, actual, state);
        if (maxBound != null) bound(decimal, maxBound, max, 1, false, path, actual, state);
    }

    private static BigDecimal decimal(Number number) {
        return number instanceof BigDecimal value ? value : new BigDecimal(number.toString());
    }

    private static boolean equivalent(Object left, Object right) {
        if (left instanceof Number a && right instanceof Number b) return decimal(a).compareTo(decimal(b)) == 0;
        if (left instanceof List<?> a && right instanceof List<?> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) {
                if (!equivalent(a.get(i), b.get(i))) return false;
            }
            return true;
        }
        if (left instanceof Map<?, ?> a && right instanceof Map<?, ?> b) {
            if (a.size() != b.size()) return false;
            for (var entry : a.entrySet()) {
                var key = entry.getKey();
                if (!b.containsKey(key) || !equivalent(entry.getValue(), b.get(key))) return false;
            }
            return true;
        }
        return java.util.Objects.equals(left, right);
    }

    private static boolean matches(Object value, String type) {
        return switch (type) {
            case "null" -> value == null;
            case "object" -> value instanceof Map<?, ?>;
            case "array" -> value instanceof List<?>;
            case "string" -> value instanceof String;
            case "boolean" -> value instanceof Boolean;
            case "number" -> value instanceof Number;
            case "integer" -> value instanceof Number number && decimal(number).stripTrailingZeros().scale() <= 0;
            default -> throw new IllegalArgumentException("Unsupported schema type: " + type);
        };
    }
}
