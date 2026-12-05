package com.docuflow.ocr;

import java.util.List;

/** Text of a whole document, page by page, with line-level confidence and positions. */
public record DocumentText(List<OcrPage> pages, String language, String engine) {

    public String fullText() {
        StringBuilder sb = new StringBuilder();
        for (OcrPage p : pages) {
            if (!sb.isEmpty()) sb.append("\n\f\n");
            sb.append(p.text());
        }
        return sb.toString();
    }

    public double meanConfidence() {
        return pages.stream().mapToDouble(OcrPage::confidence).average().orElse(0);
    }
}
