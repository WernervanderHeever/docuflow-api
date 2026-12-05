package com.docuflow.ocr.internal;

import com.docuflow.jobs.*;
import com.docuflow.ocr.DocumentText;
import com.docuflow.ocr.OcrLine;
import com.docuflow.ocr.OcrPage;
import com.docuflow.ocr.TextExtractor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
class OcrJobHandler implements JobHandler {

    private final TextExtractor extractor;
    private final ObjectMapper mapper;

    OcrJobHandler(TextExtractor extractor, ObjectMapper mapper) {
        this.extractor = extractor;
        this.mapper = mapper;
    }

    @Override
    public JobType type() {
        return JobType.OCR;
    }

    @Override
    public JobOutcome handle(JobContext ctx) {
        long start = System.currentTimeMillis();
        UUID documentId = ctx.documentIds().get(0);
        DocumentText text = extractor.extract(ctx.customerId(), documentId, ctx.params().path("language").asText(null));
        boolean includeLines = ctx.params().path("include_lines").asBoolean(true);

        ObjectNode result = mapper.createObjectNode();
        result.put("document_id", documentId.toString());
        result.put("language", text.language());
        result.put("engine", text.engine());
        result.put("confidence", text.meanConfidence());
        result.put("text", text.fullText());
        ArrayNode pages = result.putArray("pages");
        for (OcrPage p : text.pages()) {
            ObjectNode pn = pages.addObject();
            pn.put("page", p.pageNumber());
            pn.put("source", p.source().name().toLowerCase());
            pn.put("confidence", p.confidence());
            pn.put("text", p.text());
            if (includeLines) {
                ArrayNode lines = pn.putArray("lines");
                for (OcrLine l : p.lines()) {
                    ObjectNode ln = lines.addObject();
                    ln.put("text", l.text());
                    ln.put("confidence", l.confidence());
                    if (l.bbox() != null) {
                        ObjectNode b = ln.putObject("bbox");
                        b.put("x", l.bbox().x());
                        b.put("y", l.bbox().y());
                        b.put("width", l.bbox().width());
                        b.put("height", l.bbox().height());
                    }
                }
            }
        }
        result.putObject("metadata").put("pages", text.pages().size())
                .put("processing_time_ms", System.currentTimeMillis() - start);
        return new JobOutcome(result, text.pages().size());
    }
}
