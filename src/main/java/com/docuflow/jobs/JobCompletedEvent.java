package com.docuflow.jobs;

import java.time.Instant;
import java.util.UUID;

/** Published after a job completes successfully and its result is committed. */
public record JobCompletedEvent(UUID jobId, UUID customerId, JobType type, int billableUnits, Instant completedAt) {}
