package com.docuflow.extraction;

import com.docuflow.schema.ExtractionSchema;

/**
 * Turns document text into schema-shaped data. The default implementation is
 * rule-based (labels, value parsers, table detection) and deterministic. An
 * ML/LLM-backed engine can be added behind this interface and chosen per request
 * or per field, with this one as the cheap first pass.
 */
public interface ExtractionEngine {

    String name();

    ExtractionResult extract(ExtractionInput input, ExtractionSchema schema);
}
