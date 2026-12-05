package com.docuflow.jobs.internal;

import com.docuflow.shared.PageResponse;
import com.docuflow.jobs.JobView;
import com.docuflow.tenant.CurrentTenant;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Jobs", description = "Status and results of asynchronous processing jobs")
class JobController {

    private final JobManager jobs;

    JobController(JobManager jobs) {
        this.jobs = jobs;
    }

    @GetMapping
    @Operation(summary = "List jobs (newest first)")
    PageResponse<JobView> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<JobView> result = jobs.list(CurrentTenant.customerId(), pageable);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get job status")
    JobView get(@PathVariable UUID id) {
        return jobs.get(CurrentTenant.customerId(), id);
    }

    @GetMapping("/{id}/result")
    @Operation(summary = "Get the result of a completed job", description = "Returns 409 JOB_NOT_COMPLETE while the job is queued or processing.")
    JsonNode result(@PathVariable UUID id) {
        return jobs.result(CurrentTenant.customerId(), id);
    }
}
