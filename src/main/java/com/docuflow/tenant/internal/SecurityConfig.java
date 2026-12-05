package com.docuflow.tenant.internal;

import com.docuflow.shared.GlobalExceptionHandler;
import com.docuflow.tenant.ApiKeyCodec;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

import java.util.List;

@Configuration
class SecurityConfig {

    @Bean
    ApiKeyCodec apiKeyCodec(@Value("${docuflow.security.api-key-pepper}") String pepper) {
        return new ApiKeyCodec(pepper);
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, TenantService tenants, ObjectMapper mapper) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)            // stateless token API, no cookies
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h.contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'")))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/customers/register").permitAll()
                .requestMatchers("/api/v1/files/**").permitAll()         // authorised by HMAC signature instead
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/error").permitAll()
                .anyRequest().hasRole("CUSTOMER"))
            .addFilterBefore(new ApiKeyAuthenticationFilter(tenants), AnonymousAuthenticationFilter.class)
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> {
                    res.setStatus(HttpStatus.UNAUTHORIZED.value());
                    res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    res.setHeader("WWW-Authenticate", "Bearer");
                    mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.toProblem(HttpStatus.UNAUTHORIZED,
                            "UNAUTHENTICATED", "A valid API key is required", List.of()));
                })
                .accessDeniedHandler((req, res, ex) -> {
                    res.setStatus(HttpStatus.FORBIDDEN.value());
                    res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.toProblem(HttpStatus.FORBIDDEN,
                            "FORBIDDEN", "Access denied", List.of()));
                }));
        return http.build();
    }
}
