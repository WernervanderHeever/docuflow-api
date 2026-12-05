package com.docuflow.metering.internal;

import com.docuflow.jobs.JobType;
import com.docuflow.tenant.CurrentTenant;
import com.docuflow.tenant.Plan;
import com.docuflow.tenant.TenantPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@Tag(name = "Usage", description = "Usage for the current billing period")
class UsageController {

    private final UsageRecordRepository usage;
    private final MeteringService metering;

    UsageController(UsageRecordRepository usage, MeteringService metering) {
        this.usage = usage;
        this.metering = metering;
    }

    record ServiceUsage(JobType service, long units, long jobs) {}

    record UsageView(Plan plan, Instant periodStart, Instant periodEnd, long unitsUsed, Long unitsIncluded,
                     Long unitsRemaining, List<ServiceUsage> byService) {}

    @GetMapping("/api/v1/usage")
    @Operation(summary = "Units used this month and remaining quota", description = "A unit is one processed page (or one file for non-paged inputs).")
    UsageView current() {
        TenantPrincipal p = CurrentTenant.principal();
        Instant from = MeteringService.periodStart();
        long used = usage.unitsSince(p.customerId(), from);
        long quota = metering.quota(p.plan());
        List<ServiceUsage> byService = usage.totalsByType(p.customerId(), from).stream()
                .map(t -> new ServiceUsage(t.getJobType(), t.getUnits(), t.getJobs())).toList();
        return new UsageView(p.plan(), from, MeteringService.periodEnd(), used,
                quota < 0 ? null : quota, quota < 0 ? null : Math.max(0, quota - used), byService);
    }
}
