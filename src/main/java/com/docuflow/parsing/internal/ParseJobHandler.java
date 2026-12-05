package com.docuflow.parsing.internal;

import com.docuflow.extraction.*;
import com.docuflow.jobs.*;
import com.docuflow.ocr.DocumentText;
import com.docuflow.ocr.OcrLine;
import com.docuflow.ocr.OcrPage;
import com.docuflow.ocr.TextExtractor;
import com.docuflow.ocr.TextSource;
import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.SchemaParser;
import com.docuflow.validation.IssueCategory;
import com.docuflow.validation.ValidationEngine;
import com.docuflow.validation.ValidationIssue;
import com.docuflow.validation.ValidationResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * The Document-to-JSON pipeline:
 * text extraction → classification → schema resolution → extraction → validation.
 */
@Component
class ParseJobHandler implements JobHandler {

    /** Fields extracted below this confidence are flagged for review. */
    static final double REVIEW_THRESHOLD = 0.6;

    private final TextExtractor textExtractor;
    private final DocumentClassifier classifier;
    private final ExtractionEngine engine;
    private final KeyValueExtractor keyValues;
    private final ValidationEngine validator;
    private final ObjectMapper mapper;
    private final SchemaParser schemaParser = new SchemaParser();

    ParseJobHandler(TextExtractor textExtractor, DocumentClassifier classifier, ExtractionEngine engine,
                    KeyValueExtractor keyValues, ValidationEngine validator, ObjectMapper mapper) {
        this.textExtractor = textExtractor;
        this.classifier = classifier;
        this.engine = engine;
        this.keyValues = keyValues;
        this.validator = validator;
        this.mapper = mapper;
    }

    @Override
    public JobType type() {
        return JobType.DOCUMENT_PARSE;
    }

    @Override
    public JobOutcome handle(JobContext ctx) {
        long start = System.currentTimeMillis();
        JsonNode p = ctx.params();
        UUID documentId = ctx.documentIds().get(0);

        // 1. Text
        DocumentText text = textExtractor.extract(ctx.customerId(), documentId, p.path("language").asText(null));
        ExtractionInput input = toInput(text);
        String fullText = input.fullText();

        // 2. Classification
        Classification classification = classifier.classify(fullText);
        String requestedType = p.path("document_type").asText(null);
        String documentType = requestedType != null ? requestedType : classification.documentType();

        // 3. Schema
        ExtractionSchema schema = null;
        String schemaSource = p.path("schema_source").asText("auto");
        if (p.hasNonNull("schema")) {
            schema = schemaParser.parse(mapper.convertValue(p.get("schema"), Object.class));
        } else if (!"none".equals(schemaSource)) {
            schema = BuiltInSchemas.forDocumentType(documentType).orElse(null);
            schemaSource = schema == null ? "none" : "built_in";
        }

        ObjectNode result = mapper.createObjectNode();
        result.put("document_id", documentId.toString());
        result.put("status", "completed");
        result.put("document_type", documentType);
        result.putObject("classification")
                .put("detected_type", classification.documentType())
                .put("confidence", classification.confidence());

        List<ValidationIssue> extraIssues = new ArrayList<>();
        if (requestedType != null && !classification.documentType().equals(Classification.UNKNOWN)
                && !classification.documentType().equals(requestedType) && classification.confidence() >= 0.6) {
            extraIssues.add(ValidationIssue.warning("DOCUMENT_TYPE_MISMATCH", null,
                    "Requested " + requestedType + " but the document looks like " + classification.documentType(), IssueCategory.EXTRACTION));
        }

        // 4 + 5. Extraction and validation
        if (schema != null) {
            ExtractionResult extracted = engine.extract(input, schema);
            for (FieldEvidence e : extracted.evidence()) {
                if (e.confidence() < REVIEW_THRESHOLD) {
                    extraIssues.add(ValidationIssue.warning("LOW_CONFIDENCE", e.path(),
                                    "Extracted with low confidence (" + e.confidence() + ") by " + e.method(), IssueCategory.EXTRACTION)
                            .withSuggestion("Review this value; adding an alias for its label usually raises confidence"));
                }
            }
            ValidationResult validation = validator.validate(extracted.data(), schema).plus(extraIssues);
            result.set("data", mapper.valueToTree(extracted.data()));
            ObjectNode v = mapper.valueToTree(validation);
            v.put("external_verification", "not_performed");
            result.set("validation", v);
            if (p.path("include_evidence").asBoolean(true)) {
                ObjectNode fields = result.putObject("fields");
                for (FieldEvidence e : extracted.evidence()) {
                    fields.putObject(e.path())
                            .put("confidence", e.confidence())
                            .put("method", e.method())
                            .put("source", e.source())
                            .put("page", e.page());
                }
            }
        } else {
            result.set("data", mapper.valueToTree(Map.of()));
            result.set("key_values", mapper.valueToTree(keyValues.extract(input)));
            ValidationResult empty = ValidationResult.of(extraIssues, List.of(), List.of());
            ObjectNode v = mapper.valueToTree(empty);
            v.put("external_verification", "not_performed");
            result.set("validation", v);
        }

        if (p.path("include_text").asBoolean(false)) {
            result.put("text", text.fullText());
        }

        ObjectNode meta = result.putObject("metadata");
        meta.put("pages", text.pages().size());
        meta.put("text_source", textSource(text));
        meta.put("ocr_confidence", Math.round(text.meanConfidence() * 1000) / 1000.0);
        meta.put("text_engine", text.engine());
        meta.put("extraction_engine", engine.name());
        ObjectNode schemaMeta = meta.putObject("schema").put("source", schemaSource);
        if (p.hasNonNull("schema_id")) {
            schemaMeta.put("id", p.get("schema_id").asText()).put("version", p.path("schema_version").asInt());
        }
        meta.put("processing_time_ms", System.currentTimeMillis() - start);

        return new JobOutcome(result, Math.max(1, text.pages().size()));
    }

    static ExtractionInput toInput(DocumentText text) {
        List<TextLine> lines = new ArrayList<>();
        for (OcrPage page : text.pages()) {
            for (OcrLine l : page.lines()) {
                if (l.bbox() == null) {
                    lines.add(new TextLine(l.text(), page.pageNumber(), l.confidence(), null, null, null));
                } else {
                    lines.add(new TextLine(l.text(), page.pageNumber(), l.confidence(), l.bbox().x(), l.bbox().y(), l.bbox().height()));
                }
            }
        }
        return new ExtractionInput(lines);
    }

    private static String textSource(DocumentText text) {
        boolean ocr = text.pages().stream().anyMatch(pg -> pg.source() == TextSource.OCR);
        boolean layer = text.pages().stream().anyMatch(pg -> pg.source() == TextSource.TEXT_LAYER);
        return ocr && layer ? "mixed" : ocr ? "ocr" : "text_layer";
    }
}
