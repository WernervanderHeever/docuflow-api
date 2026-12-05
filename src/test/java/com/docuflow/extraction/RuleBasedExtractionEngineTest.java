package com.docuflow.extraction;

import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.SchemaParser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RuleBasedExtractionEngineTest {

    /** Text as PDFBox's PDFTextStripper (sortByPosition) emits it for the sample invoice. */
    static final String INVOICE_TEXT = """
            TAX INVOICE
            Example Supplies (Pty) Ltd Invoice Number: INV-2026-001
            12 Bree Street, Cape Town, 8001 Invoice Date: 01/12/2026
            VAT Number: 4123456789 Due Date: 31 December 2026
            PO Number: PO-7781
            Bill To: Acme Accounting CC
            Customer Email: accounts@acme.example
            Description Qty Unit Price Amount
            Printer paper A4 (box) 10 250.00 2,500.00
            Toner cartridge HP 305A 4 1,500.00 6,000.00
            Office chair ergonomic 1 2,369.57 2,369.57
            Subtotal: R 10,869.57
            VAT (15%): R 1,630.43
            Total Due: R 12,500.00
            Currency: ZAR
            Payment Reference: INV2026001
            """;

    private final RuleBasedExtractionEngine engine = new RuleBasedExtractionEngine();

    @Test
    void extractsBuiltInInvoiceSchema() {
        Map<String, Object> d = engine.extract(ExtractionInput.ofText(INVOICE_TEXT), BuiltInSchemas.INVOICE).data();
        assertEquals("INV-2026-001", d.get("invoice_number"));
        assertEquals("2026-12-01", d.get("invoice_date"));
        assertEquals("2026-12-31", d.get("due_date"));
        assertEquals("PO-7781", d.get("purchase_order_number"));
        assertEquals("Example Supplies (Pty) Ltd", d.get("supplier_name"));
        assertEquals("4123456789", d.get("supplier_vat_number"));
        assertEquals("Acme Accounting CC", d.get("customer_name"));
        assertEquals(new BigDecimal("10869.57"), d.get("subtotal"));
        assertEquals(new BigDecimal("1630.43"), d.get("tax_amount"));
        assertEquals(new BigDecimal("12500.00"), d.get("total_amount"));
        assertEquals("ZAR", d.get("currency"));
        assertEquals("INV2026001", d.get("payment_reference"));

        List<?> items = (List<?>) d.get("line_items");
        assertEquals(3, items.size());
        Map<?, ?> second = (Map<?, ?>) items.get(1);
        assertEquals("Toner cartridge HP 305A", second.get("description"));
        assertEquals(new BigDecimal("4"), second.get("quantity"));
        assertEquals(new BigDecimal("1500.00"), second.get("unit_price"));
        assertEquals(new BigDecimal("6000.00"), second.get("amount"));
    }

    @Test
    void reportsEvidenceForEveryExtractedField() {
        ExtractionResult r = engine.extract(ExtractionInput.ofText(INVOICE_TEXT), BuiltInSchemas.INVOICE);
        FieldEvidence total = r.evidence().stream().filter(e -> e.path().equals("total_amount")).findFirst().orElseThrow();
        assertEquals("label", total.method());
        assertTrue(total.confidence() > 0.9);
        assertTrue(total.source().contains("Total Due"));
        FieldEvidence supplier = r.evidence().stream().filter(e -> e.path().equals("supplier_name")).findFirst().orElseThrow();
        assertEquals("heuristic", supplier.method());
        assertTrue(supplier.confidence() < 0.7);
    }

    @Test
    void customSchemaWithAliasesPatternAndNestedObject() {
        ExtractionSchema schema = new SchemaParser().parse(Map.of(
                "claim_number", Map.of("type", "string", "aliases", List.of("claim ref"), "pattern", "CLM-\\d+"),
                "service_date", "date",
                "patient", Map.of("type", "object", "properties", Map.of("name", "string", "member_number", "string")),
                "amount_claimed", "decimal"));
        String text = """
                MEDICAL CLAIM
                Claim Ref: our ref CLM-88123 (urgent)
                Patient Name: Jane Doe
                Patient Member Number: 1002003
                Service Date: 2026-11-03
                Amount Claimed: R 1 250,00
                """;
        Map<String, Object> d = engine.extract(ExtractionInput.ofText(text), schema).data();
        assertEquals("CLM-88123", d.get("claim_number"));
        assertEquals("2026-11-03", d.get("service_date"));
        assertEquals(new BigDecimal("1250.00"), d.get("amount_claimed"));
        Map<?, ?> patient = (Map<?, ?>) d.get("patient");
        assertEquals("Jane Doe", patient.get("name"));
        assertEquals("1002003", patient.get("member_number"));
    }

    @Test
    void readsValueOnTheLineBelowItsLabel() {
        ExtractionSchema schema = new SchemaParser().parse(Map.of("account_number", "string", "closing_balance", "decimal"));
        Map<String, Object> d = engine.extract(ExtractionInput.ofText("Account Number\n62 1234 5678\nClosing Balance\n4,210.55"), schema).data();
        assertEquals("62 1234 5678", d.get("account_number"));
        assertEquals(new BigDecimal("4210.55"), d.get("closing_balance"));
    }

    @Test
    void missingFieldsAreNullNotAbsent() {
        Map<String, Object> d = engine.extract(ExtractionInput.ofText("Nothing useful here"),
                new SchemaParser().parse(Map.of("invoice_number", "string"))).data();
        assertTrue(d.containsKey("invoice_number"));
        assertNull(d.get("invoice_number"));
    }

    @Test
    void mergesOcrLinesThatShareARow() {
        List<TextLine> lines = List.of(
                new TextLine("Example Supplies (Pty) Ltd", 1, 0.96, 164, 231, 32),
                new TextLine("Invoice Number: INV-9", 1, 0.94, 997, 241, 25),
                new TextLine("Total Due: R 50.00", 1, 0.9, 1044, 925, 28));
        List<RuleBasedExtractionEngine.Row> rows = RuleBasedExtractionEngine.buildRows(lines);
        assertEquals(2, rows.size());
        Map<String, Object> d = engine.extract(new ExtractionInput(lines), BuiltInSchemas.INVOICE).data();
        assertEquals("INV-9", d.get("invoice_number"));
        assertEquals("Example Supplies (Pty) Ltd", d.get("supplier_name"));
        assertEquals(new BigDecimal("50.00"), d.get("total_amount"));
    }

    @Test
    void longestLabelWins() {
        // "VAT Number" must not be read as the VAT amount; "Sub Total" must not be read as the total.
        Map<String, Object> d = engine.extract(ExtractionInput.ofText("VAT Number: 4999999999\nSub Total: 100.00\nVAT: 15.00\nTotal: 115.00"),
                BuiltInSchemas.INVOICE).data();
        assertEquals("4999999999", d.get("supplier_vat_number"));
        assertEquals(new BigDecimal("15.00"), d.get("tax_amount"));
        assertEquals(new BigDecimal("100.00"), d.get("subtotal"));
        assertEquals(new BigDecimal("115.00"), d.get("total_amount"));
    }
}
