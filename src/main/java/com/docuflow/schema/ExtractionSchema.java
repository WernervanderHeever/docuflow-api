package com.docuflow.schema;

import java.util.List;
import java.util.Optional;

/** What to extract from a document and which rules the result must satisfy. Framework-free. */
public record ExtractionSchema(List<FieldDefinition> fields, List<RuleDefinition> rules) {

    public ExtractionSchema {
        fields = List.copyOf(fields);
        rules = rules == null ? List.of() : List.copyOf(rules);
    }

    public Optional<FieldDefinition> field(String name) {
        return fields.stream().filter(f -> f.name().equals(name)).findFirst();
    }
}
