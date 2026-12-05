package com.docuflow.jobs.internal;

import com.docuflow.shared.ApiException;
import com.docuflow.jobs.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/**
 * Polls the job table, claims work atomically and runs it on the job executor.
 * Safe to run on several application nodes at once: the conditional UPDATE in
 * {@link ProcessingJobRepository#claim} guarantees one owner per job.
 *
 * <p>The table-backed queue keeps the MVP to one piece of infrastructure
 * (Postgres). Swapping to RabbitMQ later only replaces this class: handlers,
 * statuses and the API stay the same.
 */
@Component
class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);

    private final ProcessingJobRepository repository;
    private final ThreadPoolTaskExecutor executor;
    private final TransactionTemplate tx;
    private final ObjectMapper mapper;
    private final ApplicationEventPublisher events;
    private final JobProperties props;
    private final Map<JobType, JobHandler> handlers = new EnumMap<>(JobType.class);
    private final Semaphore capacity;

    JobWorker(ProcessingJobRepository repository, ThreadPoolTaskExecutor jobExecutor, PlatformTransactionManager txManager,
              ObjectMapper mapper, ApplicationEventPublisher events, JobProperties props, List<JobHandler> handlerList) {
        this.repository = repository;
        this.executor = jobExecutor;
        this.tx = new TransactionTemplate(txManager);
        this.mapper = mapper;
        this.events = events;
        this.props = props;
        this.capacity = new Semaphore(props.workerThreads());
        for (JobHandler h : handlerList) {
            if (handlers.put(h.type(), h) != null) {
                throw new IllegalStateException("Duplicate JobHandler for " + h.type());
            }
        }
    }

    @Scheduled(fixedDelayString = "${docuflow.jobs.poll-interval-ms:500}", initialDelay = 2_000)
    void poll() {
        int free = capacity.availablePermits();
        if (free == 0) return;
        List<UUID> candidates = repository.findClaimable(JobStatus.QUEUED, Instant.now(), PageRequest.of(0, free));
        for (UUID id : candidates) {
            if (!capacity.tryAcquire()) return;
            boolean claimed = Boolean.TRUE.equals(tx.execute(s -> {
                Instant now = Instant.now();
                return repository.claim(id, JobStatus.QUEUED, JobStatus.PROCESSING, now, now.plus(props.lockTimeout())) == 1;
            }));
            if (!claimed) {
                capacity.release();
                continue;
            }
            try {
                executor.execute(() -> {
                    try {
                        run(id);
                    } finally {
                        capacity.release();
                    }
                });
            } catch (RuntimeException rejected) {
                capacity.release();
                tx.executeWithoutResult(s -> repository.findById(id).ifPresent(j ->
                        j.retryLater("WORKER_BUSY", "Worker pool rejected the job", Instant.now().plusSeconds(5))));
            }
        }
    }

    /** Recovers jobs whose worker died mid-flight (node crash, OOM) once their lock expires. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    void recoverStale() {
        tx.executeWithoutResult(s -> {
            for (ProcessingJobEntity job : repository.findTop100ByStatusAndLockedUntilBefore(JobStatus.PROCESSING, Instant.now())) {
                if (job.hasAttemptsLeft()) {
                    job.retryLater("LOCK_EXPIRED", "Processing exceeded the lock timeout; retrying", Instant.now());
                } else {
                    job.fail("PROCESSING_TIMEOUT", "Processing did not complete within the time limit");
                }
                log.warn("Recovered stale job {} (attempts={})", job.getId(), job.getAttempts());
            }
        });
    }

    void run(UUID jobId) {
        ProcessingJobEntity job = tx.execute(s -> repository.findById(jobId).orElse(null));
        if (job == null) return;
        MDC.put("jobId", jobId.toString());
        long start = System.nanoTime();
        try {
            JobHandler handler = handlers.get(job.getType());
            if (handler == null) {
                throw new JobFailedException("NO_HANDLER", "No handler for " + job.getType(), false);
            }
            JsonNode params = mapper.readTree(job.getParams());
            JobOutcome outcome = handler.handle(new JobContext(job.getId(), job.getCustomerId(), job.documentIdList(),
                    params, job.getAttempts()));
            String resultJson = mapper.writeValueAsString(outcome.result());
            int units = Math.max(0, outcome.billableUnits());
            // Listeners (usage metering) run in their own transactions and commit before the job is marked
            // COMPLETED, so a client that sees COMPLETED also sees the usage. Metering is idempotent per job,
            // so a rare rollback followed by a retry is still billed once.
            tx.executeWithoutResult(s -> repository.findById(jobId).ifPresent(j -> {
                events.publishEvent(new JobCompletedEvent(jobId, job.getCustomerId(), job.getType(), units, Instant.now()));
                j.complete(resultJson, units);
            }));
            log.info("Job {} {} completed in {} ms", jobId, job.getType(), Duration.ofNanos(System.nanoTime() - start).toMillis());
        } catch (JobFailedException e) {
            handleFailure(jobId, e.code(), e.getMessage(), e.retryable(), e);
        } catch (ApiException e) {
            handleFailure(jobId, e.code(), e.getMessage(), false, e);
        } catch (Exception e) {
            handleFailure(jobId, "PROCESSING_ERROR", "Unexpected processing error", true, e);
        } finally {
            MDC.remove("jobId");
        }
    }

    private void handleFailure(UUID jobId, String code, String message, boolean retryable, Exception cause) {
        tx.executeWithoutResult(s -> repository.findById(jobId).ifPresent(j -> {
            if (retryable && j.hasAttemptsLeft()) {
                Instant next = Instant.now().plusSeconds(5L * (1L << Math.min(j.getAttempts(), 6))); // exponential backoff
                j.retryLater(code, message, next);
                log.warn("Job {} failed (attempt {}), retrying at {}: {}", jobId, j.getAttempts(), next, cause.toString());
            } else {
                j.fail(code, message);
                log.warn("Job {} failed permanently: {}", jobId, cause.toString(), retryable ? cause : null);
            }
        }));
    }
}
