package com.docuflow.metering.internal;

import com.docuflow.jobs.JobCompletedEvent;
import com.docuflow.jobs.JobType;
import com.docuflow.jobs.SubmissionGuard;
import com.docuflow.shared.ApiException;
import com.docuflow.tenant.CustomerDirectory;
import com.docuflow.tenant.Plan;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.UUID;

@Service
class MeteringService implements SubmissionGuard {

    private final UsageRecordRepository usage;
    private final CustomerDirectory customers;
    private final MeteringProperties props;

    MeteringService(UsageRecordRepository usage, CustomerDirectory customers, MeteringProperties props) {
        this.usage = usage;
        this.customers = customers;
        this.props = props;
    }

    /** Idempotent: a job that is processed twice (after a crash) is billed once. */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onJobCompleted(JobCompletedEvent event) {
        if (usage.existsByJobId(event.jobId())) return;
        try {
            usage.saveAndFlush(new UsageRecordEntity(event.customerId(), event.jobId(), event.type(),
                    event.billableUnits(), event.completedAt()));
        } catch (DataIntegrityViolationException duplicate) {
            // another node recorded it first
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void check(UUID customerId, JobType type) {
        Plan plan = customers.planOf(customerId);
        long quota = quota(plan);
        if (quota < 0) return;
        long used = usage.unitsSince(customerId, periodStart());
        if (used >= quota) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "QUOTA_EXCEEDED",
                    "Monthly quota of " + quota + " units for the " + plan + " plan is used up. It resets on "
                            + periodEnd().atZone(ZoneOffset.UTC).toLocalDate() + " (UTC); upgrade for more.");
        }
    }

    long quota(Plan plan) {
        Long q = props.monthlyQuota() == null ? null : props.monthlyQuota().get(plan);
        return q == null ? 0 : q;
    }

    static Instant periodStart() {
        return YearMonth.now(ZoneOffset.UTC).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    static Instant periodEnd() {
        return YearMonth.now(ZoneOffset.UTC).plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }
}
