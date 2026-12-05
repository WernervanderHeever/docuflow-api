package com.docuflow.extraction;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parsers that pull typed values out of noisy document text. Framework-free.
 *
 * <p>Dates default to day-first (DD/MM/YYYY) unless that is impossible, which
 * suits ZA, EU and most international documents; month-first is used when the
 * day-first reading is invalid (e.g. 12/31/2026).
 */
public final class ValueParsers {

    private ValueParsers() {}

    /** A parsed value and how certain the parse was (1.0 = unambiguous). */
    public record Parsed<T>(T value, double certainty, int start, int end) {}

    // ---------------------------------------------------------------- numbers

    private static final Pattern NUMBER = Pattern.compile(
            "(?<![\\p{L}\\d.,])(-|\\()?\\s?(?:R|\\$|€|£|¥|₦|₹)?\\s?(\\d{1,3}(?:[,.'’]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,4})?)(\\))?(?![\\d\\p{L}])");
    private static final Pattern SPACE_GROUPED = Pattern.compile(
            "^\\s*(?:[A-Z]{3}|R|\\$|€|£)?\\s*(-)?(\\d{1,3}(?: \\d{3})+(?:[.,]\\d{1,2})?)\\s*(?:[A-Z]{3})?\\s*$");

    /** Normalises one numeric token: "12,500.00", "12.500,00", "1'234.50", "(45.00)", "R1 250,00". */
    public static Optional<BigDecimal> parseNumberToken(String raw) {
        if (raw == null) return Optional.empty();
        String s = raw.trim();
        boolean negative = s.startsWith("-") || (s.startsWith("(") && s.endsWith(")")) || s.endsWith("-")
                || s.toUpperCase(Locale.ROOT).endsWith("DR");
        s = s.replaceAll("(?i)(DR|CR)$", "").replaceAll("[^0-9.,'’ ]", "").trim();
        if (s.isEmpty() || !Character.isDigit(s.charAt(0)) || !Character.isDigit(s.charAt(s.length() - 1))) {
            return Optional.empty();
        }
        if (s.contains(" ")) {
            if (!s.matches("\\d{1,3}( \\d{3})+([.,]\\d{1,2})?")) return Optional.empty();
            s = s.replace(" ", "");
        }
        s = s.replace("'", "").replace("’", "");
        int lastDot = s.lastIndexOf('.'), lastComma = s.lastIndexOf(',');
        String normalised;
        if (lastDot >= 0 && lastComma >= 0) {
            normalised = lastDot > lastComma ? s.replace(",", "") : s.replace(".", "").replace(',', '.');
        } else if (lastComma >= 0) {
            int commas = s.length() - s.replace(",", "").length();
            int decimals = s.length() - lastComma - 1;
            normalised = commas == 1 && decimals != 3 ? s.replace(',', '.') : s.replace(",", "");
        } else if (lastDot >= 0) {
            int dots = s.length() - s.replace(".", "").length();
            normalised = dots > 1 ? s.replace(".", "") : s;
        } else {
            normalised = s;
        }
        try {
            BigDecimal v = new BigDecimal(normalised);
            return Optional.of(negative ? v.negate() : v);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** All numbers in the text, excluding percentages and parts of dates. */
    public static List<Parsed<BigDecimal>> findNumbers(String text) {
        List<Parsed<BigDecimal>> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            int end = m.end();
            String after = text.substring(end).stripLeading();
            if (after.startsWith("%")) continue;
            if (end < text.length() && (text.charAt(end) == '/' || text.charAt(end) == '-' && end + 1 < text.length()
                    && Character.isDigit(text.charAt(end + 1)))) continue; // date fragment
            if (m.start() > 0 && text.charAt(m.start() - 1) == '/') continue;
            String token = (m.group(1) != null ? m.group(1) : "") + m.group(2) + (m.group(3) != null ? m.group(3) : "");
            if ("(".equals(m.group(1)) && m.group(3) == null) token = m.group(2);
            parseNumberToken(token).ifPresent(v -> out.add(new Parsed<>(v, 1.0, m.start(), end)));
        }
        return out;
    }

    /** An amount in a label's value segment: the last non-percentage number ("VAT (15%): R 1,630.43" -> 1630.43). */
    public static Optional<Parsed<BigDecimal>> parseAmount(String segment) {
        Matcher sg = SPACE_GROUPED.matcher(segment);
        if (sg.matches()) {
            return parseNumberToken((sg.group(1) != null ? "-" : "") + sg.group(2))
                    .map(v -> new Parsed<>(v, 0.95, 0, segment.length()));
        }
        List<Parsed<BigDecimal>> nums = findNumbers(segment);
        return nums.isEmpty() ? Optional.empty() : Optional.of(nums.get(nums.size() - 1));
    }

    public static Optional<Parsed<Long>> parseInteger(String segment) {
        for (Parsed<BigDecimal> p : findNumbers(segment)) {
            try {
                return Optional.of(new Parsed<>(p.value().longValueExact(), 1.0, p.start(), p.end()));
            } catch (ArithmeticException ignored) {
                // not integral; keep looking
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------ dates

    private static final String MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|"
            + "sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?";
    private static final Pattern ISO = Pattern.compile("(?<!\\d)(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)");
    private static final Pattern NUMERIC = Pattern.compile("(?<!\\d)(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})(?!\\d)");
    private static final Pattern DAY_MONTH = Pattern.compile(
            "(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[\\s-]+(" + MONTHS + ")\\.?[\\s,-]+(\\d{4})(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MONTH_DAY = Pattern.compile(
            "(?<![\\p{L}])(" + MONTHS + ")\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})(?!\\d)", Pattern.CASE_INSENSITIVE);

    /** The earliest date in the text, as ISO-8601. */
    public static Optional<Parsed<String>> parseDate(String text) {
        List<Parsed<String>> found = findDates(text);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    public static List<Parsed<String>> findDates(String text) {
        List<Parsed<String>> out = new ArrayList<>();
        Matcher m = ISO.matcher(text);
        while (m.find()) date(m.group(1), m.group(2), m.group(3), 1.0, m, out);
        m = DAY_MONTH.matcher(text);
        while (m.find()) date(m.group(3), month(m.group(2)), m.group(1), 1.0, m, out);
        m = MONTH_DAY.matcher(text);
        while (m.find()) date(m.group(3), month(m.group(1)), m.group(2), 1.0, m, out);
        m = NUMERIC.matcher(text);
        while (m.find()) {
            if (overlaps(out, m.start(), m.end())) continue;
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
            String year = m.group(3).length() == 2 ? "20" + m.group(3) : m.group(3);
            if (a <= 12 && b > 12) {
                date(year, m.group(1), m.group(2), 0.9, m, out);                // must be MM/DD
            } else {
                date(year, m.group(2), m.group(1), a <= 12 && a != b ? 0.8 : 0.95, m, out); // DD/MM (ambiguous if both <= 12)
            }
        }
        out.sort(Comparator.comparingInt(Parsed::start));
        return out;
    }

    private static void date(String y, String mo, String d, double certainty, Matcher m, List<Parsed<String>> out) {
        if (overlaps(out, m.start(), m.end())) return;
        try {
            LocalDate date = LocalDate.of(Integer.parseInt(y), Integer.parseInt(mo), Integer.parseInt(d));
            if (date.getYear() < 1900 || date.getYear() > 2100) return;
            out.add(new Parsed<>(date.toString(), certainty, m.start(), m.end()));
        } catch (DateTimeException | NumberFormatException ignored) {
            // not a real date
        }
    }

    private static boolean overlaps(List<Parsed<String>> found, int start, int end) {
        return found.stream().anyMatch(p -> start < p.end() && p.start() < end);
    }

    private static String month(String name) {
        String n = name.toLowerCase(Locale.ROOT).substring(0, 3);
        return String.valueOf(List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(n) + 1);
    }

    // -------------------------------------------------------------- currency

    /** Common ISO 4217 codes. Deliberately curated: matching every valid code would hit English words ("ALL", "TOP"). */
    public static final Set<String> COMMON_CURRENCIES = Set.of("ZAR", "USD", "EUR", "GBP", "AUD", "CAD", "NZD", "CHF", "JPY",
            "CNY", "INR", "NGN", "KES", "BWP", "NAD", "MZN", "ZMW", "GHS", "EGP", "MUR", "AED", "SAR", "SGD", "HKD", "SEK",
            "NOK", "DKK", "PLN", "BRL", "MXN");
    private static final Pattern CODE = Pattern.compile("(?<![A-Za-z])([A-Z]{3})(?![A-Za-z])");
    private static final Map<String, String> SYMBOLS = new LinkedHashMap<>();
    static {
        SYMBOLS.put("R$", "BRL");
        SYMBOLS.put("€", "EUR");
        SYMBOLS.put("£", "GBP");
        SYMBOLS.put("₦", "NGN");
        SYMBOLS.put("₹", "INR");
        SYMBOLS.put("¥", "JPY");
        SYMBOLS.put("KSh", "KES");
    }
    private static final Pattern RAND = Pattern.compile("(?<![A-Za-z])R\\s?\\d");
    private static final Pattern DOLLAR = Pattern.compile("(?<![A-Za-z])\\$\\s?\\d");

    public static Optional<Parsed<String>> parseCurrency(String text) {
        Matcher m = CODE.matcher(text);
        while (m.find()) {
            if (COMMON_CURRENCIES.contains(m.group(1))) return Optional.of(new Parsed<>(m.group(1), 1.0, m.start(), m.end()));
        }
        for (Map.Entry<String, String> s : SYMBOLS.entrySet()) {
            int i = text.indexOf(s.getKey());
            if (i >= 0) return Optional.of(new Parsed<>(s.getValue(), 0.8, i, i + s.getKey().length()));
        }
        Matcher r = RAND.matcher(text);
        if (r.find()) return Optional.of(new Parsed<>("ZAR", 0.7, r.start(), r.start() + 1));
        Matcher d = DOLLAR.matcher(text);
        if (d.find()) return Optional.of(new Parsed<>("USD", 0.5, d.start(), d.start() + 1)); // could be AUD/CAD/...
        return Optional.empty();
    }

    // --------------------------------------------------------------- boolean

    private static final Pattern BOOL = Pattern.compile("(?<![\\p{L}])(yes|no|true|false|y|n|paid|unpaid)(?![\\p{L}])", Pattern.CASE_INSENSITIVE);

    public static Optional<Parsed<Boolean>> parseBoolean(String text) {
        Matcher m = BOOL.matcher(text);
        if (!m.find()) return Optional.empty();
        String v = m.group(1).toLowerCase(Locale.ROOT);
        boolean b = v.equals("yes") || v.equals("true") || v.equals("y") || v.equals("paid");
        return Optional.of(new Parsed<>(b, 0.9, m.start(), m.end()));
    }
}
