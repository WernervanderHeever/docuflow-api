package com.docuflow.conversion.internal;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;

/** PDF operations on Apache PDFBox 3. Stateless; one instance is shared. */
class PdfToolkit {

    static final int MAX_PAGES = 1000;

    static class PdfInputException extends RuntimeException {
        final String code;
        PdfInputException(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    PDDocument load(byte[] pdf) throws IOException {
        try {
            PDDocument doc = Loader.loadPDF(pdf);
            if (doc.getNumberOfPages() > MAX_PAGES) {
                doc.close();
                throw new PdfInputException("TOO_MANY_PAGES", "PDF has more than " + MAX_PAGES + " pages");
            }
            return doc;
        } catch (InvalidPasswordException e) {
            throw new PdfInputException("PDF_PASSWORD_PROTECTED", "The PDF is password-protected");
        } catch (IOException e) {
            throw new PdfInputException("INVALID_PDF", "The file could not be read as a PDF");
        }
    }

    int pageCount(byte[] pdf) throws IOException {
        try (PDDocument d = load(pdf)) {
            return d.getNumberOfPages();
        }
    }

    byte[] merge(List<byte[]> pdfs) throws IOException {
        List<PDDocument> sources = new ArrayList<>();
        try (PDDocument dest = new PDDocument()) {
            PDFMergerUtility merger = new PDFMergerUtility();
            int pages = 0;
            for (byte[] bytes : pdfs) {
                PDDocument src = load(bytes);
                sources.add(src);
                pages += src.getNumberOfPages();
                if (pages > MAX_PAGES) throw new PdfInputException("TOO_MANY_PAGES", "Merged PDF would exceed " + MAX_PAGES + " pages");
                merger.appendDocument(dest, src);
            }
            return save(dest);
        } finally {
            for (PDDocument s : sources) s.close();
        }
    }

    /** One output PDF per range, or per chunk of {@code every} pages. */
    List<byte[]> split(byte[] pdf, List<int[]> ranges, Integer every) throws IOException {
        try (PDDocument src = load(pdf)) {
            int n = src.getNumberOfPages();
            List<int[]> chunks = new ArrayList<>();
            if (!ranges.isEmpty()) {
                for (int[] r : ranges) chunks.add(resolve(r, n));
            } else {
                for (int start = 1; start <= n; start += every) chunks.add(new int[]{start, Math.min(n, start + every - 1)});
            }
            if (chunks.size() > 200) throw new PdfInputException("TOO_MANY_OUTPUTS", "Split would produce more than 200 files");
            List<byte[]> out = new ArrayList<>();
            for (int[] c : chunks) out.add(copyPages(src, List.of(c)));
            return out;
        }
    }

    byte[] extractPages(byte[] pdf, List<int[]> ranges) throws IOException {
        try (PDDocument src = load(pdf)) {
            List<int[]> resolved = new ArrayList<>();
            for (int[] r : ranges) resolved.add(resolve(r, src.getNumberOfPages()));
            return copyPages(src, resolved);
        }
    }

    byte[] rotate(byte[] pdf, int degrees, List<int[]> ranges) throws IOException {
        try (PDDocument doc = load(pdf)) {
            Set<Integer> targets = selectedPages(ranges, doc.getNumberOfPages());
            for (int i = 1; i <= doc.getNumberOfPages(); i++) {
                if (targets.contains(i)) {
                    PDPage page = doc.getPage(i - 1);
                    page.setRotation((page.getRotation() + degrees) % 360);
                }
            }
            return save(doc);
        }
    }

    /** Lossless structural compression (object streams + compressed xref). */
    byte[] compress(byte[] pdf) throws IOException {
        try (PDDocument doc = load(pdf)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out, CompressParameters.DEFAULT_COMPRESSION);
            byte[] compressed = out.toByteArray();
            return compressed.length < pdf.length ? compressed : pdf;
        }
    }

    List<byte[]> toImages(byte[] pdf, String format, int dpi, List<int[]> ranges) throws IOException {
        try (PDDocument doc = load(pdf)) {
            Set<Integer> targets = selectedPages(ranges, doc.getNumberOfPages());
            if (targets.size() > 100) throw new PdfInputException("TOO_MANY_OUTPUTS", "At most 100 pages can be rendered per job");
            PDFRenderer renderer = new PDFRenderer(doc);
            List<byte[]> images = new ArrayList<>();
            for (int i = 1; i <= doc.getNumberOfPages(); i++) {
                if (!targets.contains(i)) continue;
                BufferedImage img = renderer.renderImageWithDPI(i - 1, dpi, ImageType.RGB);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(img, format, out);
                images.add(out.toByteArray());
            }
            return images;
        }
    }

    /** One page per image, each scaled to fit an A4 page in the image's orientation. */
    byte[] imagesToPdf(List<byte[]> images, List<Boolean> isJpeg) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < images.size(); i++) {
                byte[] bytes = images.get(i);
                PDImageXObject img;
                if (isJpeg.get(i)) {
                    img = JPEGFactory.createFromByteArray(doc, bytes);
                } else {
                    BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
                    if (bi == null) throw new PdfInputException("INVALID_IMAGE", "Image " + (i + 1) + " could not be decoded");
                    img = LosslessFactory.createFromImage(doc, bi);
                }
                boolean landscape = img.getWidth() > img.getHeight();
                PDRectangle size = landscape ? new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth()) : PDRectangle.A4;
                PDPage page = new PDPage(size);
                doc.addPage(page);
                float margin = 18;
                float scale = Math.min((size.getWidth() - 2 * margin) / img.getWidth(), (size.getHeight() - 2 * margin) / img.getHeight());
                float w = img.getWidth() * scale, h = img.getHeight() * scale;
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.drawImage(img, (size.getWidth() - w) / 2, (size.getHeight() - h) / 2, w, h);
                }
            }
            return save(doc);
        }
    }

    byte[] watermark(byte[] pdf, String text, float opacity, float fontSize, float angleDegrees) throws IOException {
        try (PDDocument doc = load(pdf)) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            float textWidth;
            try {
                textWidth = font.getStringWidth(text) / 1000f * fontSize;
            } catch (IllegalArgumentException e) {
                throw new PdfInputException("UNSUPPORTED_CHARACTERS", "Watermark text contains characters the standard font cannot render");
            }
            PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(opacity);
            for (PDPage page : doc.getPages()) {
                PDRectangle box = page.getMediaBox();
                try (PDPageContentStream cs = new PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.setGraphicsStateParameters(gs);
                    cs.setNonStrokingColor(0.5f, 0.5f, 0.5f);
                    cs.beginText();
                    cs.setFont(font, fontSize);
                    Matrix m = Matrix.getRotateInstance(Math.toRadians(angleDegrees),
                            box.getLowerLeftX() + box.getWidth() / 2, box.getLowerLeftY() + box.getHeight() / 2);
                    m.translate(-textWidth / 2, -fontSize / 3);
                    cs.setTextMatrix(m);
                    cs.showText(text);
                    cs.endText();
                }
            }
            return save(doc);
        }
    }

    Map<String, Object> metadata(byte[] pdf) throws IOException {
        try (PDDocument doc = load(pdf)) {
            PDDocumentInformation info = doc.getDocumentInformation();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pages", doc.getNumberOfPages());
            m.put("pdf_version", doc.getVersion());
            m.put("encrypted", doc.isEncrypted());
            putIfPresent(m, "title", info.getTitle());
            putIfPresent(m, "author", info.getAuthor());
            putIfPresent(m, "subject", info.getSubject());
            putIfPresent(m, "keywords", info.getKeywords());
            putIfPresent(m, "creator", info.getCreator());
            putIfPresent(m, "producer", info.getProducer());
            if (info.getCreationDate() != null) m.put("created_at", info.getCreationDate().toInstant().toString());
            if (info.getModificationDate() != null) m.put("modified_at", info.getModificationDate().toInstant().toString());
            if (doc.getNumberOfPages() > 0) {
                PDRectangle box = doc.getPage(0).getMediaBox();
                m.put("first_page_size_pt", Map.of("width", box.getWidth(), "height", box.getHeight()));
            }
            m.put("has_xmp_metadata", doc.getDocumentCatalog().getMetadata() != null);
            return m;
        }
    }

    byte[] removeMetadata(byte[] pdf) throws IOException {
        try (PDDocument doc = load(pdf)) {
            doc.setDocumentInformation(new PDDocumentInformation());
            doc.getDocumentCatalog().setMetadata(null);
            return save(doc);
        }
    }

    byte[] protect(byte[] pdf, String userPassword, String ownerPassword, boolean allowPrinting, boolean allowCopying) throws IOException {
        try (PDDocument doc = load(pdf)) {
            AccessPermission ap = new AccessPermission();
            ap.setCanPrint(allowPrinting);
            ap.setCanExtractContent(allowCopying);
            ap.setCanModify(false);
            String owner = ownerPassword != null && !ownerPassword.isBlank() ? ownerPassword : UUID.randomUUID().toString();
            StandardProtectionPolicy policy = new StandardProtectionPolicy(owner, userPassword, ap);
            policy.setEncryptionKeyLength(256);
            doc.protect(policy);
            return save(doc);
        }
    }

    private static byte[] copyPages(PDDocument src, List<int[]> resolvedRanges) throws IOException {
        try (PDDocument out = new PDDocument()) {
            for (int[] r : resolvedRanges) {
                for (int p = r[0]; p <= r[1]; p++) {
                    out.importPage(src.getPage(p - 1));
                }
            }
            return save(out);
        }
    }

    private static int[] resolve(int[] range, int pageCount) {
        int end = range[1] == -1 ? pageCount : range[1];
        if (range[0] > pageCount || end > pageCount) {
            throw new PdfInputException("PAGE_OUT_OF_RANGE", "Page range " + range[0] + "-" + end + " exceeds page count " + pageCount);
        }
        return new int[]{range[0], end};
    }

    private static Set<Integer> selectedPages(List<int[]> ranges, int pageCount) {
        Set<Integer> s = new TreeSet<>();
        if (ranges.isEmpty()) {
            for (int i = 1; i <= pageCount; i++) s.add(i);
        } else {
            for (int[] r : ranges) {
                int[] rr = resolve(r, pageCount);
                for (int i = rr[0]; i <= rr[1]; i++) s.add(i);
            }
        }
        return s;
    }

    private static byte[] save(PDDocument doc) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.save(out);
        return out.toByteArray();
    }

    private static void putIfPresent(Map<String, Object> m, String key, String value) {
        if (value != null && !value.isBlank()) m.put(key, value);
    }
}
