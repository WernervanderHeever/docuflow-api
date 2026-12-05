package com.docuflow.storage.internal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface DocumentRepository extends JpaRepository<DocumentEntity, UUID> {

    Optional<DocumentEntity> findByIdAndCustomerId(UUID id, UUID customerId);

    Page<DocumentEntity> findByCustomerIdAndExpiresAtAfter(UUID customerId, Instant now, Pageable pageable);

    List<DocumentEntity> findTop500ByExpiresAtBefore(Instant now);
}
