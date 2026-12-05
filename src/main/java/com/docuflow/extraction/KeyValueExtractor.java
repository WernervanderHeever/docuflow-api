package com.docuflow.extraction;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Schema-less fallback: collects "Label: value" pairs so that an unknown document
 * still yields useful structure. Keys are snake_cased labels. Framework-free.
 */
public final class KeyValueExtractor {

    private static final Pattern PAIR = Pattern.compile("(?<![\\p{L}\\p{N}])(\\p{L}[\\p{L}\\p{N} /#().%'-]{1,40}?)\\s*:\\s*(.+?)(?=\\s{3,}\\p{L}[\\p{L}\\p{N} /#().%'-]{1,40}?\\s*:|$)");
    private static final int MAX_PAIRS = 200;

    public Map<String, String> extract(ExtractionInput input) {
        Map<String, String> out = new LinkedHashMap<>();
        for (TextLine line : input.lines()) {
            Matcher m = PAIR.matcher(line.text());
            while (m.find() && out.size() < MAX_PAIRS) {
                String key = m.group(1).strip().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "_").replaceAll("^_|_$", "");
                String value = m.group(2).strip();
                if (!key.isEmpty() && !value.isEmpty() && value.length() <= 200) out.putIfAbsent(key, value);
            }
        }
        return out;
    }
}
