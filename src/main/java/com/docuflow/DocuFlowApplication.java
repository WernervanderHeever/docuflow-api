package com.docuflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * DocuFlow API — a modular monolith.
 *
 * <p>Each direct sub-package of {@code com.docuflow} is an application module
 * (verified by Spring Modulith in {@code ModularityTests}). Modules talk to each
 * other only through the public types in their base package; everything under
 * {@code internal} is private to the module. That keeps each module extractable
 * into its own service later without rewriting callers.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class DocuFlowApplication {

    public static void main(String[] args) {
        SpringApplication.run(DocuFlowApplication.class, args);
    }
}
