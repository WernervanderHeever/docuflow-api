package com.docuflow.jobs;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record JobView(UUID id, JobType type, JobStatus status, List<UUID> documentIds, int attempts,
                      Integer billableUnits, Instant createdAt, Instant startedAt, Instant completedAt,
                      JobError error, String statusUrl, String resultUrl) {

    public record JobError(String code, String message) {}
}
