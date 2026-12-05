package com.docuflow.metering.internal;

import com.docuflow.jobs.JobType;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "usage_records")
class UsageRecordEntity {

    @Id
    private UUID id;
    @Column(name = "customer_id")
    private UUID customerId;
    @Column(name = "job_id")
    private UUID jobId;
    @Enumerated(EnumType.STRING)
    @Column(name = "job_type")
    private JobType jobType;
    private int units;
    @Column(name = "recorded_at")
    private Instant recordedAt;

    protected UsageRecordEntity() {}

    UsageRecordEntity(UUID customerId, UUID jobId, JobType jobType, int units, Instant recordedAt) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.jobId = jobId;
        this.jobType = jobType;
        this.units = units;
        this.recordedAt = recordedAt;
    }
}
