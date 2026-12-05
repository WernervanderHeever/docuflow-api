package com.docuflow.ocr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Parses Tesseract's TSV output (level, page_num, block_num, par_num, line_num,
 * word_num, left, top, width, height, conf, text) into lines with bounding boxes
 * and confidences. Framework-free.
 */
public final class TesseractTsvParser {

    private static final int WORD_LEVEL = 5;

    public List<OcrPage> parse(String tsv, int firstPageNumber) {
        // page -> (block/par/line key -> words), both kept in reading order
        Map<Integer, Map<String, List<Word>>> pages = new TreeMap<>();
        String[] rows = tsv.split("\\R");
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i];
            if (i == 0 && row.startsWith("level")) continue;
            String[] c = row.split("\t", -1);
            if (c.length < 12) continue;
            int level;
            try {
                level = Integer.parseInt(c[0].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            if (level != WORD_LEVEL) continue;
            String text = c[11].trim();
            double conf = parseDouble(c[10]);
            if (text.isEmpty() || conf < 0) continue;
            int page = parseInt(c[1]);
            String lineKey = c[2] + "/" + c[3] + "/" + c[4];
            BoundingBox box = new BoundingBox(parseInt(c[6]), parseInt(c[7]), parseInt(c[8]), parseInt(c[9]));
            pages.computeIfAbsent(page, p -> new LinkedHashMap<>())
                 .computeIfAbsent(lineKey, k -> new ArrayList<>())
                 .add(new Word(text, conf / 100.0, box));
        }

        List<OcrPage> result = new ArrayList<>();
        if (pages.isEmpty()) {
            result.add(new OcrPage(firstPageNumber, TextSource.OCR, 0, List.of()));
            return result;
        }
        for (Map.Entry<Integer, Map<String, List<Word>>> page : pages.entrySet()) {
            List<OcrLine> lines = new ArrayList<>();
            double confSum = 0;
            int wordCount = 0;
            for (List<Word> words : page.getValue().values()) {
                StringBuilder sb = new StringBuilder();
                BoundingBox box = null;
                double lineConf = 0;
                for (Word w : words) {
                    if (!sb.isEmpty()) sb.append(' ');
                    sb.append(w.text());
                    box = box == null ? w.box() : box.union(w.box());
                    lineConf += w.confidence();
                    confSum += w.confidence();
                    wordCount++;
                }
                lines.add(new OcrLine(sb.toString(), round(lineConf / words.size()), box));
            }
            // Lines in Tesseract's block order can interleave columns; sort top-to-bottom, then left-to-right.
            lines.sort((a, b) -> {
                int dy = a.bbox().y() - b.bbox().y();
                int tolerance = Math.max(4, Math.min(a.bbox().height(), b.bbox().height()) / 2);
                if (Math.abs(dy) > tolerance) return Integer.compare(a.bbox().y(), b.bbox().y());
                return Integer.compare(a.bbox().x(), b.bbox().x());
            });
            int pageNumber = firstPageNumber + page.getKey() - 1;
            result.add(new OcrPage(pageNumber, TextSource.OCR, wordCount == 0 ? 0 : round(confSum / wordCount), lines));
        }
        return result;
    }

    private record Word(String text, double confidence, BoundingBox box) {}

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
