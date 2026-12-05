package com.docuflow.conversion.internal;

import com.docuflow.conversion.PdfOperation;
import com.docuflow.jobs.JobService;
import com.docuflow.jobs.JobType;
import com.docuflow.jobs.JobView;
import com.docuflow.shared.ApiException;
import com.docuflow.storage.DocumentStore;
import com.docuflow.storage.FileType;
import com.docuflow.tenant.CurrentTenant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pdf")
@Tag(name = "PDF conversion", description = "Convert, merge, split, rotate, compress, watermark and protect PDFs")
class PdfController {

    private final JobService jobs;
    private final DocumentStore store;
    private final SecretParams secrets;
    private final ObjectMapper mapper;

    PdfController(JobService jobs, DocumentStore store, SecretParams secrets, ObjectMapper mapper) {
        this.jobs = jobs;
        this.store = store;
        this.secrets = secrets;
        this.mapper = mapper;
    }

    record PdfOperationRequest(@NotEmpty @Size(max = 100) List<UUID> documentIds, JsonNode options) {}

    @PostMapping("/{operation}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Run a PDF operation as an asynchronous job",
            description = """
                    Operations and their `options`:
                    - `convert`: DOCX/XLSX/PPTX/HTML/image → PDF. No options.
                    - `merge`: 2-50 PDFs, merged in the order given.
                    - `split`: `pages` ("1-2,3-") for explicit parts, or `every` (default 1).
                    - `extract-pages`: `pages` (required), e.g. "1-3,5".
                    - `rotate`: `degrees` (multiple of 90, default 90), optional `pages`.
                    - `compress`: lossless structural compression.
                    - `images`: `format` (png|jpeg), `dpi` (36-300, default 150), optional `pages`.
                    - `from-images`: PNG/JPEG/TIFF documents → one PDF, one page per image.
                    - `watermark`: `text` (required), `opacity` (default 0.15), `font_size` (60), `angle` (45).
                    - `metadata`: returns document properties; no output file.
                    - `remove-metadata`: strips document info and XMP metadata.
                    - `protect`: `user_password` (required), `owner_password`, `allow_printing`, `allow_copying`. AES-256.
                    Upload inputs first with `POST /api/v1/documents`.""")
    JobView submit(@Parameter(description = "Operation name") @PathVariable String operation,
                   @Valid @RequestBody PdfOperationRequest request) {
        PdfOperation op = PdfOperation.fromPath(operation)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "UNKNOWN_OPERATION", "Unknown PDF operation: " + operation));
        UUID customerId = CurrentTenant.customerId();
        List<FileType> types = request.documentIds().stream().map(id -> store.get(customerId, id).fileType()).toList();
        PdfInputs.check(op, types);
        JsonNode options = request.options() == null ? mapper.createObjectNode() : request.options();
        try {
            PdfOptions.parse(op, options);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_OPTIONS", e.getMessage());
        }
        ObjectNode params = mapper.createObjectNode();
        params.put("operation", op.name());
        params.set("options", secrets.seal(options));
        return jobs.submit(customerId, JobType.PDF_OPERATION, request.documentIds(), params);
    }
}
