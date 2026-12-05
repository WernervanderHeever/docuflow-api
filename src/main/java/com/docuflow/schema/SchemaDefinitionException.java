package com.docuflow.schema;

import java.util.List;

/** The supplied schema is invalid. Carries every problem found, not just the first. */
public class SchemaDefinitionException extends RuntimeException {

    private final List<String> problems;

    public SchemaDefinitionException(List<String> problems) {
        super("Invalid extraction schema: " + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
