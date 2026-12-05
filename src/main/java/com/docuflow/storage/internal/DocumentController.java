package com.docuflow.storage.internal;

import com.docuflow.shared.ApiException;
import com.docuflow.shared.PageResponse;
import com.docuflow.storage.*;
import com.docuflow.tenant.CurrentTenant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@RestController
@Tag(name = "Documents", description = "Secure document upload, retrieval and deletion")
class DocumentController {

    private final DocumentService documents;

    DocumentController(DocumentService documents) {
        this.documents = documents;
    }

    record DocumentView(UUID id, String filename, FileType fileType, String contentType, long sizeBytes, String sha256,
                        DocumentOrigin origin, UUID sourceJobId, Instant createdAt, Instant expiresAt,
                        String downloadUrl, Instant downloadUrlExpiresAt) {
        static DocumentView of(StoredDocument d, DownloadLink link) {
            return new DocumentView(d.id(), d.filename(), d.fileType(), d.contentType(), d.sizeBytes(), d.sha256(),
                    d.origin(), d.sourceJobId(), d.createdAt(), d.expiresAt(), link.url(), link.expiresAt());
        }
    }

    @PostMapping(path = "/api/v1/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a document",
            description = "Accepts PDF, PNG, JPEG, TIFF, DOCX, XLSX, PPTX and HTML. Type is detected from content; "
                    + "documents are encrypted at rest and deleted when their retention period ends.")
    DocumentView upload(@RequestPart("file") MultipartFile file) throws IOException {
        StoredDocument d = documents.storeUpload(CurrentTenant.customerId(), file.getOriginalFilename(), file.getBytes());
        return DocumentView.of(d, documents.downloadLink(d));
    }

    @GetMapping("/api/v1/documents")
    @Operation(summary = "List documents (newest first)")
    PageResponse<DocumentView> list(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(documents.list(CurrentTenant.customerId(), pageable),
                d -> DocumentView.of(d, documents.downloadLink(d)));
    }

    @GetMapping("/api/v1/documents/{id}")
    @Operation(summary = "Get document metadata and a fresh signed download URL")
    DocumentView get(@PathVariable UUID id) {
        StoredDocument d = documents.get(CurrentTenant.customerId(), id);
        return DocumentView.of(d, documents.downloadLink(d));
    }

    @GetMapping("/api/v1/documents/{id}/content")
    @Operation(summary = "Download document content (API key auth)")
    ResponseEntity<byte[]> content(@PathVariable UUID id) {
        UUID customerId = CurrentTenant.customerId();
        StoredDocument d = documents.get(customerId, id);
        return file(d, documents.content(customerId, id));
    }

    @DeleteMapping("/api/v1/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a document immediately")
    void delete(@PathVariable UUID id) {
        documents.delete(CurrentTenant.customerId(), id);
    }

    @GetMapping("/api/v1/files/{id}")
    @SecurityRequirements
    @Operation(summary = "Download via a signed, expiring link", description = "No API key needed; the signature authorises the request.")
    ResponseEntity<byte[]> signedDownload(@PathVariable UUID id,
                                          @Parameter(description = "Expiry (epoch seconds)") @RequestParam long expires,
                                          @RequestParam String signature) {
        DocumentService.SignedContent sc = documents.contentBySignature(id, expires, signature)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "INVALID_OR_EXPIRED_LINK",
                        "This download link is invalid or has expired"));
        return file(sc.document(), sc.content());
    }

    private static ResponseEntity<byte[]> file(StoredDocument d, byte[] bytes) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(bytes);
    }
}
