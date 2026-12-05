package com.docuflow.extraction;

import java.util.List;

public record ExtractionInput(List<TextLine> lines) {

    public ExtractionInput {
        lines = List.copyOf(lines);
    }

    public static ExtractionInput ofText(String text) {
        return new ExtractionInput(text.lines().map(TextLine::of).toList());
    }

    public String fullText() {
        StringBuilder sb = new StringBuilder();
        for (TextLine l : lines) {
            if (!sb.isEmpty()) sb.append('\n');
            sb.append(l.text());
        }
        return sb.toString();
    }
}
