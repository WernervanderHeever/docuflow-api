package com.docuflow.extraction;

import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.FieldDefinition;
import com.docuflow.schema.FieldType;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, explainable extraction. Framework-free.
 *
 * <ol>
 *   <li><b>Rows.</b> OCR lines that sit side by side on the page are merged into visual rows.</li>
 *   <li><b>Labels.</b> Each field's labels (its aliases plus its humanised name) are matched in every
 *       row. Where labels overlap ("Total Due" vs "Total", "VAT Number" vs "VAT") the longest wins,
 *       so each piece of text belongs to the most specific field.</li>
 *   <li><b>Values.</b> The text after a label, up to the next label in the row, is parsed by type.
 *       If the label ends its row, the next row is tried (value-below-label layouts).</li>
 *   <li><b>Tables.</b> Array-of-object fields are read from a table whose header row names at least
 *       two of the item properties.</li>
 *   <li><b>Fallbacks.</b> Low-confidence heuristics fill some common unlabelled fields
 *       (supplier name, total, currency, document date).</li>
 * </ol>
 * Every value comes with evidence: the source text, method and a 0..1 confidence.
 */
public final class RuleBasedExtractionEngine implements ExtractionEngine {

    private static final int MAX_STRING_LENGTH = 200;
    private static final int MAX_TABLE_ROWS = 500;
    private static final Pattern COMPANY = Pattern.compile(
            "^(.*?\\b(?:\\(?Pty\\)?\\s*Ltd|Ltd|Limited|LLC|L\\.L\\.C\\.|Inc|GmbH|CC|BV|B\\.V\\.|PLC|Corp|Corporation|SA|SARL|AG|LLP)\\b\\.?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DOC_TITLE = Pattern.compile(
            "^(tax\\s+)?(invoice|receipt|statement|bank statement|credit note|quotation|quote|purchase order)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERIC_TOKEN = Pattern.compile("^[-(]?(?:R|\\$|€|£)?\\d[\\d,.'’]*\\)?$");

    @Override
    public String name() {
        return "rule-based-v1";
    }

    @Override
    public ExtractionResult extract(ExtractionInput input, ExtractionSchema schema) {
        List<Row> rows = buildRows(input.lines());
        List<FieldEvidence> evidence = new ArrayList<>();
        Map<String, Object> data = extractFields(rows, schema.fields(), "", "", evidence);
        return new ExtractionResult(data, evidence);
    }

    // ------------------------------------------------------------------ rows

    record Row(String text, int page, double confidence) {}

    /** Merges OCR lines whose vertical centres align into one row, left to right. */
    static List<Row> buildRows(List<TextLine> lines) {
        List<Row> rows = new ArrayList<>();
        List<TextLine> group = new ArrayList<>();
        for (TextLine line : lines) {
            if (line.text() == null || line.text().isBlank()) continue;
            if (!group.isEmpty() && !sameRow(group.get(0), line)) {
                rows.add(merge(group));
                group.clear();
            }
            group.add(line);
        }
        if (!group.isEmpty()) rows.add(merge(group));
        return rows;
    }

    private static boolean sameRow(TextLine a, TextLine b) {
        if (a.page() != b.page() || a.y() == null || b.y() == null || a.height() == null || b.height() == null) return false;
        double ca = a.y() + a.height() / 2.0, cb = b.y() + b.height() / 2.0;
        return Math.abs(ca - cb) < 0.6 * Math.min(a.height(), b.height());
    }

    private static Row merge(List<TextLine> group) {
        List<TextLine> sorted = new ArrayList<>(group);
        sorted.sort(Comparator.comparing(l -> l.x() == null ? 0 : l.x()));
        StringBuilder sb = new StringBuilder();
        double conf = 0;
        for (TextLine l : sorted) {
            if (!sb.isEmpty()) sb.append("   ");
            sb.append(l.text().strip());
            conf += l.confidence();
        }
        return new Row(sb.toString(), sorted.get(0).page(), conf / sorted.size());
    }

    // ---------------------------------------------------------------- labels

    record Label(FieldDefinition field, String text, Pattern pattern) {}

    record Hit(Label label, int start, int end) {
        int length() { return end - start; }
    }

    static List<Label> labelsFor(FieldDefinition f, String parentLabel) {
        LinkedHashSet<String> texts = new LinkedHashSet<>();
        f.aliases().forEach(a -> texts.add(a.toLowerCase(Locale.ROOT).trim()));
        String human = humanise(f.name());
        if (!parentLabel.isEmpty()) texts.add(parentLabel + " " + human);
        texts.add(human);
        List<Label> out = new ArrayList<>();
        for (String t : texts) {
            if (t.isBlank()) continue;
            String[] words = t.split("\\s+");
            StringBuilder re = new StringBuilder("(?<![\\p{L}\\p{N}])");
            for (int i = 0; i < words.length; i++) {
                if (i > 0) re.append("[\\s._/-]*");
                re.append(Pattern.quote(words[i]));
            }
            re.append("(?![\\p{L}\\p{N}])");
            out.add(new Label(f, t, Pattern.compile(re.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)));
        }
        return out;
    }

    static String humanise(String name) {
        return name.replaceAll("([a-z])([A-Z])", "$1 $2").replace('_', ' ').toLowerCase(Locale.ROOT).trim();
    }

    /** Non-overlapping label hits in a row, preferring the longest (most specific) match. */
    static List<Hit> hits(String text, List<Label> labels) {
        List<Hit> all = new ArrayList<>();
        for (Label l : labels) {
            Matcher m = l.pattern().matcher(text);
            while (m.find()) all.add(new Hit(l, m.start(), m.end()));
        }
        all.sort(Comparator.comparingInt(Hit::length).reversed().thenComparingInt(Hit::start));
        List<Hit> kept = new ArrayList<>();
        for (Hit h : all) {
            if (kept.stream().noneMatch(k -> h.start() < k.end() && k.start() < h.end())) kept.add(h);
        }
        kept.sort(Comparator.comparingInt(Hit::start));
        return kept;
    }

    // ---------------------------------------------------------------- fields

    record Candidate(Object value, double confidence, double score, String source, int page, String method) {}

    private Map<String, Object> extractFields(List<Row> rows, List<FieldDefinition> fields, String pathPrefix,
                                              String parentLabel, List<FieldEvidence> evidence) {
        List<Label> labels = new ArrayList<>();
        for (FieldDefinition f : fields) {
            if (f.type().isScalar()) labels.addAll(labelsFor(f, parentLabel));
        }
        Map<String, Candidate> best = new HashMap<>();
        List<List<Hit>> rowHits = new ArrayList<>();
        for (Row row : rows) rowHits.add(hits(row.text(), labels));

        for (int r = 0; r < rows.size(); r++) {
            Row row = rows.get(r);
            List<Hit> hs = rowHits.get(r);
            for (int i = 0; i < hs.size(); i++) {
                Hit h = hs.get(i);
                int segEnd = i + 1 < hs.size() ? hs.get(i + 1).start() : row.text().length();
                String rawSegment = row.text().substring(h.end(), segEnd);
                String segment = rawSegment.replaceFirst("^[\\s:#.=–-]+", "").strip();
                boolean separator = rawSegment.stripLeading().startsWith(":") || rawSegment.stripLeading().startsWith("#")
                        || rawSegment.stripLeading().startsWith("=");
                boolean shortLabel = h.label().text().replace(" ", "").length() <= 4;
                if (shortLabel && !separator && h.start() > 0 && !rawSegment.substring(0, Math.min(12, rawSegment.length())).contains(":")) {
                    continue; // short labels ("vat", "date", "from") need a colon nearby to count
                }
                FieldDefinition f = h.label().field();
                Optional<Candidate> c = Optional.empty();
                if (!segment.isEmpty()) {
                    c = parseValue(f, segment).map(p -> new Candidate(p.value(), round(row.confidence() * p.certainty() * (separator ? 0.95 : 0.85)),
                            h.length() + (separator ? 15 : 0) + (h.start() == 0 ? 3 : 0), row.text(), row.page(), "label"));
                }
                if (c.isEmpty() && segEnd == row.text().length() && r + 1 < rows.size()) {
                    // Value on the line below the label.
                    Row next = rows.get(r + 1);
                    List<Hit> nextHits = rowHits.get(r + 1);
                    String below = nextHits.isEmpty() ? next.text() : next.text().substring(0, nextHits.get(0).start());
                    if (!below.isBlank()) {
                        c = parseValue(f, below.strip()).map(p -> new Candidate(p.value(), round(next.confidence() * p.certainty() * 0.75),
                                h.length() + (separator ? 10 : 0) - 5, row.text() + " / " + next.text(), next.page(), "label_below"));
                    }
                }
                c.ifPresent(x -> best.merge(f.name(), x, (a, b) -> b.score() > a.score() ? b : a));
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        for (FieldDefinition f : fields) {
            String path = pathPrefix.isEmpty() ? f.name() : pathPrefix + "." + f.name();
            switch (f.type()) {
                case OBJECT -> data.put(f.name(), extractFields(rows, f.properties(), path,
                        (parentLabel.isEmpty() ? "" : parentLabel + " ") + humanise(f.name()), evidence));
                case ARRAY -> data.put(f.name(), extractTable(rows, f, path, evidence));
                default -> {
                    Candidate c = best.get(f.name());
                    if (c == null) c = fallback(f, rows, data).orElse(null);
                    data.put(f.name(), c == null ? null : c.value());
                    if (c != null) {
                        evidence.add(new FieldEvidence(path, c.confidence(), c.method(),
                                abbreviate(c.source()), c.page()));
                    }
                }
            }
        }
        return data;
    }

    private static Optional<ValueParsers.Parsed<?>> parseValue(FieldDefinition f, String segment) {
        String s = segment.length() > 300 ? segment.substring(0, 300) : segment;
        return switch (f.type()) {
            case STRING -> parseString(f, s);
            case DATE -> ValueParsers.parseDate(s).map(p -> p);
            case DECIMAL -> ValueParsers.parseAmount(s).map(p -> p);
            case INTEGER -> ValueParsers.parseInteger(s).map(p -> p);
            case CURRENCY -> ValueParsers.parseCurrency(s).map(p -> p);
            case BOOLEAN -> ValueParsers.parseBoolean(s).map(p -> p);
            default -> Optional.empty();
        };
    }

    private static Optional<ValueParsers.Parsed<?>> parseString(FieldDefinition f, String segment) {
        if (f.pattern() != null) {
            // Patterns are customer-supplied; inputs are capped at 300 chars to bound regex cost.
            Matcher m = Pattern.compile(f.pattern()).matcher(segment);
            return m.find() ? Optional.of(new ValueParsers.Parsed<>(m.group(), 1.0, m.start(), m.end())) : Optional.empty();
        }
        // Multiple spaces mark a column gap in merged OCR rows: the value ends there.
        String v = segment.split(" {3,}")[0].strip();
        if (v.isEmpty() || v.length() > MAX_STRING_LENGTH) return Optional.empty();
        return Optional.of(new ValueParsers.Parsed<>(v, 1.0, 0, v.length()));
    }

    // -------------------------------------------------------------- fallbacks

    private Optional<Candidate> fallback(FieldDefinition f, List<Row> rows, Map<String, Object> soFar) {
        String n = f.name().toLowerCase(Locale.ROOT);
        String all = String.join("\n", rows.stream().map(Row::text).toList());
        if (f.type() == FieldType.CURRENCY) {
            return ValueParsers.parseCurrency(all).map(p -> new Candidate(p.value(), round(0.7 * p.certainty()), -1, "currency found in document text", 0, "heuristic"));
        }
        if (f.type() == FieldType.STRING && n.matches(".*(supplier|vendor|merchant|company|issuer|seller).*")) {
            for (int i = 0; i < Math.min(15, rows.size()); i++) {
                String prefix = rows.get(i).text().split(" {3,}")[0].strip();
                Matcher m = COMPANY.matcher(prefix);
                if (m.find() && !DOC_TITLE.matcher(prefix).matches()) {
                    return Optional.of(new Candidate(m.group(1).strip(), 0.6, -1, rows.get(i).text(), rows.get(i).page(), "heuristic"));
                }
            }
            for (int i = 0; i < Math.min(5, rows.size()); i++) {
                String prefix = rows.get(i).text().split(" {3,}")[0].strip();
                if (prefix.length() >= 3 && prefix.chars().anyMatch(Character::isLetter) && !prefix.contains(":")
                        && !DOC_TITLE.matcher(prefix).matches()) {
                    return Optional.of(new Candidate(prefix, 0.35, -1, rows.get(i).text(), rows.get(i).page(), "heuristic"));
                }
            }
        }
        if ((f.type() == FieldType.DECIMAL) && n.matches("(total|total_amount|amount_due|grand_total|total_due)")) {
            BigDecimal max = null;
            Row source = null;
            for (Row r : rows) {
                for (ValueParsers.Parsed<BigDecimal> p : ValueParsers.findNumbers(r.text())) {
                    if (p.value().scale() > 0 && (max == null || p.value().compareTo(max) > 0)) {
                        max = p.value();
                        source = r;
                    }
                }
            }
            if (max != null) return Optional.of(new Candidate(max, 0.4, -1, "largest amount: " + source.text(), source.page(), "heuristic"));
        }
        if (f.type() == FieldType.DATE && soFar.values().stream().noneMatch(v -> v instanceof String s && s.matches("\\d{4}-\\d{2}-\\d{2}"))
                && n.matches(".*(invoice_date|transaction_date|document_date|issue_date|^date$).*")) {
            for (Row r : rows) {
                Optional<ValueParsers.Parsed<String>> d = ValueParsers.parseDate(r.text());
                if (d.isPresent()) return Optional.of(new Candidate(d.get().value(), 0.35, -1, r.text(), r.page(), "heuristic"));
            }
        }
        return Optional.empty();
    }

    // ----------------------------------------------------------------- tables

    /**
     * Reads an array of objects from a table. The header row must name at least two item
     * properties; numeric columns are read from the right of each row, and the leading text
     * becomes the text column. Stops at the first row that holds a top-level total label
     * (Subtotal/Total/VAT) or a blank-ish row after data.
     */
    private List<Object> extractTable(List<Row> rows, FieldDefinition arrayField, String path, List<FieldEvidence> evidence) {
        List<Object> items = new ArrayList<>();
        FieldDefinition item = arrayField.items();
        if (item == null || item.type() != FieldType.OBJECT || item.properties().isEmpty()) return items;

        List<Label> headerLabels = new ArrayList<>();
        for (FieldDefinition p : item.properties()) headerLabels.addAll(labelsFor(p, ""));

        int headerRow = -1;
        List<FieldDefinition> columns = List.of();
        for (int r = 0; r < rows.size(); r++) {
            List<Hit> hs = hits(rows.get(r).text(), headerLabels);
            LinkedHashMap<String, FieldDefinition> distinct = new LinkedHashMap<>();
            hs.forEach(h -> distinct.putIfAbsent(h.label().field().name(), h.label().field()));
            if (distinct.size() >= 2 && hs.size() <= distinct.size() + 1) {
                headerRow = r;
                columns = new ArrayList<>(distinct.values());
                break;
            }
        }
        if (headerRow < 0) return items;

        List<FieldDefinition> numericCols = columns.stream()
                .filter(c -> c.type() == FieldType.DECIMAL || c.type() == FieldType.INTEGER).toList();
        Optional<FieldDefinition> textCol = columns.stream().filter(c -> c.type() == FieldType.STRING).findFirst();
        Pattern stop = Pattern.compile("(?i)(?<![\\p{L}])(sub[\\s-]*total|total|vat|tax|amount due|balance|carried forward)(?![\\p{L}])");

        for (int r = headerRow + 1; r < rows.size() && items.size() < MAX_TABLE_ROWS; r++) {
            Row row = rows.get(r);
            if (stop.matcher(row.text()).find() && !hasLeadingText(row.text(), numericCols.size())) break;
            String[] tokens = row.text().strip().split("\\s+");
            List<BigDecimal> trailing = new ArrayList<>();
            int i = tokens.length - 1;
            while (i >= 0 && trailing.size() < numericCols.size()) {
                String t = tokens[i];
                if (NUMERIC_TOKEN.matcher(t).matches()) {
                    Optional<BigDecimal> v = ValueParsers.parseNumberToken(t);
                    if (v.isEmpty()) break;
                    trailing.add(0, v.get());
                    i--;
                } else if ((t.equals("R") || t.equals("$") || t.equals("€") || t.equals("£")
                        || ValueParsers.COMMON_CURRENCIES.contains(t)) && i < tokens.length - 1) {
                    i--; // currency marker before an amount
                } else {
                    break;
                }
            }
            String text = String.join(" ", Arrays.copyOfRange(tokens, 0, i + 1)).strip();
            if (trailing.size() < numericCols.size() || (textCol.isPresent() && text.isEmpty())) {
                if (items.isEmpty()) continue; // tolerate noise between header and first item
                break;
            }
            Map<String, Object> obj = new LinkedHashMap<>();
            int idx = items.size();
            for (FieldDefinition p : item.properties()) obj.put(p.name(), null);
            textCol.ifPresent(c -> obj.put(c.name(), text));
            for (int k = 0; k < numericCols.size(); k++) {
                FieldDefinition c = numericCols.get(k);
                BigDecimal v = trailing.get(k);
                obj.put(c.name(), c.type() == FieldType.INTEGER ? (Object) v.longValue() : v);
            }
            items.add(obj);
            evidence.add(new FieldEvidence(path + "[" + idx + "]", round(row.confidence() * 0.8), "table", abbreviate(row.text()), row.page()));
        }
        return items;
    }

    private static boolean hasLeadingText(String text, int numericCount) {
        // A product named "Tax consulting" is still a line item if it ends with the full set of numbers.
        String[] tokens = text.strip().split("\\s+");
        int numeric = 0;
        for (int i = tokens.length - 1; i >= 0 && NUMERIC_TOKEN.matcher(tokens[i]).matches(); i--) numeric++;
        return numericCount > 1 && numeric >= numericCount && tokens.length > numeric;
    }

    private static String abbreviate(String s) {
        return s.length() > 160 ? s.substring(0, 160) + "..." : s;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
