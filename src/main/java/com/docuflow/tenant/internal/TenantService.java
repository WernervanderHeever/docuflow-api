package com.docuflow.tenant.internal;

import com.docuflow.shared.ApiException;
import com.docuflow.tenant.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
class TenantService implements CustomerDirectory {

    static final int MAX_ACTIVE_KEYS = 20;

    private final CustomerRepository customers;
    private final ApiKeyRepository keys;
    private final ApiKeyCodec codec;

    TenantService(CustomerRepository customers, ApiKeyRepository keys, ApiKeyCodec codec) {
        this.customers = customers;
        this.keys = keys;
        this.codec = codec;
    }

    record Registration(CustomerEntity customer, ApiKeyEntity key, String plaintextKey) {}

    record IssuedKey(ApiKeyEntity key, String plaintextKey) {}

    @Transactional
    Registration register(String name, String email) {
        String normalisedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (customers.existsByEmailIgnoreCase(normalisedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED",
                    "An account with this email already exists");
        }
        CustomerEntity customer = customers.save(new CustomerEntity(name.trim(), normalisedEmail, Plan.FREE));
        IssuedKey issued = issue(customer.getId(), "Default key", KeyEnvironment.LIVE);
        return new Registration(customer, issued.key(), issued.plaintextKey());
    }

    @Transactional
    IssuedKey createKey(UUID customerId, String name, KeyEnvironment environment) {
        long active = keys.findByCustomerIdOrderByCreatedAtDesc(customerId).stream().filter(k -> !k.isRevoked()).count();
        if (active >= MAX_ACTIVE_KEYS) {
            throw new ApiException(HttpStatus.CONFLICT, "KEY_LIMIT_REACHED",
                    "Revoke an existing key before creating more than " + MAX_ACTIVE_KEYS);
        }
        return issue(customerId, name, environment);
    }

    @Transactional(readOnly = true)
    List<ApiKeyEntity> listKeys(UUID customerId) {
        return keys.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    @Transactional
    ApiKeyEntity revoke(UUID customerId, UUID keyId) {
        ApiKeyEntity key = keys.findByIdAndCustomerId(keyId, customerId)
                .orElseThrow(() -> ApiException.notFound("API key"));
        key.revoke();
        return key;
    }

    /** Rotation = issue a replacement with the same name and environment, then revoke the old key. */
    @Transactional
    IssuedKey rotate(UUID customerId, UUID keyId) {
        ApiKeyEntity old = keys.findByIdAndCustomerId(keyId, customerId)
                .orElseThrow(() -> ApiException.notFound("API key"));
        if (old.isRevoked()) {
            throw new ApiException(HttpStatus.CONFLICT, "KEY_REVOKED", "Cannot rotate a revoked key");
        }
        IssuedKey replacement = issue(customerId, old.getName(), old.getEnvironment());
        old.revoke();
        return replacement;
    }

    /** Resolves a presented bearer token to a principal, or empty if it is not a valid, active key. */
    @Transactional
    Optional<TenantPrincipal> authenticate(String presented) {
        Optional<ApiKeyCodec.ParsedKey> parsed = codec.parse(presented);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        Optional<ApiKeyEntity> found = keys.findByKeyPrefix(parsed.get().prefix());
        if (found.isEmpty() || found.get().isRevoked() || !codec.matches(presented, found.get().getSecretHash())) {
            return Optional.empty();
        }
        ApiKeyEntity key = found.get();
        CustomerEntity customer = customers.findById(key.getCustomerId()).orElse(null);
        if (customer == null || !customer.isActive()) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        keys.touch(key.getId(), now, now.minus(1, ChronoUnit.MINUTES));
        return Optional.of(new TenantPrincipal(customer.getId(), key.getId(), customer.getPlan(), key.getEnvironment()));
    }

    @Override
    @Transactional(readOnly = true)
    public Plan planOf(UUID customerId) {
        return customers.findById(customerId).map(CustomerEntity::getPlan)
                .orElseThrow(() -> ApiException.notFound("Customer"));
    }

    private IssuedKey issue(UUID customerId, String name, KeyEnvironment environment) {
        ApiKeyCodec.GeneratedKey generated = codec.generate(environment);
        ApiKeyEntity entity = keys.save(new ApiKeyEntity(customerId, name, environment,
                generated.prefix(), codec.hash(generated.plaintext())));
        return new IssuedKey(entity, generated.plaintext());
    }
}
