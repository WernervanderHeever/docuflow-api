package com.docuflow.schema.internal;

import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.StoredSchema;
import com.docuflow.shared.ApiException;
import com.docuflow.shared.PageResponse;
import com.docuflow.tenant.CurrentTenant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/schemas")
@Tag(name = "Schemas", description = "Configurable JSON extraction schemas")
class SchemaController {

    private final SchemaService schemas;
    private final ObjectMapper mapper;

    SchemaController(SchemaService schemas, ObjectMapper mapper) {
        this.schemas = schemas;
        this.mapper = mapper;
    }

    record CreateSchemaRequest(@NotBlank @Size(max = 100) @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9 _.-]*") String name,
                               @Size(max = 500) String description,
                               @NotNull JsonNode definition) {}

    record SchemaView(UUID id, String name, String description, int version, Map<String, Object> definition, Instant createdAt) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Save a schema (saving an existing name creates a new version)",
            description = """
                    `definition` accepts a shorthand map (`{"invoice_number": "string", "total": "decimal"}`) or the full form
                    (`{"fields": [...], "rules": [...]}`). Types: string, integer, decimal, boolean, date, currency, object, array.
                    Field options: required, description, aliases, pattern, format (email, za_id_number, za_vat_number, iban,
                    iso_currency), minimum, maximum, enum, properties (object), items (array).
                    Rules: sum, items_sum, date_order. Invalid schemas return 400 INVALID_SCHEMA listing every problem.""")
    SchemaView create(@Valid @RequestBody CreateSchemaRequest request) {
        Object definition = mapper.convertValue(request.definition(), Object.class);
        return view(schemas.create(CurrentTenant.customerId(), request.name().trim(), request.description(), definition));
    }

    @GetMapping
    @Operation(summary = "List saved schemas")
    PageResponse<SchemaView> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("name").and(Sort.by(Sort.Direction.DESC, "version")));
        return PageResponse.of(schemas.list(CurrentTenant.customerId(), pageable), this::view);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a saved schema")
    SchemaView get(@PathVariable UUID id) {
        return view(schemas.get(CurrentTenant.customerId(), id));
    }

    @GetMapping("/built-in")
    @Operation(summary = "List built-in schemas by document type", description = "Used when a parse request names a document_type without a schema. Copy one as a starting point for your own.")
    Map<String, Object> builtIn() {
        Map<String, Object> out = new TreeMap<>();
        for (String type : BuiltInSchemas.documentTypes()) {
            out.put(type, schemas.canonical(BuiltInSchemas.forDocumentType(type).orElseThrow()));
        }
        return out;
    }

    @GetMapping("/built-in/{documentType}")
    @Operation(summary = "Get one built-in schema")
    Map<String, Object> builtIn(@PathVariable String documentType) {
        return BuiltInSchemas.forDocumentType(documentType).map(schemas::canonical)
                .orElseThrow(() -> ApiException.notFound("Built-in schema"));
    }

    private SchemaView view(StoredSchema s) {
        return new SchemaView(s.id(), s.name(), s.description(), s.version(), schemas.canonical(s.schema()), s.createdAt());
    }
}
