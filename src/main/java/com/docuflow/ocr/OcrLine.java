package com.docuflow.ocr;

/**
 * One line of text. {@code confidence} is 0..1; {@code bbox} is null for text
 * taken from a PDF's embedded text layer (exact, so confidence 1.0).
 */
public record OcrLine(String text, double confidence, BoundingBox bbox) {}
