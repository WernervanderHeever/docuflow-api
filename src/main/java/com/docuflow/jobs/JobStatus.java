package com.docuflow.jobs;

public enum JobStatus {
    QUEUED, PROCESSING, COMPLETED, FAILED;

    public boolean isTerminal() { return this == COMPLETED || this == FAILED; }
}
