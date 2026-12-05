package com.docuflow.conversion;

import java.util.Arrays;
import java.util.Optional;

/** PDF operations exposed as {@code POST /api/v1/pdf/{operation}}. */
public enum PdfOperation {
    /** DOCX, XLSX, PPTX, HTML or image -> PDF. */
    CONVERT("convert", 1, 1),
    MERGE("merge", 2, 50),
    SPLIT("split", 1, 1),
    EXTRACT_PAGES("extract-pages", 1, 1),
    ROTATE("rotate", 1, 1),
    COMPRESS("compress", 1, 1),
    TO_IMAGES("images", 1, 1),
    IMAGES_TO_PDF("from-images", 1, 100),
    WATERMARK("watermark", 1, 1),
    METADATA("metadata", 1, 1),
    REMOVE_METADATA("remove-metadata", 1, 1),
    PROTECT("protect", 1, 1);

    private final String path;
    private final int minInputs;
    private final int maxInputs;

    PdfOperation(String path, int minInputs, int maxInputs) {
        this.path = path;
        this.minInputs = minInputs;
        this.maxInputs = maxInputs;
    }

    public String path() { return path; }
    public int minInputs() { return minInputs; }
    public int maxInputs() { return maxInputs; }

    public static Optional<PdfOperation> fromPath(String path) {
        return Arrays.stream(values()).filter(o -> o.path.equals(path)).findFirst();
    }
}
