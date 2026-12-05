package com.docuflow.conversion;

import com.docuflow.storage.FileType;

/**
 * Public API of the conversion module used by other modules (e.g. OCR converts
 * DOCX to PDF before reading its text).
 */
public interface OfficeConversion {

    /** Converts DOCX, XLSX, PPTX or HTML to PDF. */
    byte[] toPdf(byte[] content, FileType sourceType);
}
