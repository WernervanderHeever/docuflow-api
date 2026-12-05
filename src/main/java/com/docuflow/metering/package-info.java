/**
 * Usage metering and plan quotas. Records billable units for every completed
 * job and blocks new submissions once a plan's monthly allowance is used up.
 * These records are the basis for usage-based billing (e.g. Stripe metered prices).
 */
package com.docuflow.metering;
