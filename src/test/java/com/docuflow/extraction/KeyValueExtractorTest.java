package com.docuflow.extraction;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KeyValueExtractorTest {

    @Test
    void collectsLabelValuePairsAsSnakeCaseKeys() {
        Map<String, String> kv = new KeyValueExtractor().extract(ExtractionInput.ofText("""
                Policy Number: POL-12   Claim Date: 2026-11-03
                VAT (15%): R 1,630.43
                No colon here
                """));
        assertEquals("POL-12", kv.get("policy_number"));
        assertEquals("2026-11-03", kv.get("claim_date"));
        assertEquals("R 1,630.43", kv.get("vat_15"));
        assertEquals(3, kv.size(), kv.toString());
    }
}
