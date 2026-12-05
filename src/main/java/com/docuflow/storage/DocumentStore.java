package com.docuflow.storage;

import java.util.UUID;

/**
 * Public API of the storage module. All lookups take the owning customer's ID,
 * so one tenant can never read another tenant's documents.
 */
public interface DocumentStore {

    /** Validates (type, size, malware scan), encrypts and stores an uploaded file. */
    StoredDocument storeUpload(UUID customerId, String filename, byte[] content);

    /** Stores an output produced by a processing job. */
    StoredDocument storeGenerated(UUID customerId, String filename, FileType fileType, byte[] content, UUID sourceJobId);

    /** Returns metadata, or throws a 404 {@code ApiException} if absent or owned by another tenant. */
    StoredDocument get(UUID customerId, UUID documentId);

    /** Returns decrypted content, with the same ownership rules as {@link #get}. */
    byte[] content(UUID customerId, UUID documentId);

    DownloadLink downloadLink(StoredDocument document);
}
