package com.docuflow.ocr.internal;

import com.docuflow.conversion.OfficeConversion;
import com.docuflow.jobs.JobFailedException;
import com.docuflow.ocr.*;
import com.docuflow.storage.DocumentStore;
import com.docuflow.storage.FileType;
import com.docuflow.storage.StoredDocument;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Service
class TextExtractionService implements TextExtractor {

    private final DocumentStore store;
    private final OcrEngine engine;
    private final OfficeConversion office;
    private final OcrProperties props;

    TextExtractionService(DocumentStore store, OcrEngine engine, OfficeConversion office, OcrProperties props) {
        this.store = store;
        this.engine = engine;
        this.office = office;
        this.props = props;
    }

    @Override
    public DocumentText extract(UUID customerId, UUID documentId, String language) {
        String lang = language == null || language.isBlank() ? props.defaultLanguage() : language;
        if (!TesseractCliOcrEngine.isValidLanguage(lang)) {
            throw new JobFailedException("INVALID_LANGUAGE", "Invalid language code: " + lang, false);
        }
        StoredDocument doc = store.get(customerId, documentId);
        byte[] content = store.content(customerId, documentId);
        try {
            List<OcrPage> pages = switch (doc.fileType()) {
                case PDF -> fromPdf(content, lang);
                case PNG, JPEG, TIFF -> fromImage(content, doc.fileType(), lang);
                case DOCX, XLSX, PPTX, HTML -> fromPdf(office.toPdf(content, doc.fileType()), lang);
            };
            return new DocumentText(pages, lang, describeEngine(pages));
        } catch (IOException e) {
            throw new JobFailedException("TEXT_EXTRACTION_FAILED", "Could not extract text from the document", true, e);
        }
    }

    private String describeEngine(List<OcrPage> pages) {
        boolean anyOcr = pages.stream().anyMatch(p -> p.source() == TextSource.OCR);
        boolean anyText = pages.stream().anyMatch(p -> p.source() == TextSource.TEXT_LAYER);
        if (anyOcr && anyText) return "pdf-text-layer+" + engine.name();
        return anyOcr ? engine.name() : "pdf-text-layer";
    }

    /** Per page: use the embedded text layer if it has real content, otherwise render and OCR. */
    private List<OcrPage> fromPdf(byte[] pdf, String lang) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            int n = doc.getNumberOfPages();
            if (n > props.maxPages()) {
                throw new JobFailedException("TOO_MANY_PAGES", "Documents are limited to " + props.maxPages() + " pages", false);
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            PDFRenderer renderer = null;
            List<OcrPage> pages = new ArrayList<>();
            for (int i = 1; i <= n; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(doc);
                if (text.replaceAll("\\s", "").length() >= props.textLayerMinChars()) {
                    pages.add(textLayerPage(i, text));
                } else {
                    if (renderer == null) renderer = new PDFRenderer(doc);
                    BufferedImage image = renderer.renderImageWithDPI(i - 1, props.renderDpi(), ImageType.GRAY);
                    pages.addAll(ocrImage(image, i, lang));
                }
            }
            return pages;
        } catch (InvalidPasswordException e) {
            throw new JobFailedException("PDF_PASSWORD_PROTECTED", "The PDF is password-protected", false);
        }
    }

    private List<OcrPage> fromImage(byte[] content, FileType type, String lang) throws IOException {
        Path dir = Files.createTempDirectory("docuflow-ocr-");
        try {
            Path file = dir.resolve("page." + type.defaultExtension());
            Files.write(file, content);
            List<OcrPage> pages = engine.recognise(file, 1, lang);
            if (pages.size() > props.maxPages()) {
                throw new JobFailedException("TOO_MANY_PAGES", "Documents are limited to " + props.maxPages() + " pages", false);
            }
            return pages;
        } finally {
            deleteRecursively(dir);
        }
    }

    private List<OcrPage> ocrImage(BufferedImage image, int pageNumber, String lang) throws IOException {
        Path dir = Files.createTempDirectory("docuflow-ocr-");
        try {
            Path file = dir.resolve("page.png");
            ImageIO.write(image, "png", file.toFile());
            return engine.recognise(file, pageNumber, lang);
        } finally {
            deleteRecursively(dir);
        }
    }

    private static OcrPage textLayerPage(int pageNumber, String text) {
        List<OcrLine> lines = text.lines().map(String::strip).filter(l -> !l.isEmpty())
                .map(l -> new OcrLine(l, 1.0, null)).toList();
        return new OcrPage(pageNumber, TextSource.TEXT_LAYER, 1.0, lines);
    }

    private static void deleteRecursively(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // best effort
        }
    }
}
