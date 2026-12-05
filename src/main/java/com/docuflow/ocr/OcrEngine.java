package com.docuflow.ocr;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Pluggable OCR engine. The default wraps the Tesseract CLI; a cloud provider
 * (AWS Textract, Azure Document Intelligence, Google Document AI) can be swapped
 * in behind this interface without touching callers.
 */
public interface OcrEngine {

    String name();

    /**
     * Recognises text in an image file. Multi-page images (TIFF) yield one
     * {@link OcrPage} per page, numbered from {@code firstPageNumber}.
     */
    List<OcrPage> recognise(Path image, int firstPageNumber, String language) throws IOException;
}
