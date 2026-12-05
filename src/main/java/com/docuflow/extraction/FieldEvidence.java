package com.docuflow.extraction;

/**
 * Why a value was extracted: where it was found and how sure the engine is.
 *
 * @param method    {@code label} (found next to a matching label), {@code table} (line-item table),
 *                  or {@code heuristic} (fallback such as "largest amount on the page")
 * @param source    the document text the value was taken from
 */
public record FieldEvidence(String path, double confidence, String method, String source, int page) {}
