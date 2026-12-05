package com.docuflow.schema;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public enum FieldType {
    STRING, INTEGER, DECIMAL, BOOLEAN, DATE, CURRENCY, OBJECT, ARRAY;

    private static final Map<String, FieldType> ALIASES = Map.ofEntries(
            Map.entry("string", STRING), Map.entry("text", STRING),
            Map.entry("integer", INTEGER), Map.entry("int", INTEGER),
            Map.entry("decimal", DECIMAL), Map.entry("number", DECIMAL), Map.entry("amount", DECIMAL), Map.entry("money", DECIMAL),
            Map.entry("boolean", BOOLEAN), Map.entry("bool", BOOLEAN),
            Map.entry("date", DATE),
            Map.entry("currency", CURRENCY),
            Map.entry("object", OBJECT),
            Map.entry("array", ARRAY), Map.entry("list", ARRAY));

    public static Optional<FieldType> parse(String s) {
        return s == null ? Optional.empty() : Optional.ofNullable(ALIASES.get(s.trim().toLowerCase(Locale.ROOT)));
    }

    public String jsonName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isScalar() {
        return this != OBJECT && this != ARRAY;
    }
}
