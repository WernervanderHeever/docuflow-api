package com.docuflow.schema;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SchemaParserTest {

    private final SchemaParser parser = new SchemaParser();

    @Test
    void parsesShorthandSchema() {
        ExtractionSchema s = parser.parse(Map.of("invoice_number", "string", "total_amount", "decimal", "invoice_date", "date"));
        assertEquals(3, s.fields().size());
        assertEquals(FieldType.DECIMAL, s.field("total_amount").orElseThrow().type());
        assertEquals(FieldType.DATE, s.field("invoice_date").orElseThrow().type());
    }

    @Test
    void parsesFullFormWithNestingAndRules() {
        ExtractionSchema s = parser.parse(Map.of(
                "fields", List.of(
                        Map.of("name", "invoice_number", "type", "string", "required", true, "aliases", List.of("Inv No")),
                        Map.of("name", "subtotal", "type", "decimal"),
                        Map.of("name", "vat", "type", "decimal"),
                        Map.of("name", "total", "type", "decimal", "minimum", 0),
                        Map.of("name", "supplier", "type", "object", "properties", Map.of("name", "string", "vat_number", "string")),
                        Map.of("name", "items", "type", "array", "items", Map.of("type", "object",
                                "properties", Map.of("description", "string", "amount", "decimal")))),
                "rules", List.of(Map.of("type", "sum", "fields", List.of("subtotal", "vat"), "equals", "total"),
                        Map.of("type", "items_sum", "items", "items", "item_field", "amount", "equals", "subtotal"))));
        FieldDefinition invoiceNumber = s.field("invoice_number").orElseThrow();
        assertTrue(invoiceNumber.required());
        assertEquals(List.of("Inv No"), invoiceNumber.aliases());
        assertEquals(2, s.field("supplier").orElseThrow().properties().size());
        assertEquals(FieldType.OBJECT, s.field("items").orElseThrow().items().type());
        assertEquals(2, s.rules().size());
    }

    @Test
    void reportsEveryProblemAtOnce() {
        SchemaDefinitionException e = assertThrows(SchemaDefinitionException.class, () -> parser.parse(Map.of(
                "fields", List.of(
                        Map.of("name", "a", "type", "strng"),
                        Map.of("name", "b", "type", "string", "requried", true),
                        Map.of("name", "c", "type", "string", "pattern", "(unclosed"),
                        Map.of("name", "9bad", "type", "string")))));
        assertEquals(4, e.problems().size(), e.problems().toString());
    }

    @Test
    void rejectsRulesThatReferenceMissingOrWrongTypedFields() {
        SchemaDefinitionException e = assertThrows(SchemaDefinitionException.class, () -> parser.parse(Map.of(
                "fields", List.of(Map.of("name", "total", "type", "decimal"), Map.of("name", "ref", "type", "string")),
                "rules", List.of(Map.of("type", "sum", "fields", List.of("ref", "nope"), "equals", "total")))));
        assertTrue(e.problems().stream().anyMatch(p -> p.contains("'nope'")), e.problems().toString());
        assertTrue(e.problems().stream().anyMatch(p -> p.contains("'ref'")), e.problems().toString());
    }

    @Test
    void rejectsObjectWithoutPropertiesAndArrayWithoutItems() {
        assertThrows(SchemaDefinitionException.class, () -> parser.parse(Map.of("x", "object")));
        assertThrows(SchemaDefinitionException.class, () -> parser.parse(Map.of("x", Map.of("type", "array"))));
        assertThrows(SchemaDefinitionException.class, () -> parser.parse(Map.of()));
        assertThrows(SchemaDefinitionException.class, () -> parser.parse("not an object"));
    }

    @Test
    void serializerRoundTripsBuiltInSchema() {
        Map<String, Object> canonical = new SchemaSerializer().toMap(BuiltInSchemas.INVOICE);
        ExtractionSchema reparsed = parser.parse(canonical);
        assertEquals(BuiltInSchemas.INVOICE, reparsed);
    }
}
