package com.docuflow.ocr;

/** Where a page's text came from. */
public enum TextSource {
    /** Embedded text in a digital PDF: exact, fast, no OCR needed. */
    TEXT_LAYER,
    /** Optical character recognition of a rendered or scanned image. */
    OCR
}
