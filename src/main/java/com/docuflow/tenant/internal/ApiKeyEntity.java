package com.docuflow.tenant.internal;

import com.docuflow.tenant.KeyEnvironment;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "api_keys")
class ApiKeyEntity {

    @Id
    private UUID id;
    @Column(name = "customer_id")
    private UUID customerId;
    private String name;
    @Enumerated(EnumType.STRING)
    private KeyEnvironment environment;
    @Column(name = "key_prefix")
    private String keyPrefix;
    @Column(name = "secret_hash")
    private String secretHash;
    @Column(name = "created_at")
    private Instant createdAt;
    @Column(name = "last_used_at")
    private Instant lastUsedAt;
    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected ApiKeyEntity() {}

    ApiKeyEntity(UUID customerId, String name, KeyEnvironment environment, String keyPrefix, String secretHash) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.name = name;
        this.environment = environment;
        this.keyPrefix = keyPrefix;
        this.secretHash = secretHash;
        this.createdAt = Instant.now();
    }

    void revoke() {
        if (revokedAt == null) {
            revokedAt = Instant.now();
        }
    }

    boolean isRevoked() { return revokedAt != null; }

    UUID getId() { return id; }
    UUID getCustomerId() { return customerId; }
    String getName() { return name; }
    KeyEnvironment getEnvironment() { return environment; }
    String getKeyPrefix() { return keyPrefix; }
    String getSecretHash() { return secretHash; }
    Instant getCreatedAt() { return createdAt; }
    Instant getLastUsedAt() { return lastUsedAt; }
    Instant getRevokedAt() { return revokedAt; }
}
