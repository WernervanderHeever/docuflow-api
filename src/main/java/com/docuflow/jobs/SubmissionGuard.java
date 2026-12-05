package com.docuflow.jobs;

import java.util.UUID;

/**
 * Veto point before a job is queued, e.g. plan quotas. Implemented by other
 * modules (metering) so that jobs does not depend on them.
 */
public interface SubmissionGuard {

    /** Throw an {@code ApiException} to reject the submission. */
    void check(UUID customerId, JobType type);
}
