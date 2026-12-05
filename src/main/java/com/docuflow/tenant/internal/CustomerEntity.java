package com.docuflow.tenant.internal;

import com.docuflow.tenant.Plan;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers")
class CustomerEntity {

    enum Status { ACTIVE, SUSPENDED }

    @Id
    private UUID id;
    private String name;
    private String email;
    @Enumerated(EnumType.STRING)
    private Plan plan;
    @Enumerated(EnumType.STRING)
    private Status status;
    @Column(name = "created_at")
    private Instant createdAt;

    protected CustomerEntity() {}

    CustomerEntity(String name, String email, Plan plan) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.email = email;
        this.plan = plan;
        this.status = Status.ACTIVE;
        this.createdAt = Instant.now();
    }

    UUID getId() { return id; }
    String getName() { return name; }
    String getEmail() { return email; }
    Plan getPlan() { return plan; }
    Status getStatus() { return status; }
    Instant getCreatedAt() { return createdAt; }
    boolean isActive() { return status == Status.ACTIVE; }
}
