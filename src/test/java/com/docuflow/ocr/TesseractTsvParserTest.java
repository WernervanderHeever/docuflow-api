package com.docuflow.ocr;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TesseractTsvParserTest {

    private static final String TSV = String.join("\n",
            "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext",
            "1\t1\t0\t0\t0\t0\t0\t0\t1680\t2359\t-1\t",
            "4\t1\t1\t1\t1\t0\t163\t128\t351\t45\t-1\t",
            "5\t1\t1\t1\t1\t1\t163\t128\t120\t45\t96.5\tTAX",
            "5\t1\t1\t1\t1\t2\t300\t128\t214\t45\t95.5\tINVOICE",
            "5\t1\t2\t1\t1\t1\t997\t241\t150\t25\t90\tTotal:",
            "5\t1\t2\t1\t1\t2\t1160\t241\t100\t25\t80\t50.00",
            "5\t2\t1\t1\t1\t1\t10\t10\t50\t20\t70\tPage2");

    @Test
    void groupsWordsIntoLinesWithBoxesAndConfidence() {
        List<OcrPage> pages = new TesseractTsvParser().parse(TSV, 1);
        assertEquals(2, pages.size());
        OcrPage p1 = pages.get(0);
        assertEquals(2, p1.lines().size());
        OcrLine title = p1.lines().get(0);
        assertEquals("TAX INVOICE", title.text());
        assertEquals(0.96, title.confidence(), 0.001);
        assertEquals(new BoundingBox(163, 128, 351, 45), title.bbox());
        assertEquals("Total: 50.00", p1.lines().get(1).text());
        assertEquals(TextSource.OCR, p1.source());
        assertEquals(2, pages.get(1).pageNumber());
    }

    @Test
    void emptyOutputGivesAnEmptyPage() {
        List<OcrPage> pages = new TesseractTsvParser().parse("level\tpage_num\n", 3);
        assertEquals(1, pages.size());
        assertEquals(3, pages.get(0).pageNumber());
        assertTrue(pages.get(0).lines().isEmpty());
    }

    @Test
    void rejectsUnsafeLanguageCodes() {
        assertTrue(TesseractCliOcrEngine.isValidLanguage("eng"));
        assertTrue(TesseractCliOcrEngine.isValidLanguage("eng+afr"));
        assertFalse(TesseractCliOcrEngine.isValidLanguage("eng; rm -rf /"));
        assertFalse(TesseractCliOcrEngine.isValidLanguage("../../etc"));
        assertFalse(TesseractCliOcrEngine.isValidLanguage(null));
    }
}
