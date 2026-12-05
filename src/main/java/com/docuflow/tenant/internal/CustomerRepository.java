package com.docuflow.tenant.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface CustomerRepository extends JpaRepository<CustomerEntity, UUID> {

    boolean existsByEmailIgnoreCase(String email);
}
