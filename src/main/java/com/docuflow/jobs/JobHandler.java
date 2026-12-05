package com.docuflow.jobs;

/**
 * SPI implemented by feature modules (parsing, OCR, conversion). The jobs module
 * owns queuing, retries and status; handlers only do the work. Handlers must be
 * idempotent: a job can run again after a crash or a lock timeout.
 */
public interface JobHandler {

    JobType type();

    JobOutcome handle(JobContext context) throws Exception;
}
