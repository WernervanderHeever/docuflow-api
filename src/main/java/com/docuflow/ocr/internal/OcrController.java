package com.docuflow.ocr.internal;

import com.docuflow.jobs.JobService;
import com.docuflow.jobs.JobType;
import com.docuflow.jobs.JobView;
import com.docuflow.ocr.TesseractCliOcrEngine;
import com.docuflow.shared.ApiException;
import com.docuflow.storage.DocumentStore;
import com.docuflow.tenant.CurrentTenant;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ocr")
@Tag(name = "OCR", description = "Extract machine-readable text from scans, images and PDFs")
class OcrController {

    private final JobService jobs;
    private final DocumentStore store;
    private final ObjectMapper mapper;

    OcrController(JobService jobs, DocumentStore store, ObjectMapper mapper) {
        this.jobs = jobs;
        this.store = store;
        this.mapper = mapper;
    }

    record OcrRequest(@NotNull UUID documentId, String language, Boolean includeLines) {}

    @PostMapping("/extract")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Extract text (asynchronous job)",
            description = "Returns page text, line-level confidence and bounding boxes. Digital PDF pages are read from "
                    + "their text layer; scanned pages and images are OCR'd. `language` is a Tesseract code such as "
                    + "`eng`, `afr` or `eng+fra` (default `eng`).")
    JobView extract(@Valid @RequestBody OcrRequest request) {
        if (request.language() != null && !TesseractCliOcrEngine.isValidLanguage(request.language())) {
            throw ApiException.badRequest("INVALID_LANGUAGE", "Invalid language code");
        }
        UUID customerId = CurrentTenant.customerId();
        store.get(customerId, request.documentId()); // 404 early if missing or not owned
        ObjectNode params = mapper.createObjectNode();
        if (request.language() != null) params.put("language", request.language());
        params.put("include_lines", request.includeLines() == null || request.includeLines());
        return jobs.submit(customerId, JobType.OCR, List.of(request.documentId()), params);
    }
}
