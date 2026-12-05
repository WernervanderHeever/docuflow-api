package com.docuflow.schema;

import java.util.UUID;

/** Public API of the schema module for other modules. */
public interface SchemaRegistry {

    /** A saved schema owned by the customer, or a 404 {@code ApiException}. */
    StoredSchema get(UUID customerId, UUID schemaId);

    /** Parses an inline schema from decoded JSON, or throws a 400 {@code ApiException} listing every problem. */
    ExtractionSchema parseInline(Object json);

    /** Canonical JSON form of a schema (for storing in job parameters and echoing back). */
    java.util.Map<String, Object> canonical(ExtractionSchema schema);
}
