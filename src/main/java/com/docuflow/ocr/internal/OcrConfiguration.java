package com.docuflow.ocr.internal;

import com.docuflow.ocr.OcrEngine;
import com.docuflow.ocr.TesseractCliOcrEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OcrConfiguration {

    /** Replace by declaring another {@link OcrEngine} bean (e.g. a cloud OCR provider). */
    @Bean
    @ConditionalOnMissingBean(OcrEngine.class)
    OcrEngine tesseractOcrEngine(OcrProperties props) {
        return new TesseractCliOcrEngine(props.tesseractPath(), props.timeout());
    }
}
