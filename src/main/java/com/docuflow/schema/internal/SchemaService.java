package com.docuflow.schema.internal;

import com.docuflow.schema.*;
import com.docuflow.shared.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
class SchemaService implements SchemaRegistry {

    private final SchemaRepository repository;
    private final ObjectMapper mapper;
    private final SchemaParser parser = new SchemaParser();
    private final SchemaSerializer serializer = new SchemaSerializer();

    SchemaService(SchemaRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Transactional
    StoredSchema create(UUID customerId, String name, String description, Object definition) {
        ExtractionSchema schema = parseInline(definition);
        int version = repository.maxVersion(customerId, name) + 1;
        try {
            SchemaEntity saved = repository.saveAndFlush(new SchemaEntity(customerId, name, description, version, write(canonical(schema))));
            return toStored(saved);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_SCHEMA_UPDATE", "Another version of this schema was saved at the same time; retry");
        }
    }

    @Transactional(readOnly = true)
    Page<StoredSchema> list(UUID customerId, Pageable pageable) {
        return repository.findByCustomerId(customerId, pageable).map(this::toStored);
    }

    @Override
    @Transactional(readOnly = true)
    public StoredSchema get(UUID customerId, UUID schemaId) {
        return repository.findByIdAndCustomerId(schemaId, customerId).map(this::toStored)
                .orElseThrow(() -> ApiException.notFound("Schema"));
    }

    @Override
    public ExtractionSchema parseInline(Object json) {
        try {
            return parser.parse(json);
        } catch (SchemaDefinitionException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCHEMA", "The extraction schema is invalid", e.problems());
        }
    }

    @Override
    public Map<String, Object> canonical(ExtractionSchema schema) {
        return serializer.toMap(schema);
    }

    private StoredSchema toStored(SchemaEntity e) {
        try {
            Map<String, Object> def = mapper.readValue(e.getDefinition(), new TypeReference<>() {});
            return new StoredSchema(e.getId(), e.getName(), e.getDescription(), e.getVersion(), parser.parse(def), e.getCreatedAt());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored schema is not valid JSON", ex);
        }
    }

    private String write(Map<String, Object> value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
