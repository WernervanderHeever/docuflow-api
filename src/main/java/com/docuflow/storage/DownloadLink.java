package com.docuflow.storage;

import java.time.Instant;

/** A signed, expiring URL for downloading a document without an API key. */
public record DownloadLink(String url, Instant expiresAt) {}
