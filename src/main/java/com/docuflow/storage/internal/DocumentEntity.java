package com.docuflow.storage.internal;

import com.docuflow.storage.DocumentOrigin;
import com.docuflow.storage.FileType;
import com.docuflow.storage.StoredDocument;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
class DocumentEntity {

    @Id
    private UUID id;
    @Column(name = "customer_id")
    private UUID customerId;
    private String filename;
    @Column(name = "content_type")
    private String contentType;
    @Enumerated(EnumType.STRING)
    @Column(name = "file_type")
    private FileType fileType;
    @Column(name = "size_bytes")
    private long sizeBytes;
    private String sha256;
    @Column(name = "storage_key")
    private String storageKey;
    @Enumerated(EnumType.STRING)
    private DocumentOrigin origin;
    @Column(name = "source_job_id")
    private UUID sourceJobId;
    @Column(name = "created_at")
    private Instant createdAt;
    @Column(name = "expires_at")
    private Instant expiresAt;

    protected DocumentEntity() {}

    DocumentEntity(UUID id, UUID customerId, String filename, FileType fileType, long sizeBytes, String sha256,
                   String storageKey, DocumentOrigin origin, UUID sourceJobId, Instant createdAt, Instant expiresAt) {
        this.id = id;
        this.customerId = customerId;
        this.filename = filename;
        this.contentType = fileType.mediaType();
        this.fileType = fileType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.storageKey = storageKey;
        this.origin = origin;
        this.sourceJobId = sourceJobId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    StoredDocument toView() {
        return new StoredDocument(id, customerId, filename, fileType, sizeBytes, sha256, origin, sourceJobId,
                createdAt, expiresAt);
    }

    UUID getId() { return id; }
    UUID getCustomerId() { return customerId; }
    String getStorageKey() { return storageKey; }
    Instant getExpiresAt() { return expiresAt; }
}
