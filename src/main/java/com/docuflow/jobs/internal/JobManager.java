package com.docuflow.jobs.internal;

import com.docuflow.shared.ApiException;
import com.docuflow.jobs.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
class JobManager implements JobService {

    private final ProcessingJobRepository repository;
    private final List<SubmissionGuard> guards;
    private final ObjectMapper mapper;
    private final JobProperties props;
    private final Set<JobType> handledTypes;

    JobManager(ProcessingJobRepository repository, List<SubmissionGuard> guards, ObjectMapper mapper,
               JobProperties props, List<JobHandler> handlers) {
        this.repository = repository;
        this.guards = guards;
        this.mapper = mapper;
        this.props = props;
        this.handledTypes = EnumSet.noneOf(JobType.class);
        handlers.forEach(h -> this.handledTypes.add(h.type()));
    }

    @Override
    @Transactional
    public JobView submit(UUID customerId, JobType type, List<UUID> documentIds, JsonNode params) {
        if (!handledTypes.contains(type)) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", type + " processing is not available");
        }
        guards.forEach(g -> g.check(customerId, type));
        String json;
        try {
            json = mapper.writeValueAsString(params == null ? mapper.createObjectNode() : params);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unserialisable job params", e);
        }
        return repository.save(new ProcessingJobEntity(customerId, type, documentIds, json, props.maxAttempts())).toView();
    }

    @Override
    @Transactional(readOnly = true)
    public JobView get(UUID customerId, UUID jobId) {
        return find(customerId, jobId).toView();
    }

    @Transactional(readOnly = true)
    Page<JobView> list(UUID customerId, Pageable pageable) {
        return repository.findByCustomerId(customerId, pageable).map(ProcessingJobEntity::toView);
    }

    @Transactional(readOnly = true)
    JsonNode result(UUID customerId, UUID jobId) {
        ProcessingJobEntity job = find(customerId, jobId);
        if (job.getStatus() == JobStatus.FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "JOB_FAILED", "The job failed; see the job's error for details");
        }
        if (job.getStatus() != JobStatus.COMPLETED) {
            throw new ApiException(HttpStatus.CONFLICT, "JOB_NOT_COMPLETE",
                    "The job is " + job.getStatus().name().toLowerCase() + "; poll /api/v1/jobs/" + jobId + " until it completes");
        }
        try {
            return mapper.readTree(job.getResult());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored job result is not valid JSON", e);
        }
    }

    private ProcessingJobEntity find(UUID customerId, UUID jobId) {
        return repository.findByIdAndCustomerId(jobId, customerId).orElseThrow(() -> ApiException.notFound("Job"));
    }
}
