package com.docuflow.extraction;

import java.util.List;
import java.util.Map;

/**
 * Extracted data in schema shape (missing values are null) plus per-field evidence.
 * Values are String, BigDecimal, Long, Boolean, ISO-8601 date strings, Map or List.
 */
public record ExtractionResult(Map<String, Object> data, List<FieldEvidence> evidence) {}
