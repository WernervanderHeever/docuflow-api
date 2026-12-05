package com.docuflow.extraction;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DocumentClassifierTest {

    private final DocumentClassifier classifier = new DocumentClassifier();

    @Test
    void classifiesInvoice() {
        Classification c = classifier.classify(RuleBasedExtractionEngineTest.INVOICE_TEXT);
        assertEquals("invoice", c.documentType());
        assertTrue(c.confidence() > 0.6);
    }

    @Test
    void classifiesBankStatement() {
        Classification c = classifier.classify("""
                FNB Bank Statement
                Account Number: 62123456789
                Opening Balance 1,000.00
                Date Transaction Debit Credit Balance
                Closing Balance 2,500.00""");
        assertEquals("bank_statement", c.documentType());
    }

    @Test
    void detectsPassportMrz() {
        Classification c = classifier.classify("P<ZAFDOE<<JANE<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<\nA123456780ZAF9001014F3001012<<<<<<<<<<<<<<00");
        assertEquals("identity_document", c.documentType());
    }

    @Test
    void unknownWhenNothingMatches() {
        Classification c = classifier.classify("The quick brown fox jumps over the lazy dog.");
        assertEquals(Classification.UNKNOWN, c.documentType());
        assertEquals(0.0, c.confidence());
    }
}
