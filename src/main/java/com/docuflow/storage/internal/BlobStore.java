package com.docuflow.storage.internal;

/**
 * Raw object storage. The local filesystem implementation suits development and
 * single-node deployments; an S3-compatible implementation slots in behind the
 * same interface.
 */
interface BlobStore {

    void put(String key, byte[] bytes);

    byte[] get(String key);

    void delete(String key);
}
