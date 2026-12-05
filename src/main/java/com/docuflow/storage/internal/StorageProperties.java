package com.docuflow.storage.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("docuflow.storage")
record StorageProperties(String root, String encryptionKey, Duration defaultRetention, Duration downloadLinkTtl) {}
