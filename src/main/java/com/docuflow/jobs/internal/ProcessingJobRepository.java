package com.docuflow.jobs.internal;

import com.docuflow.jobs.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ProcessingJobRepository extends JpaRepository<ProcessingJobEntity, UUID> {

    Optional<ProcessingJobEntity> findByIdAndCustomerId(UUID id, UUID customerId);

    Page<ProcessingJobEntity> findByCustomerId(UUID customerId, Pageable pageable);

    @Query("select j.id from ProcessingJobEntity j where j.status = :queued and j.nextAttemptAt <= :now order by j.nextAttemptAt")
    List<UUID> findClaimable(@Param("queued") JobStatus queued, @Param("now") Instant now, Pageable limit);

    /**
     * Atomic claim. Only one worker (on any node) gets a row count of 1, so a job
     * is never processed twice concurrently, without needing SELECT ... FOR UPDATE.
     */
    @Modifying
    @Query("""
            update ProcessingJobEntity j
               set j.status = :processing, j.attempts = j.attempts + 1, j.startedAt = :now, j.lockedUntil = :lockedUntil
             where j.id = :id and j.status = :queued""")
    int claim(@Param("id") UUID id, @Param("queued") JobStatus queued, @Param("processing") JobStatus processing,
              @Param("now") Instant now, @Param("lockedUntil") Instant lockedUntil);

    List<ProcessingJobEntity> findTop100ByStatusAndLockedUntilBefore(JobStatus status, Instant now);
}
