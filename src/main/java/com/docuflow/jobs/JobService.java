package com.docuflow.jobs;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/** Public API of the jobs module. */
public interface JobService {

    /** Queues a job after running all {@link SubmissionGuard}s (quota checks etc.). */
    JobView submit(UUID customerId, JobType type, List<UUID> documentIds, JsonNode params);

    JobView get(UUID customerId, UUID jobId);
}
