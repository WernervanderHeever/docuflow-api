package com.docuflow.schema.internal;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "extraction_schemas")
class SchemaEntity {

    @Id
    private UUID id;
    @Column(name = "customer_id")
    private UUID customerId;
    private String name;
    private String description;
    private int version;
    @JdbcTypeCode(SqlTypes.JSON)
    private String definition;
    @Column(name = "created_at")
    private Instant createdAt;

    protected SchemaEntity() {}

    SchemaEntity(UUID customerId, String name, String description, int version, String definition) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.name = name;
        this.description = description;
        this.version = version;
        this.definition = definition;
        this.createdAt = Instant.now();
    }

    UUID getId() { return id; }
    String getName() { return name; }
    String getDescription() { return description; }
    int getVersion() { return version; }
    String getDefinition() { return definition; }
    Instant getCreatedAt() { return createdAt; }
}
