package com.docuflow.validation.internal;

import com.docuflow.validation.ValidationEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ValidationConfiguration {

    @Bean
    ValidationEngine validationEngine() {
        return new ValidationEngine();
    }
}
