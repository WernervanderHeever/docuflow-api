package com.docuflow.ocr;

import java.util.List;

public record OcrPage(int pageNumber, TextSource source, double confidence, List<OcrLine> lines) {

    public String text() {
        StringBuilder sb = new StringBuilder();
        for (OcrLine l : lines) {
            if (!sb.isEmpty()) sb.append('\n');
            sb.append(l.text());
        }
        return sb.toString();
    }
}
