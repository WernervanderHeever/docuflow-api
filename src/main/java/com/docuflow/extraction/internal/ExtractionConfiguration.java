package com.docuflow.extraction.internal;

import com.docuflow.extraction.DocumentClassifier;
import com.docuflow.extraction.ExtractionEngine;
import com.docuflow.extraction.KeyValueExtractor;
import com.docuflow.extraction.RuleBasedExtractionEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ExtractionConfiguration {

    @Bean
    DocumentClassifier documentClassifier() {
        return new DocumentClassifier();
    }

    @Bean
    @ConditionalOnMissingBean(ExtractionEngine.class)
    ExtractionEngine extractionEngine() {
        return new RuleBasedExtractionEngine();
    }

    @Bean
    KeyValueExtractor keyValueExtractor() {
        return new KeyValueExtractor();
    }
}
