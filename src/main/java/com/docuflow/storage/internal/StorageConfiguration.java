package com.docuflow.storage.internal;

import com.docuflow.storage.AesGcmCipher;
import com.docuflow.storage.FileTypeDetector;
import com.docuflow.storage.UrlSigner;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

@Configuration
class StorageConfiguration {

    @Bean
    BlobStore blobStore(StorageProperties props) {
        return new LocalFilesystemBlobStore(Path.of(props.root()));
    }

    @Bean
    AesGcmCipher storageCipher(StorageProperties props) {
        return new AesGcmCipher(props.encryptionKey());
    }

    @Bean
    UrlSigner urlSigner(@Value("${docuflow.security.url-signing-secret}") String secret) {
        return new UrlSigner(secret);
    }

    @Bean
    FileTypeDetector fileTypeDetector() {
        return new FileTypeDetector();
    }

    @Bean
    @ConditionalOnMissingBean
    MalwareScanner malwareScanner() {
        LoggerFactory.getLogger(StorageConfiguration.class)
                .warn("No malware scanner configured; uploads are NOT scanned. Configure one before production use.");
        return content -> null;
    }
}
