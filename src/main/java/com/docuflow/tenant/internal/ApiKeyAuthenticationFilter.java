package com.docuflow.tenant.internal;

import com.docuflow.tenant.TenantPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Authenticates {@code Authorization: Bearer <key>} (or {@code X-API-Key: <key>}).
 * Requests without a valid key continue unauthenticated; the security rules then
 * reject them on protected routes with a 401 problem response.
 */
class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private final TenantService tenants;

    ApiKeyAuthenticationFilter(TenantService tenants) {
        this.tenants = tenants;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = extract(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            Optional<TenantPrincipal> principal = tenants.authenticate(token);
            principal.ifPresent(p -> {
                var auth = new UsernamePasswordAuthenticationToken(p, null,
                        List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        chain.doFilter(request, response);
    }

    private static String extract(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        String apiKey = request.getHeader("X-API-Key");
        return apiKey == null ? null : apiKey.trim();
    }
}
