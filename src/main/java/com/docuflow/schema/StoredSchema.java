package com.docuflow.schema;

import java.time.Instant;
import java.util.UUID;

/** A customer's saved, versioned schema. Saving the same name again creates a new version. */
public record StoredSchema(UUID id, String name, String description, int version, ExtractionSchema schema, Instant createdAt) {}
