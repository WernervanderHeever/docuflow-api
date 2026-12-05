package com.docuflow.jobs.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("docuflow.jobs")
record JobProperties(int workerThreads, long pollIntervalMs, Duration lockTimeout, int maxAttempts) {}
