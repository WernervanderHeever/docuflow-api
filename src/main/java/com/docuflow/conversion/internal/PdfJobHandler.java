package com.docuflow.conversion.internal;

import com.docuflow.conversion.OfficeConversion;
import com.docuflow.conversion.PdfOperation;
import com.docuflow.jobs.*;
import com.docuflow.storage.DocumentStore;
import com.docuflow.storage.DownloadLink;
import com.docuflow.storage.FileType;
import com.docuflow.storage.StoredDocument;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
class PdfJobHandler implements JobHandler {

    private final DocumentStore store;
    private final PdfToolkit pdf;
    private final OfficeConversion office;
    private final SecretParams secrets;
    private final ObjectMapper mapper;

    PdfJobHandler(DocumentStore store, PdfToolkit pdf, OfficeConversion office, SecretParams secrets, ObjectMapper mapper) {
        this.store = store;
        this.pdf = pdf;
        this.office = office;
        this.secrets = secrets;
        this.mapper = mapper;
    }

    @Override
    public JobType type() {
        return JobType.PDF_OPERATION;
    }

    private record Output(String filename, FileType type, byte[] content) {}

    @Override
    public JobOutcome handle(JobContext ctx) throws Exception {
        PdfOperation op = PdfOperation.valueOf(ctx.params().path("operation").asText());
        PdfOptions opts;
        try {
            opts = PdfOptions.parse(op, secrets.open(ctx.params().path("options")));
        } catch (IllegalArgumentException e) {
            throw new JobFailedException("INVALID_OPTIONS", e.getMessage(), false);
        }

        List<StoredDocument> docs = new ArrayList<>();
        List<byte[]> contents = new ArrayList<>();
        for (UUID id : ctx.documentIds()) {
            docs.add(store.get(ctx.customerId(), id));
            contents.add(store.content(ctx.customerId(), id));
        }
        PdfInputs.check(op, docs.stream().map(StoredDocument::fileType).toList());

        String base = baseName(docs.get(0).filename());
        List<Output> outputs = new ArrayList<>();
        ObjectNode details = mapper.createObjectNode();
        int units = 0;

        try {
            for (int i = 0; i < docs.size(); i++) {
                units += docs.get(i).fileType() == FileType.PDF ? pdf.pageCount(contents.get(i)) : 1;
            }
            switch (op) {
                case CONVERT -> {
                    FileType t = docs.get(0).fileType();
                    byte[] out = t.isImage()
                            ? pdf.imagesToPdf(contents, List.of(t == FileType.JPEG))
                            : office.toPdf(contents.get(0), t);
                    outputs.add(new Output(base + ".pdf", FileType.PDF, out));
                }
                case MERGE -> outputs.add(new Output(base + "-merged.pdf", FileType.PDF, pdf.merge(contents)));
                case SPLIT -> {
                    List<byte[]> parts = pdf.split(contents.get(0), opts.ranges(), opts.every());
                    for (int i = 0; i < parts.size(); i++) {
                        outputs.add(new Output(base + "-part" + (i + 1) + ".pdf", FileType.PDF, parts.get(i)));
                    }
                }
                case EXTRACT_PAGES -> outputs.add(new Output(base + "-pages.pdf", FileType.PDF,
                        pdf.extractPages(contents.get(0), opts.ranges())));
                case ROTATE -> outputs.add(new Output(base + "-rotated.pdf", FileType.PDF,
                        pdf.rotate(contents.get(0), opts.degrees(), opts.ranges())));
                case COMPRESS -> {
                    byte[] out = pdf.compress(contents.get(0));
                    details.put("original_bytes", contents.get(0).length);
                    details.put("compressed_bytes", out.length);
                    outputs.add(new Output(base + "-compressed.pdf", FileType.PDF, out));
                }
                case TO_IMAGES -> {
                    FileType imgType = opts.imageFormat().equals("png") ? FileType.PNG : FileType.JPEG;
                    List<byte[]> images = pdf.toImages(contents.get(0), opts.imageFormat(), opts.dpi(), opts.ranges());
                    for (int i = 0; i < images.size(); i++) {
                        outputs.add(new Output(base + "-" + (i + 1) + "." + imgType.defaultExtension(), imgType, images.get(i)));
                    }
                }
                case IMAGES_TO_PDF -> outputs.add(new Output(base + ".pdf", FileType.PDF, pdf.imagesToPdf(contents,
                        docs.stream().map(d -> d.fileType() == FileType.JPEG).toList())));
                case WATERMARK -> outputs.add(new Output(base + "-watermarked.pdf", FileType.PDF,
                        pdf.watermark(contents.get(0), opts.watermarkText(), opts.opacity(), opts.fontSize(), opts.watermarkAngle())));
                case METADATA -> {
                    Map<String, Object> meta = pdf.metadata(contents.get(0));
                    details.set("metadata", mapper.valueToTree(meta));
                }
                case REMOVE_METADATA -> outputs.add(new Output(base + "-clean.pdf", FileType.PDF, pdf.removeMetadata(contents.get(0))));
                case PROTECT -> outputs.add(new Output(base + "-protected.pdf", FileType.PDF, pdf.protect(contents.get(0),
                        opts.userPassword(), opts.ownerPassword(), opts.allowPrinting(), opts.allowCopying())));
            }
        } catch (PdfToolkit.PdfInputException e) {
            throw new JobFailedException(e.code, e.getMessage(), false);
        }

        ObjectNode result = mapper.createObjectNode();
        result.put("operation", op.path());
        ArrayNode out = result.putArray("outputs");
        for (Output o : outputs) {
            StoredDocument saved = store.storeGenerated(ctx.customerId(), o.filename(), o.type(), o.content(), ctx.jobId());
            DownloadLink link = store.downloadLink(saved);
            ObjectNode n = out.addObject();
            n.put("document_id", saved.id().toString());
            n.put("filename", saved.filename());
            n.put("file_type", saved.fileType().name());
            n.put("size_bytes", saved.sizeBytes());
            n.put("download_url", link.url());
            n.put("download_url_expires_at", link.expiresAt().toString());
        }
        if (!details.isEmpty()) result.set("details", details);
        result.put("note", "Download links expire. GET /api/v1/documents/{document_id} returns a fresh link.");
        return new JobOutcome(result, Math.max(1, units));
    }

    private static String baseName(String filename) {
        int dot = filename.lastIndexOf('.');
        String b = dot > 0 ? filename.substring(0, dot) : filename;
        return b.isBlank() ? "document" : b;
    }
}
