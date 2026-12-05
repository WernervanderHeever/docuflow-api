package com.docuflow.ocr.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("docuflow.ocr")
record OcrProperties(String tesseractPath, String defaultLanguage, int renderDpi, Duration timeout, int maxPages,
                     int textLayerMinChars) {}
