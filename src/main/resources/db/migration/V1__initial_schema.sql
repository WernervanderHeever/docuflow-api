-- DocuFlow API: initial schema.
-- Every customer-owned table carries customer_id, and every query in the
-- application filters on it (tenant isolation).

CREATE TABLE customers (
    id            UUID PRIMARY KEY,
    name          VARCHAR(200) NOT NULL,
    email         VARCHAR(320) NOT NULL,
    plan          VARCHAR(32)  NOT NULL,
    status        VARCHAR(32)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_customers_email UNIQUE (email)
);

CREATE TABLE api_keys (
    id            UUID PRIMARY KEY,
    customer_id   UUID         NOT NULL REFERENCES customers (id),
    name          VARCHAR(100) NOT NULL,
    environment   VARCHAR(16)  NOT NULL,
    key_prefix    VARCHAR(32)  NOT NULL,
    secret_hash   VARCHAR(128) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    last_used_at  TIMESTAMPTZ,
    revoked_at    TIMESTAMPTZ,
    CONSTRAINT uq_api_keys_prefix UNIQUE (key_prefix)
);
CREATE INDEX ix_api_keys_customer ON api_keys (customer_id);

CREATE TABLE documents (
    id             UUID PRIMARY KEY,
    customer_id    UUID         NOT NULL REFERENCES customers (id),
    filename       VARCHAR(255) NOT NULL,
    content_type   VARCHAR(128) NOT NULL,
    file_type      VARCHAR(16)  NOT NULL,
    size_bytes     BIGINT       NOT NULL,
    sha256         VARCHAR(64)  NOT NULL,
    storage_key    VARCHAR(512) NOT NULL,
    origin         VARCHAR(16)  NOT NULL,
    source_job_id  UUID,
    created_at     TIMESTAMPTZ  NOT NULL,
    expires_at     TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_documents_customer_created ON documents (customer_id, created_at DESC);
CREATE INDEX ix_documents_expires ON documents (expires_at);

CREATE TABLE extraction_schemas (
    id            UUID PRIMARY KEY,
    customer_id   UUID         NOT NULL REFERENCES customers (id),
    name          VARCHAR(100) NOT NULL,
    description   VARCHAR(500),
    version       INTEGER      NOT NULL,
    definition    JSONB        NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_schema_name_version UNIQUE (customer_id, name, version)
);

CREATE TABLE processing_jobs (
    id              UUID PRIMARY KEY,
    customer_id     UUID         NOT NULL REFERENCES customers (id),
    job_type        VARCHAR(32)  NOT NULL,
    status          VARCHAR(16)  NOT NULL,
    document_ids    VARCHAR(4000) NOT NULL,
    params          JSONB        NOT NULL,
    result          JSONB,
    error_code      VARCHAR(64),
    error_message   VARCHAR(1000),
    attempts        INTEGER      NOT NULL DEFAULT 0,
    max_attempts    INTEGER      NOT NULL,
    billable_units  INTEGER,
    created_at      TIMESTAMPTZ  NOT NULL,
    next_attempt_at TIMESTAMPTZ  NOT NULL,
    started_at      TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ,
    locked_until    TIMESTAMPTZ
);
CREATE INDEX ix_jobs_customer_created ON processing_jobs (customer_id, created_at DESC);
-- Partial index keeps the worker's "what can I pick up?" query cheap.
CREATE INDEX ix_jobs_claimable ON processing_jobs (next_attempt_at) WHERE status = 'QUEUED';
CREATE INDEX ix_jobs_stale ON processing_jobs (locked_until) WHERE status = 'PROCESSING';

CREATE TABLE usage_records (
    id            UUID PRIMARY KEY,
    customer_id   UUID         NOT NULL REFERENCES customers (id),
    job_id        UUID         NOT NULL,
    job_type      VARCHAR(32)  NOT NULL,
    units         INTEGER      NOT NULL,
    recorded_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_usage_job UNIQUE (job_id)
);
CREATE INDEX ix_usage_customer_time ON usage_records (customer_id, recorded_at);
