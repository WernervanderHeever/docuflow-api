package com.docuflow.jobs;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/** Everything a handler needs. Workers have no request context, so the tenant is explicit here. */
public record JobContext(UUID jobId, UUID customerId, List<UUID> documentIds, JsonNode params, int attempt) {}
