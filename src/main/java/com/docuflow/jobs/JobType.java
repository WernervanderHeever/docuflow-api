package com.docuflow.jobs;

/** Kinds of asynchronous work. Each has exactly one {@link JobHandler}. */
public enum JobType {
    DOCUMENT_PARSE, OCR, PDF_OPERATION
}
