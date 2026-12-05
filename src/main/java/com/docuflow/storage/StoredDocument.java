package com.docuflow.storage;

import java.time.Instant;
import java.util.UUID;

/** Metadata for a stored document. Content is fetched separately via {@link DocumentStore}. */
public record StoredDocument(UUID id, UUID customerId, String filename, FileType fileType, long sizeBytes,
                             String sha256, DocumentOrigin origin, UUID sourceJobId,
                             Instant createdAt, Instant expiresAt) {

    public String contentType() {
        return fileType.mediaType();
    }
}
