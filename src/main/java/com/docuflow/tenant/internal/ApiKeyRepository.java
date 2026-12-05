package com.docuflow.tenant.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ApiKeyRepository extends JpaRepository<ApiKeyEntity, UUID> {

    Optional<ApiKeyEntity> findByKeyPrefix(String keyPrefix);

    Optional<ApiKeyEntity> findByIdAndCustomerId(UUID id, UUID customerId);

    List<ApiKeyEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    /** Throttled "last used" stamp: at most one write per key per minute. */
    @Modifying
    @Query("update ApiKeyEntity k set k.lastUsedAt = :now where k.id = :id and (k.lastUsedAt is null or k.lastUsedAt < :threshold)")
    int touch(@Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);
}
