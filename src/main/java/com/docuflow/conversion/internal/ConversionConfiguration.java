package com.docuflow.conversion.internal;

import com.docuflow.conversion.LibreOfficeConverter;
import com.docuflow.conversion.OfficeConversion;
import com.docuflow.jobs.JobFailedException;
import com.docuflow.storage.FileType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.time.Duration;

@Configuration
class ConversionConfiguration {

    @Bean
    LibreOfficeConverter libreOfficeConverter(@Value("${docuflow.conversion.libreoffice-path}") String path,
                                              @Value("${docuflow.conversion.timeout}") Duration timeout) {
        return new LibreOfficeConverter(path, timeout);
    }

    @Bean
    PdfToolkit pdfToolkit() {
        return new PdfToolkit();
    }

    @Bean
    OfficeConversion officeConversion(LibreOfficeConverter converter) {
        return (content, type) -> {
            if (!type.isOfficeOrHtml()) {
                throw new JobFailedException("UNSUPPORTED_CONVERSION", type + " cannot be converted with LibreOffice", false);
            }
            try {
                return converter.toPdf(content, type == FileType.HTML ? "html" : type.defaultExtension());
            } catch (IOException e) {
                // Corrupt input fails deterministically; a timeout or crash may succeed on retry.
                throw new JobFailedException("CONVERSION_FAILED", "Document conversion failed", true, e);
            }
        };
    }
}
