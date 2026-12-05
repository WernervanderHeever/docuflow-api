package com.docuflow.validation;

import com.docuflow.schema.BuiltInSchemas;
import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.SchemaParser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ValidationEngineTest {

    private final ValidationEngine engine = new ValidationEngine();

    private static Map<String, Object> validInvoice() {
        Map<String, Object> d = new HashMap<>();
        d.put("invoice_number", "INV-1");
        d.put("invoice_date", "2026-12-01");
        d.put("due_date", "2026-12-31");
        d.put("subtotal", new BigDecimal("100.00"));
        d.put("tax_amount", new BigDecimal("15.00"));
        d.put("total_amount", new BigDecimal("115.00"));
        d.put("currency", "ZAR");
        d.put("line_items", List.of(Map.of("description", "A", "amount", new BigDecimal("60.00")),
                Map.of("description", "B", "amount", new BigDecimal("40.00"))));
        return d;
    }

    @Test
    void validInvoicePasses() {
        ValidationResult r = engine.validate(validInvoice(), BuiltInSchemas.INVOICE);
        assertTrue(r.valid(), r.errors().toString());
        assertTrue(r.skippedRules().isEmpty(), r.skippedRules().toString());
        assertFalse(r.checksPerformed().contains(IssueCategory.EXTERNAL));
    }

    @Test
    void detectsArithmeticMismatch() {
        Map<String, Object> d = validInvoice();
        d.put("total_amount", new BigDecimal("125.00"));
        ValidationResult r = engine.validate(d, BuiltInSchemas.INVOICE);
        assertFalse(r.valid());
        ValidationIssue issue = r.errors().get(0);
        assertEquals("ARITHMETIC_MISMATCH", issue.code());
        assertEquals("total_amount", issue.field());
        assertEquals(IssueCategory.MATHEMATICAL, issue.category());
        assertNotNull(issue.suggestion());
    }

    @Test
    void detectsLineItemMismatchAndDateOrder() {
        Map<String, Object> d = validInvoice();
        d.put("line_items", List.of(Map.of("description", "A", "amount", new BigDecimal("60.00"))));
        d.put("due_date", "2026-11-01");
        ValidationResult r = engine.validate(d, BuiltInSchemas.INVOICE);
        assertTrue(r.errors().stream().anyMatch(i -> i.code().equals("LINE_ITEMS_MISMATCH")));
        assertTrue(r.errors().stream().anyMatch(i -> i.code().equals("DATE_ORDER_VIOLATION") && i.category() == IssueCategory.CONSISTENCY));
    }

    @Test
    void missingRequiredFieldsAndSkippedRules() {
        Map<String, Object> d = validInvoice();
        d.remove("total_amount");
        ValidationResult r = engine.validate(d, BuiltInSchemas.INVOICE);
        assertTrue(r.errors().stream().anyMatch(i -> i.code().equals("MISSING_REQUIRED_FIELD") && i.field().equals("total_amount")));
        assertTrue(r.skippedRules().stream().anyMatch(s -> s.contains("total_amount")));
    }

    @Test
    void validatesTypesFromJacksonDecodedJson() {
        ExtractionSchema s = new SchemaParser().parse(Map.of(
                "count", "integer", "price", Map.of("type", "decimal", "minimum", 0), "flag", "boolean",
                "when", "date", "currency", "currency"));
        ValidationResult ok = engine.validate(Map.of("count", 3, "price", 9.99, "flag", true, "when", "2026-01-31", "currency", "USD"), s);
        assertTrue(ok.valid(), ok.errors().toString());
        ValidationResult bad = engine.validate(Map.of("count", 3.5, "price", -1, "flag", "yes", "when", "31/01/2026", "currency", "XXZ"), s);
        assertEquals(5, bad.errors().size(), bad.errors().toString());
    }

    @Test
    void formatChecks() {
        ExtractionSchema s = new SchemaParser().parse(Map.of(
                "id_number", Map.of("type", "string", "format", "za_id_number"),
                "email", Map.of("type", "string", "format", "email"),
                "iban", Map.of("type", "string", "format", "iban"),
                "vat", Map.of("type", "string", "format", "za_vat_number")));
        assertTrue(engine.validate(Map.of("id_number", "8001015009087", "email", "a@b.co",
                "iban", "GB82 WEST 1234 5698 7654 32", "vat", "4123456789"), s).valid());
        ValidationResult bad = engine.validate(Map.of("id_number", "8001015009086", "email", "nope",
                "iban", "GB82WEST12345698765433", "vat", "123"), s);
        assertEquals(4, bad.errors().size(), bad.errors().toString());
    }

    @Test
    void validatesNestedArrayItems() {
        ExtractionSchema s = new SchemaParser().parse(Map.of("items", Map.of("type", "array",
                "items", Map.of("type", "object", "properties", Map.of("qty", Map.of("type", "integer", "required", true))))));
        ValidationResult r = engine.validate(Map.of("items", List.of(Map.of("qty", 1), Map.of())), s);
        assertEquals("items[1].qty", r.errors().get(0).field());
    }
}
