package com.docuflow;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Builds test PDFs in memory, so tests carry no binary fixtures. */
public final class TestDocuments {

    private TestDocuments() {}

    /** A one-page digital invoice whose figures are internally consistent. */
    public static byte[] invoicePdf() {
        return pdf(new Object[][]{
                {50, 780, "TAX INVOICE", true},
                {50, 750, "Example Supplies (Pty) Ltd", true}, {350, 750, "Invoice Number: INV-2026-001", false},
                {50, 735, "12 Bree Street, Cape Town, 8001", false}, {350, 735, "Invoice Date: 01/12/2026", false},
                {50, 720, "VAT Number: 4123456789", false}, {350, 720, "Due Date: 31 December 2026", false},
                {350, 705, "PO Number: PO-7781", false},
                {50, 680, "Bill To: Acme Accounting CC", false},
                {50, 640, "Description", true}, {300, 640, "Qty", true}, {370, 640, "Unit Price", true}, {470, 640, "Amount", true},
                {50, 622, "Printer paper A4 (box)", false}, {300, 622, "10", false}, {370, 622, "250.00", false}, {470, 622, "2,500.00", false},
                {50, 604, "Toner cartridge HP 305A", false}, {300, 604, "4", false}, {370, 604, "1,500.00", false}, {470, 604, "6,000.00", false},
                {50, 586, "Office chair ergonomic", false}, {300, 586, "1", false}, {370, 586, "2,369.57", false}, {470, 586, "2,369.57", false},
                {370, 550, "Subtotal:", false}, {470, 550, "R 10,869.57", false},
                {370, 534, "VAT (15%):", false}, {470, 534, "R 1,630.43", false},
                {370, 518, "Total Due:", true}, {470, 518, "R 12,500.00", true},
                {50, 480, "Currency: ZAR", false},
                {50, 464, "Payment Reference: INV2026001", false}});
    }

    public static byte[] simplePdf(String text) {
        return pdf(new Object[][]{{50, 780, text, false}});
    }

    private static byte[] pdf(Object[][] items) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                for (Object[] item : items) {
                    cs.beginText();
                    cs.setFont((Boolean) item[3] ? bold : regular, 10);
                    cs.newLineAtOffset((Integer) item[0], (Integer) item[1]);
                    cs.showText((String) item[2]);
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
