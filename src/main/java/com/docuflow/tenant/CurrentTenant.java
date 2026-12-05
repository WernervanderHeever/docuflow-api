package com.docuflow.tenant;

import com.docuflow.shared.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

/**
 * Access to the tenant of the current request. Every customer-owned query in the
 * application is scoped with {@link #customerId()}.
 *
 * <p>Background workers have no request context; they get the customer ID from
 * the job record instead and pass it explicitly.
 */
public final class CurrentTenant {

    private CurrentTenant() {}

    public static TenantPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof TenantPrincipal p) {
            return p;
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "A valid API key is required");
    }

    public static UUID customerId() {
        return principal().customerId();
    }
}
