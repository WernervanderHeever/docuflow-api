package com.docuflow.extraction;

import java.util.Map;

/** Document type guess with a 0..1 confidence and the raw per-type scores. */
public record Classification(String documentType, double confidence, Map<String, Double> scores) {

    public static final String UNKNOWN = "unknown";
}
