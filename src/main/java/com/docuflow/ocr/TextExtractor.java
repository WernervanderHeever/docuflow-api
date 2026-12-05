package com.docuflow.ocr;

import java.util.UUID;

/**
 * Public API of the OCR module: gets the text of a stored document. Digital PDFs
 * use their embedded text layer (exact and fast); scanned pages and images go
 * through OCR; Office and HTML files are converted to PDF first.
 */
public interface TextExtractor {

    DocumentText extract(UUID customerId, UUID documentId, String language);
}
