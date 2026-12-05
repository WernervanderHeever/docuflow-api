package com.docuflow.tenant;

import java.util.UUID;

/** The authenticated caller: which customer (tenant) and which API key. */
public record TenantPrincipal(UUID customerId, UUID apiKeyId, Plan plan, KeyEnvironment environment) {}
