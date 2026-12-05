package com.docuflow.tenant.internal;

import com.docuflow.tenant.CurrentTenant;
import com.docuflow.tenant.KeyEnvironment;
import com.docuflow.tenant.Plan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Account & API keys", description = "Customer registration and API key management")
class CustomerController {

    private final TenantService tenants;

    CustomerController(TenantService tenants) {
        this.tenants = tenants;
    }

    record RegisterRequest(@NotBlank @Size(max = 200) String name,
                           @NotBlank @Email @Size(max = 320) String email) {}

    record CustomerView(UUID id, String name, String email, Plan plan, Instant createdAt) {}

    record ApiKeyView(UUID id, String name, KeyEnvironment environment, String prefix,
                      Instant createdAt, Instant lastUsedAt, Instant revokedAt) {
        static ApiKeyView of(ApiKeyEntity k) {
            return new ApiKeyView(k.getId(), k.getName(), k.getEnvironment(), k.getKeyPrefix(),
                    k.getCreatedAt(), k.getLastUsedAt(), k.getRevokedAt());
        }
    }

    /** The plaintext key is returned exactly once, at creation. */
    record IssuedKeyView(ApiKeyView key, String apiKey, String notice) {
        static IssuedKeyView of(TenantService.IssuedKey issued) {
            return new IssuedKeyView(ApiKeyView.of(issued.key()), issued.plaintextKey(),
                    "Store this key securely. It will not be shown again.");
        }
    }

    record RegistrationView(CustomerView customer, IssuedKeyView credentials) {}

    record CreateKeyRequest(@NotBlank @Size(max = 100) String name, KeyEnvironment environment) {}

    @PostMapping("/customers/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements // public endpoint
    @Operation(summary = "Register a customer account and receive the first API key")
    RegistrationView register(@Valid @RequestBody RegisterRequest request) {
        TenantService.Registration r = tenants.register(request.name(), request.email());
        var c = r.customer();
        return new RegistrationView(new CustomerView(c.getId(), c.getName(), c.getEmail(), c.getPlan(), c.getCreatedAt()),
                IssuedKeyView.of(new TenantService.IssuedKey(r.key(), r.plaintextKey())));
    }

    @GetMapping("/api-keys")
    @Operation(summary = "List API keys (secrets are never returned)")
    List<ApiKeyView> listKeys() {
        return tenants.listKeys(CurrentTenant.customerId()).stream().map(ApiKeyView::of).toList();
    }

    @PostMapping("/api-keys")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an additional API key")
    IssuedKeyView createKey(@Valid @RequestBody CreateKeyRequest request) {
        KeyEnvironment env = request.environment() == null ? KeyEnvironment.LIVE : request.environment();
        return IssuedKeyView.of(tenants.createKey(CurrentTenant.customerId(), request.name(), env));
    }

    @PostMapping("/api-keys/{id}/rotate")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Rotate a key: issue a replacement and revoke the original")
    IssuedKeyView rotate(@PathVariable UUID id) {
        return IssuedKeyView.of(tenants.rotate(CurrentTenant.customerId(), id));
    }

    @DeleteMapping("/api-keys/{id}")
    @Operation(summary = "Revoke an API key")
    ApiKeyView revoke(@PathVariable UUID id) {
        return ApiKeyView.of(tenants.revoke(CurrentTenant.customerId(), id));
    }
}
