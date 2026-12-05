package com.docuflow.storage.internal;

import com.docuflow.shared.ApiException;
import com.docuflow.storage.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
class DocumentService implements DocumentStore {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final DateTimeFormatter KEY_DATE = DateTimeFormatter.ofPattern("yyyy/MM").withZone(ZoneOffset.UTC);

    private final DocumentRepository repository;
    private final BlobStore blobs;
    private final AesGcmCipher cipher;
    private final FileTypeDetector detector;
    private final MalwareScanner scanner;
    private final UrlSigner signer;
    private final StorageProperties props;
    private final String publicBaseUrl;

    DocumentService(DocumentRepository repository, BlobStore blobs, AesGcmCipher cipher, FileTypeDetector detector,
                    MalwareScanner scanner, UrlSigner signer, StorageProperties props,
                    @Value("${docuflow.public-base-url}") String publicBaseUrl) {
        this.repository = repository;
        this.blobs = blobs;
        this.cipher = cipher;
        this.detector = detector;
        this.scanner = scanner;
        this.signer = signer;
        this.props = props;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Override
    @Transactional
    public StoredDocument storeUpload(UUID customerId, String filename, byte[] content) {
        if (content == null || content.length == 0) {
            throw ApiException.badRequest("EMPTY_FILE", "The uploaded file is empty");
        }
        FileType detected = detector.detect(content).orElseThrow(() -> new ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_FILE_TYPE",
                "Unsupported file type. Accepted: PDF, PNG, JPEG, TIFF, DOCX, XLSX, PPTX, HTML"));
        Optional<FileType> declared = FileType.fromExtension(filename);
        if (declared.isPresent() && declared.get() != detected) {
            throw ApiException.badRequest("FILE_TYPE_MISMATCH",
                    "File extension does not match its content (content is " + detected + ")");
        }
        String threat = scanner.scan(content);
        if (threat != null) {
            log.warn("Rejected upload for customer {}: {}", customerId, threat);
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MALWARE_DETECTED", "The file failed the malware scan");
        }
        return store(customerId, sanitiseFilename(filename, detected), detected, content, DocumentOrigin.UPLOAD, null);
    }

    @Override
    @Transactional
    public StoredDocument storeGenerated(UUID customerId, String filename, FileType fileType, byte[] content, UUID sourceJobId) {
        return store(customerId, sanitiseFilename(filename, fileType), fileType, content, DocumentOrigin.GENERATED, sourceJobId);
    }

    @Override
    @Transactional(readOnly = true)
    public StoredDocument get(UUID customerId, UUID documentId) {
        return find(customerId, documentId).toView();
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] content(UUID customerId, UUID documentId) {
        DocumentEntity e = find(customerId, documentId);
        return cipher.decrypt(blobs.get(e.getStorageKey()), e.getStorageKey());
    }

    @Override
    public DownloadLink downloadLink(StoredDocument document) {
        Instant expires = Instant.now().plus(props.downloadLinkTtl());
        if (expires.isAfter(document.expiresAt())) {
            expires = document.expiresAt();
        }
        long exp = expires.getEpochSecond();
        String sig = signer.sign(document.id().toString(), exp);
        return new DownloadLink(publicBaseUrl + "/api/v1/files/" + document.id() + "?expires=" + exp + "&signature=" + sig,
                Instant.ofEpochSecond(exp));
    }

    @Transactional(readOnly = true)
    Page<StoredDocument> list(UUID customerId, Pageable pageable) {
        return repository.findByCustomerIdAndExpiresAtAfter(customerId, Instant.now(), pageable).map(DocumentEntity::toView);
    }

    @Transactional
    void delete(UUID customerId, UUID documentId) {
        DocumentEntity e = find(customerId, documentId);
        repository.delete(e);
        blobs.delete(e.getStorageKey());
    }

    /** Used by the public signed-link endpoint: the signature, not an API key, authorises the read. */
    @Transactional(readOnly = true)
    Optional<SignedContent> contentBySignature(UUID documentId, long expires, String signature) {
        if (!signer.verify(documentId.toString(), expires, signature, Instant.now().getEpochSecond())) {
            return Optional.empty();
        }
        return repository.findById(documentId)
                .filter(e -> e.getExpiresAt().isAfter(Instant.now()))
                .map(e -> new SignedContent(e.toView(), cipher.decrypt(blobs.get(e.getStorageKey()), e.getStorageKey())));
    }

    record SignedContent(StoredDocument document, byte[] content) {}

    /** Retention: deletes expired documents (metadata and encrypted blob). */
    @Scheduled(fixedDelayString = "${docuflow.storage.purge-interval-ms:300000}", initialDelay = 60_000)
    @Transactional
    public void purgeExpired() {
        List<DocumentEntity> expired = repository.findTop500ByExpiresAtBefore(Instant.now());
        for (DocumentEntity e : expired) {
            try {
                blobs.delete(e.getStorageKey());
                repository.delete(e);
            } catch (RuntimeException ex) {
                log.warn("Could not purge document {}: {}", e.getId(), ex.getMessage());
            }
        }
        if (!expired.isEmpty()) {
            log.info("Purged {} expired documents", expired.size());
        }
    }

    private StoredDocument store(UUID customerId, String filename, FileType type, byte[] content,
                                 DocumentOrigin origin, UUID sourceJobId) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        String key = customerId + "/" + KEY_DATE.format(now) + "/" + id;
        blobs.put(key, cipher.encrypt(content, key));
        DocumentEntity entity = new DocumentEntity(id, customerId, filename, type, content.length, sha256(content),
                key, origin, sourceJobId, now, now.plus(props.defaultRetention()));
        return repository.save(entity).toView();
    }

    private DocumentEntity find(UUID customerId, UUID documentId) {
        return repository.findByIdAndCustomerId(documentId, customerId)
                .filter(e -> e.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.notFound("Document"));
    }

    static String sanitiseFilename(String original, FileType type) {
        String name = original == null ? "" : original;
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "document." + type.defaultExtension();
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
