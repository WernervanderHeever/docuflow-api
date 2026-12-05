package com.docuflow.parsing.internal;

import com.docuflow.jobs.JobService;
import com.docuflow.jobs.JobType;
import com.docuflow.jobs.JobView;
import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.SchemaRegistry;
import com.docuflow.schema.StoredSchema;
import com.docuflow.shared.ApiException;
import com.docuflow.storage.DocumentStore;
import com.docuflow.storage.StoredDocument;
import com.docuflow.tenant.CurrentTenant;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents/parse")
@Tag(name = "Document-to-JSON", description = "Turn a document into structured, validated JSON (flagship)")
class ParseController {

    private final JobService jobs;
    private final DocumentStore store;
    private final SchemaRegistry schemas;
    private final ObjectMapper mapper;
    private final Validator validator;

    ParseController(JobService jobs, DocumentStore store, SchemaRegistry schemas, ObjectMapper mapper, Validator validator) {
        this.jobs = jobs;
        this.store = store;
        this.schemas = schemas;
        this.mapper = mapper;
        this.validator = validator;
    }

    private static final String DESCRIPTION = """
            Runs the full pipeline as an asynchronous job: text extraction (PDF text layer or OCR), document
            classification, schema-driven extraction, and validation. Poll `GET /api/v1/jobs/{id}` and read the
            result from `GET /api/v1/jobs/{id}/result`.

            Schema selection (first match wins): `schema_id` (saved) → `extraction_schema` (inline) →
            built-in schema for `document_type` → built-in schema for the detected type → generic key/value pairs.

            Example `extraction_schema`: `{"invoice_number": "string", "invoice_date": "date", "total_amount": "decimal"}`""";

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Upload and parse a document in one call", description = DESCRIPTION)
    JobView parseUpload(@RequestPart("file") MultipartFile file,
                        @Parameter(description = "JSON options, e.g. {\"document_type\":\"invoice\"}")
                        @RequestPart(value = "options", required = false) String optionsJson) throws IOException {
        ParseOptions options = readOptions(optionsJson);
        if (options.documentId() != null) {
            throw ApiException.badRequest("INVALID_REQUEST", "Send either a file or document_id, not both");
        }
        UUID customerId = CurrentTenant.customerId();
        Plan plan = plan(customerId, options);           // validate everything before storing the upload
        StoredDocument doc = store.storeUpload(customerId, file.getOriginalFilename(), file.getBytes());
        return submit(customerId, doc.id(), options, plan);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Parse a previously uploaded document", description = DESCRIPTION)
    JobView parseExisting(@RequestBody ParseOptions options) {
        check(options);
        if (options.documentId() == null) {
            throw ApiException.badRequest("INVALID_REQUEST", "document_id is required (or upload a file as multipart/form-data)");
        }
        UUID customerId = CurrentTenant.customerId();
        store.get(customerId, options.documentId()); // 404 if missing or another tenant's
        return submit(customerId, options.documentId(), options, plan(customerId, options));
    }

    /** The resolved schema, decided up front so a bad schema is a 400 now, not a failed job later. */
    private record Plan(ObjectNode schema, String schemaSource, UUID schemaId, Integer schemaVersion) {}

    private Plan plan(UUID customerId, ParseOptions o) {
        if (o.schemaId() != null && o.extractionSchema() != null) {
            throw ApiException.badRequest("INVALID_REQUEST", "Provide schema_id or extraction_schema, not both");
        }
        if (o.schemaId() != null) {
            StoredSchema s = schemas.get(customerId, o.schemaId());
            return new Plan(mapper.valueToTree(schemas.canonical(s.schema())), "saved", s.id(), s.version());
        }
        if (o.extractionSchema() != null) {
            ExtractionSchema s = schemas.parseInline(mapper.convertValue(o.extractionSchema(), Object.class));
            return new Plan(mapper.valueToTree(schemas.canonical(s)), "inline", null, null);
        }
        if (o.documentType() != null && BuiltInSchemas.forDocumentType(o.documentType()).isEmpty()) {
            // Allowed: an unknown type with no schema still gets classification + generic key/values.
            return new Plan(null, "none", null, null);
        }
        return new Plan(null, o.documentType() != null ? "built_in" : "auto", null, null);
    }

    private JobView submit(UUID customerId, UUID documentId, ParseOptions o, Plan plan) {
        ObjectNode params = mapper.createObjectNode();
        if (o.documentType() != null) params.put("document_type", o.documentType());
        if (o.language() != null) params.put("language", o.language());
        params.put("include_text", Boolean.TRUE.equals(o.includeText()));
        params.put("include_evidence", o.includeEvidence() == null || o.includeEvidence());
        params.put("schema_source", plan.schemaSource());
        if (plan.schema() != null) params.set("schema", plan.schema());
        if (plan.schemaId() != null) {
            params.put("schema_id", plan.schemaId().toString());
            params.put("schema_version", plan.schemaVersion());
        }
        return jobs.submit(customerId, JobType.DOCUMENT_PARSE, List.of(documentId), params);
    }

    private ParseOptions readOptions(String json) {
        if (json == null || json.isBlank()) return ParseOptions.empty();
        try {
            ParseOptions o = mapper.readValue(json, ParseOptions.class);
            check(o);
            return o;
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("INVALID_OPTIONS", "'options' is not valid JSON for parse options: " + e.getOriginalMessage());
        }
    }

    private void check(ParseOptions o) {
        Set<ConstraintViolation<ParseOptions>> violations = validator.validate(o);
        if (!violations.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OPTIONS", "Invalid parse options",
                    violations.stream().map(v -> v.getPropertyPath() + ": " + v.getMessage()).toList());
        }
    }
}
