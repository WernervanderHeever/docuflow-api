package com.docuflow.schema.internal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface SchemaRepository extends JpaRepository<SchemaEntity, UUID> {

    Optional<SchemaEntity> findByIdAndCustomerId(UUID id, UUID customerId);

    Page<SchemaEntity> findByCustomerId(UUID customerId, Pageable pageable);

    @Query("select coalesce(max(s.version), 0) from SchemaEntity s where s.customerId = :customerId and s.name = :name")
    int maxVersion(@Param("customerId") UUID customerId, @Param("name") String name);
}
