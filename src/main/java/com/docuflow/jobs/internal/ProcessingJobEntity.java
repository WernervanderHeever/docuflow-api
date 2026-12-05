package com.docuflow.jobs.internal;

import com.docuflow.jobs.JobStatus;
import com.docuflow.jobs.JobType;
import com.docuflow.jobs.JobView;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "processing_jobs")
class ProcessingJobEntity {

    @Id
    private UUID id;
    @Column(name = "customer_id")
    private UUID customerId;
    @Enumerated(EnumType.STRING)
    @Column(name = "job_type")
    private JobType type;
    @Enumerated(EnumType.STRING)
    private JobStatus status;
    @Column(name = "document_ids")
    private String documentIds;
    @JdbcTypeCode(SqlTypes.JSON)
    private String params;
    @JdbcTypeCode(SqlTypes.JSON)
    private String result;
    @Column(name = "error_code")
    private String errorCode;
    @Column(name = "error_message")
    private String errorMessage;
    private int attempts;
    @Column(name = "max_attempts")
    private int maxAttempts;
    @Column(name = "billable_units")
    private Integer billableUnits;
    @Column(name = "created_at")
    private Instant createdAt;
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "completed_at")
    private Instant completedAt;
    @Column(name = "locked_until")
    private Instant lockedUntil;

    protected ProcessingJobEntity() {}

    ProcessingJobEntity(UUID customerId, JobType type, List<UUID> documentIds, String paramsJson, int maxAttempts) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.type = type;
        this.status = JobStatus.QUEUED;
        this.documentIds = documentIds.stream().map(UUID::toString).collect(Collectors.joining(","));
        this.params = paramsJson;
        this.maxAttempts = maxAttempts;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
    }

    void complete(String resultJson, int units) {
        this.status = JobStatus.COMPLETED;
        this.result = resultJson;
        this.billableUnits = units;
        this.completedAt = Instant.now();
        this.lockedUntil = null;
        this.errorCode = null;
        this.errorMessage = null;
    }

    void fail(String code, String message) {
        this.status = JobStatus.FAILED;
        this.errorCode = code;
        this.errorMessage = truncate(message);
        this.completedAt = Instant.now();
        this.lockedUntil = null;
    }

    void retryLater(String code, String message, Instant when) {
        this.status = JobStatus.QUEUED;
        this.errorCode = code;
        this.errorMessage = truncate(message);
        this.nextAttemptAt = when;
        this.lockedUntil = null;
    }

    boolean hasAttemptsLeft() { return attempts < maxAttempts; }

    List<UUID> documentIdList() {
        if (documentIds == null || documentIds.isBlank()) return List.of();
        return Arrays.stream(documentIds.split(",")).map(UUID::fromString).toList();
    }

    JobView toView() {
        String base = "/api/v1/jobs/" + id;
        return new JobView(id, type, status, documentIdList(), attempts, billableUnits, createdAt, startedAt,
                completedAt, errorCode == null ? null : new JobView.JobError(errorCode, errorMessage),
                base, status == JobStatus.COMPLETED ? base + "/result" : null);
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() > 1000 ? s.substring(0, 1000) : s;
    }

    UUID getId() { return id; }
    UUID getCustomerId() { return customerId; }
    JobType getType() { return type; }
    JobStatus getStatus() { return status; }
    String getParams() { return params; }
    String getResult() { return result; }
    int getAttempts() { return attempts; }
    Instant getCreatedAt() { return createdAt; }
}
