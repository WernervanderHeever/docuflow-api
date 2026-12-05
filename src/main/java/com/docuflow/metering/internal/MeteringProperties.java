package com.docuflow.metering.internal;

import com.docuflow.tenant.Plan;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/** Monthly unit quota per plan; -1 means unlimited. */
@ConfigurationProperties("docuflow.metering")
record MeteringProperties(Map<Plan, Long> monthlyQuota) {}
