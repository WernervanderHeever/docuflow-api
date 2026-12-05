package com.docuflow.schema;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Writes a schema back to canonical full-form JSON structures. Framework-free. */
public final class SchemaSerializer {

    public Map<String, Object> toMap(ExtractionSchema schema) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("fields", schema.fields().stream().map(this::field).toList());
        if (!schema.rules().isEmpty()) {
            List<Map<String, Object>> rules = new ArrayList<>();
            for (RuleDefinition r : schema.rules()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("type", r.type());
                m.putAll(r.params());
                rules.add(m);
            }
            root.put("rules", rules);
        }
        return root;
    }

    private Map<String, Object> field(FieldDefinition f) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (!"item".equals(f.name()) || f.type() != FieldType.OBJECT) m.put("name", f.name());
        m.put("type", f.type().jsonName());
        if (f.required()) m.put("required", true);
        if (f.description() != null) m.put("description", f.description());
        if (!f.aliases().isEmpty()) m.put("aliases", f.aliases());
        if (f.pattern() != null) m.put("pattern", f.pattern());
        if (f.format() != null) m.put("format", f.format());
        if (f.minimum() != null) m.put("minimum", f.minimum());
        if (f.maximum() != null) m.put("maximum", f.maximum());
        if (!f.allowedValues().isEmpty()) m.put("enum", f.allowedValues());
        if (f.type() == FieldType.OBJECT) m.put("properties", f.properties().stream().map(this::field).toList());
        if (f.type() == FieldType.ARRAY && f.items() != null) {
            Map<String, Object> items = field(f.items());
            items.remove("name");
            m.put("items", items);
        }
        return m;
    }
}
