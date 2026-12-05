package com.docuflow.extraction;

/**
 * A line of document text. Position fields are optional (null for text taken
 * from a PDF text layer, where each line is already a full visual row).
 */
public record TextLine(String text, int page, double confidence, Integer x, Integer y, Integer height) {

    public static TextLine of(String text) {
        return new TextLine(text, 1, 1.0, null, null, null);
    }
}
