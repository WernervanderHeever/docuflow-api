package com.docuflow.validation.internal;

import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.SchemaRegistry;
import com.docuflow.shared.ApiException;
import com.docuflow.tenant.CurrentTenant;
import com.docuflow.validation.ValidationEngine;
import com.docuflow.validation.ValidationResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * Standalone validation of data the customer already has (e.g. from their own
 * extraction, or corrected by a human). Lightweight, so it runs synchronously.
 */
@RestController
@RequestMapping("/api/v1/validation")
@Tag(name = "Validation", description = "Validate data against schemas and business rules")
class ValidationController {

    private final ValidationEngine engine;
    private final SchemaRegistry schemas;
    private final ObjectMapper mapper;

    ValidationController(ValidationEngine engine, SchemaRegistry schemas, ObjectMapper mapper) {
        this.engine = engine;
        this.schemas = schemas;
        this.mapper = mapper;
    }

    /** Exactly one of {@code schema_id}, {@code schema} or {@code document_type} selects the schema. */
    record ValidateRequest(@NotNull JsonNode data, UUID schemaId, JsonNode schema, String documentType) {}

    record InvoiceValidateRequest(@NotNull JsonNode data) {}

    @PostMapping("/fields")
    @Operation(summary = "Validate data against a schema",
            description = "Choose the schema with exactly one of `schema_id` (saved), `schema` (inline) or `document_type` (built-in). "
                    + "Errors are grouped by category: syntactic, mathematical and consistency. External verification "
                    + "(e.g. registry lookups) is not performed.")
    ValidationResult validate(@Valid @RequestBody ValidateRequest request) {
        int selectors = (request.schemaId() != null ? 1 : 0) + (request.schema() != null ? 1 : 0) + (request.documentType() != null ? 1 : 0);
        if (selectors != 1) {
            throw ApiException.badRequest("INVALID_REQUEST", "Provide exactly one of schema_id, schema or document_type");
        }
        ExtractionSchema schema;
        if (request.schemaId() != null) {
            schema = schemas.get(CurrentTenant.customerId(), request.schemaId()).schema();
        } else if (request.schema() != null) {
            schema = schemas.parseInline(mapper.convertValue(request.schema(), Object.class));
        } else {
            schema = BuiltInSchemas.forDocumentType(request.documentType())
                    .orElseThrow(() -> ApiException.badRequest("UNKNOWN_DOCUMENT_TYPE", "No built-in schema for " + request.documentType()));
        }
        return engine.validate(toMap(request.data()), schema);
    }

    @PostMapping("/invoice")
    @Operation(summary = "Validate invoice data with the built-in invoice rules",
            description = "Checks required fields, types, subtotal + tax = total, line items = subtotal, and invoice date <= due date.")
    ValidationResult validateInvoice(@Valid @RequestBody InvoiceValidateRequest request) {
        return engine.validate(toMap(request.data()), BuiltInSchemas.INVOICE);
    }

    private Map<String, Object> toMap(JsonNode data) {
        if (!data.isObject()) {
            throw ApiException.badRequest("INVALID_REQUEST", "'data' must be a JSON object");
        }
        // Decimals arrive as BigDecimal (see JacksonConfig) so money is never rounded through double.
        return mapper.convertValue(data, new TypeReference<>() {});
    }
}
