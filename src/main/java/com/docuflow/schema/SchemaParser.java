package com.docuflow.schema;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Parses customer-supplied schemas from decoded JSON ({@code Map}/{@code List}/scalars). Framework-free.
 *
 * <p>Two forms are accepted:
 * <pre>
 * // Shorthand: field name -> type, or field name -> definition object
 * {"invoice_number": "string", "total_amount": {"type": "decimal", "required": true}}
 *
 * // Full form, which also allows cross-field rules
 * {"fields": [{"name": "invoice_number", "type": "string", "aliases": ["Inv No"]}],
 *  "rules":  [{"type": "sum", "fields": ["subtotal", "tax_amount"], "equals": "total_amount"}]}
 * </pre>
 * Unknown keys are rejected so that typos ("requried") surface immediately.
 * All problems are collected and reported together.
 */
public final class SchemaParser {

    public static final int MAX_FIELDS = 200;
    public static final int MAX_DEPTH = 4;
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}");
    private static final Set<String> FIELD_KEYS = Set.of("name", "type", "required", "description", "aliases", "pattern",
            "format", "minimum", "maximum", "enum", "properties", "items");

    public ExtractionSchema parse(Object json) {
        List<String> problems = new ArrayList<>();
        int[] count = {0};
        if (!(json instanceof Map<?, ?> root) || root.isEmpty()) {
            throw new SchemaDefinitionException(List.of("Schema must be a non-empty JSON object"));
        }
        List<FieldDefinition> fields;
        List<RuleDefinition> rules = new ArrayList<>();
        if (root.containsKey("fields")) {
            for (Object k : root.keySet()) {
                if (!k.equals("fields") && !k.equals("rules")) problems.add("Unknown top-level key '" + k + "'");
            }
            fields = parseFieldCollection(root.get("fields"), "", 1, problems, count);
            Object rawRules = root.get("rules");
            if (rawRules != null) {
                if (rawRules instanceof List<?> list) {
                    for (int i = 0; i < list.size(); i++) parseRule(list.get(i), "rules[" + i + "]", rules, problems);
                } else {
                    problems.add("'rules' must be an array");
                }
            }
        } else {
            fields = parseFieldCollection(root, "", 1, problems, count);
        }
        if (fields.isEmpty() && problems.isEmpty()) problems.add("Schema must define at least one field");
        if (count[0] > MAX_FIELDS) problems.add("Schema defines more than " + MAX_FIELDS + " fields");

        ExtractionSchema schema = new ExtractionSchema(fields, rules);
        if (problems.isEmpty()) checkRuleReferences(schema, problems);
        if (!problems.isEmpty()) throw new SchemaDefinitionException(problems);
        return schema;
    }

    private List<FieldDefinition> parseFieldCollection(Object raw, String path, int depth, List<String> problems, int[] count) {
        List<FieldDefinition> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (raw instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String name = String.valueOf(e.getKey());
                FieldDefinition f = parseField(name, e.getValue(), join(path, name), depth, problems, count);
                if (f != null && !seen.add(f.name())) problems.add("Duplicate field '" + join(path, f.name()) + "'");
                if (f != null) out.add(f);
            }
        } else if (raw instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (!(item instanceof Map<?, ?> m) || !(m.get("name") instanceof String name)) {
                    problems.add("Field at " + join(path, "[" + i + "]") + " must be an object with a string 'name'");
                    continue;
                }
                FieldDefinition f = parseField(name, item, join(path, name), depth, problems, count);
                if (f != null && !seen.add(f.name())) problems.add("Duplicate field '" + join(path, f.name()) + "'");
                if (f != null) out.add(f);
            }
        } else {
            problems.add("'" + (path.isEmpty() ? "fields" : path) + "' must be an object or an array of fields");
        }
        return out;
    }

    private FieldDefinition parseField(String name, Object raw, String path, int depth, List<String> problems, int[] count) {
        count[0]++;
        if (!NAME.matcher(name).matches()) {
            problems.add("Invalid field name '" + path + "' (letters, digits and underscores; must start with a letter; max 64)");
            return null;
        }
        if (depth > MAX_DEPTH) {
            problems.add("'" + path + "' is nested deeper than " + MAX_DEPTH + " levels");
            return null;
        }
        if (raw instanceof String typeName) {
            Optional<FieldType> type = FieldType.parse(typeName);
            if (type.isEmpty()) {
                problems.add("'" + path + "' has unknown type '" + typeName + "'");
                return null;
            }
            if (!type.get().isScalar()) {
                problems.add("'" + path + "' of type " + type.get().jsonName() + " needs a definition object with "
                        + (type.get() == FieldType.OBJECT ? "'properties'" : "'items'"));
                return null;
            }
            return FieldDefinition.simple(name, type.get());
        }
        if (!(raw instanceof Map<?, ?> def)) {
            problems.add("'" + path + "' must be a type name or a definition object");
            return null;
        }
        for (Object k : def.keySet()) {
            if (!FIELD_KEYS.contains(String.valueOf(k))) problems.add("'" + path + "' has unknown key '" + k + "'");
        }
        Optional<FieldType> type = def.get("type") instanceof String t ? FieldType.parse(t) : Optional.empty();
        if (type.isEmpty()) {
            problems.add("'" + path + "' needs a valid 'type' (string, integer, decimal, boolean, date, currency, object, array)");
            return null;
        }
        boolean required = bool(def.get("required"), path + ".required", problems);
        String description = string(def.get("description"), path + ".description", 500, problems);
        List<String> aliases = stringList(def.get("aliases"), path + ".aliases", 20, 100, problems);
        String pattern = string(def.get("pattern"), path + ".pattern", 500, problems);
        if (pattern != null) {
            try {
                Pattern.compile(pattern);
            } catch (PatternSyntaxException e) {
                problems.add("'" + path + ".pattern' is not a valid regular expression");
            }
        }
        String format = string(def.get("format"), path + ".format", 50, problems);
        if (format != null && !FieldDefinition.KNOWN_FORMATS.contains(format)) {
            problems.add("'" + path + ".format' must be one of " + new TreeSet<>(FieldDefinition.KNOWN_FORMATS));
        }
        BigDecimal min = decimal(def.get("minimum"), path + ".minimum", problems);
        BigDecimal max = decimal(def.get("maximum"), path + ".maximum", problems);
        if (min != null && max != null && min.compareTo(max) > 0) problems.add("'" + path + "' has minimum greater than maximum");
        List<String> allowed = stringList(def.get("enum"), path + ".enum", 200, 200, problems);

        List<FieldDefinition> properties = List.of();
        FieldDefinition items = null;
        if (type.get() == FieldType.OBJECT) {
            if (def.get("properties") == null) problems.add("'" + path + "' (object) needs 'properties'");
            else properties = parseFieldCollection(def.get("properties"), path, depth + 1, problems, count);
        } else if (def.containsKey("properties")) {
            problems.add("'" + path + "' only object fields may have 'properties'");
        }
        if (type.get() == FieldType.ARRAY) {
            Object rawItems = def.get("items");
            if (rawItems == null) problems.add("'" + path + "' (array) needs 'items'");
            else items = parseField("item", rawItems, path + "[]", depth + 1, problems, count);
        } else if (def.containsKey("items")) {
            problems.add("'" + path + "' only array fields may have 'items'");
        }
        return new FieldDefinition(name, type.get(), required, description, aliases, pattern, format, min, max, allowed, properties, items);
    }

    private void parseRule(Object raw, String path, List<RuleDefinition> out, List<String> problems) {
        if (!(raw instanceof Map<?, ?> m) || !(m.get("type") instanceof String type)) {
            problems.add(path + " must be an object with a string 'type'");
            return;
        }
        if (!RuleDefinition.KNOWN_TYPES.contains(type)) {
            problems.add(path + " has unknown type '" + type + "' (expected one of " + new TreeSet<>(RuleDefinition.KNOWN_TYPES) + ")");
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        m.forEach((k, v) -> { if (!"type".equals(k)) params.put(String.valueOf(k), v); });
        out.add(new RuleDefinition(type, params));
    }

    private void checkRuleReferences(ExtractionSchema schema, List<String> problems) {
        for (int i = 0; i < schema.rules().size(); i++) {
            RuleDefinition r = schema.rules().get(i);
            String p = "rules[" + i + "]";
            switch (r.type()) {
                case "sum" -> {
                    if (!(r.params().get("fields") instanceof List<?> fs) || fs.size() < 2) {
                        problems.add(p + " (sum) needs 'fields' with at least two field names");
                    } else {
                        fs.forEach(f -> requireField(schema, String.valueOf(f), p, Set.of(FieldType.DECIMAL, FieldType.INTEGER), problems));
                    }
                    requireField(schema, r.params().get("equals"), p, Set.of(FieldType.DECIMAL, FieldType.INTEGER), problems);
                    checkTolerance(r, p, problems);
                }
                case "items_sum" -> {
                    Object items = r.params().get("items");
                    Optional<FieldDefinition> arr = items instanceof String s ? schema.field(s) : Optional.empty();
                    if (arr.isEmpty() || arr.get().type() != FieldType.ARRAY || arr.get().items() == null
                            || arr.get().items().type() != FieldType.OBJECT) {
                        problems.add(p + " (items_sum) 'items' must name an array-of-objects field");
                    } else if (!(r.params().get("item_field") instanceof String itemField)
                            || arr.get().items().properties().stream().noneMatch(f -> f.name().equals(itemField))) {
                        problems.add(p + " (items_sum) 'item_field' must name a property of the array items");
                    }
                    requireField(schema, r.params().get("equals"), p, Set.of(FieldType.DECIMAL, FieldType.INTEGER), problems);
                    checkTolerance(r, p, problems);
                }
                case "date_order" -> {
                    requireField(schema, r.params().get("earlier"), p, Set.of(FieldType.DATE), problems);
                    requireField(schema, r.params().get("later"), p, Set.of(FieldType.DATE), problems);
                }
                default -> { }
            }
        }
    }

    private static void requireField(ExtractionSchema schema, Object name, String rulePath, Set<FieldType> types, List<String> problems) {
        if (!(name instanceof String s)) {
            problems.add(rulePath + " is missing a field reference");
            return;
        }
        Optional<FieldDefinition> f = schema.field(s);
        if (f.isEmpty()) problems.add(rulePath + " refers to unknown top-level field '" + s + "'");
        else if (!types.contains(f.get().type())) problems.add(rulePath + " field '" + s + "' must be of type " + types);
    }

    private static void checkTolerance(RuleDefinition r, String p, List<String> problems) {
        Object t = r.params().get("tolerance");
        if (t != null && (!(t instanceof Number n) || n.doubleValue() < 0)) problems.add(p + " 'tolerance' must be a non-negative number");
    }

    private static boolean bool(Object v, String path, List<String> problems) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        problems.add("'" + path + "' must be true or false");
        return false;
    }

    private static String string(Object v, String path, int maxLen, List<String> problems) {
        if (v == null) return null;
        if (v instanceof String s && s.length() <= maxLen) return s;
        problems.add("'" + path + "' must be a string of at most " + maxLen + " characters");
        return null;
    }

    private static List<String> stringList(Object v, String path, int maxItems, int maxLen, List<String> problems) {
        if (v == null) return List.of();
        if (v instanceof List<?> l && l.size() <= maxItems && l.stream().allMatch(x -> x instanceof String s && !s.isBlank() && s.length() <= maxLen)) {
            return l.stream().map(String.class::cast).toList();
        }
        problems.add("'" + path + "' must be an array of at most " + maxItems + " non-empty strings");
        return List.of();
    }

    private static BigDecimal decimal(Object v, String path, List<String> problems) {
        if (v == null) return null;
        if (v instanceof Number n) return new BigDecimal(n.toString());
        problems.add("'" + path + "' must be a number");
        return null;
    }

    private static String join(String path, String name) {
        return path.isEmpty() ? name : path + "." + name;
    }
}
