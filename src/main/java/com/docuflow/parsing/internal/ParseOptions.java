package com.docuflow.parsing.internal;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Options for a parse request. Choose the schema with at most one of
 * {@code schema_id}, {@code extraction_schema}; otherwise the built-in schema for
 * {@code document_type} (given or detected) is used.
 */
record ParseOptions(UUID documentId,
                    @Pattern(regexp = "[a-z_]{2,40}") String documentType,
                    UUID schemaId,
                    JsonNode extractionSchema,
                    @Pattern(regexp = "[a-z_]{3,10}(\\+[a-z_]{3,10}){0,4}") String language,
                    Boolean includeText,
                    Boolean includeEvidence) {

    static ParseOptions empty() {
        return new ParseOptions(null, null, null, null, null, null, null);
    }

    ParseOptions withDocumentId(UUID id) {
        return new ParseOptions(id, documentType, schemaId, extractionSchema, language, includeText, includeEvidence);
    }
}
