package com.docuflow.jobs;

import com.fasterxml.jackson.databind.JsonNode;

/** Result of a successful job. {@code billableUnits} feeds usage metering (typically pages). */
public record JobOutcome(JsonNode result, int billableUnits) {}
