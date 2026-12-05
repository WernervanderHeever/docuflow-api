/**
 * Document-to-JSON: the flagship pipeline. Composes the other modules —
 * storage, OCR/text extraction, classification, schema-driven extraction and
 * validation — behind one endpoint, {@code POST /api/v1/documents/parse}.
 */
package com.docuflow.parsing;
