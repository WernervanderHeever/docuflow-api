package com.docuflow.metering.internal;

import com.docuflow.jobs.JobType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface UsageRecordRepository extends JpaRepository<UsageRecordEntity, UUID> {

    boolean existsByJobId(UUID jobId);

    @Query("select coalesce(sum(u.units), 0) from UsageRecordEntity u where u.customerId = :customerId and u.recordedAt >= :from")
    long unitsSince(@Param("customerId") UUID customerId, @Param("from") Instant from);

    interface TypeTotal {
        JobType getJobType();
        long getUnits();
        long getJobs();
    }

    @Query("""
            select u.jobType as jobType, sum(u.units) as units, count(u) as jobs
              from UsageRecordEntity u
             where u.customerId = :customerId and u.recordedAt >= :from
             group by u.jobType""")
    List<TypeTotal> totalsByType(@Param("customerId") UUID customerId, @Param("from") Instant from);
}
