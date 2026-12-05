package com.docuflow.validation;

import com.docuflow.schema.ExtractionSchema;
import com.docuflow.schema.FieldDefinition;
import com.docuflow.schema.FieldType;
import com.docuflow.schema.RuleDefinition;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Validates schema-shaped data: per-field checks (presence, type, format, pattern,
 * range, allowed values), then cross-field rules (sums, line-item totals, date order).
 * Framework-free.
 *
 * <p>Accepts both engine output (BigDecimal, Long, ISO date strings) and JSON
 * decoded by Jackson (Integer, Double, String), so the same engine backs the
 * standalone validation endpoint.
 */
public final class ValidationEngine {

    private static final List<IssueCategory> CHECKS = List.of(IssueCategory.SYNTACTIC, IssueCategory.MATHEMATICAL, IssueCategory.CONSISTENCY);

    public ValidationResult validate(Map<String, Object> data, ExtractionSchema schema) {
        List<ValidationIssue> issues = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Map<String, Object> safe = data == null ? Map.of() : data;
        validateFields(safe, schema.fields(), "", issues);
        for (RuleDefinition rule : schema.rules()) {
            applyRule(rule, safe, issues, skipped);
        }
        return ValidationResult.of(issues, CHECKS, skipped);
    }

    // ---------------------------------------------------------------- fields

    private void validateFields(Map<String, Object> data, List<FieldDefinition> fields, String prefix, List<ValidationIssue> issues) {
        for (FieldDefinition f : fields) {
            String path = prefix.isEmpty() ? f.name() : prefix + "." + f.name();
            Object value = data.get(f.name());
            if (value == null || (value instanceof String s && s.isBlank())) {
                if (f.required()) {
                    issues.add(ValidationIssue.error("MISSING_REQUIRED_FIELD", path, "Required field is missing", IssueCategory.SYNTACTIC)
                            .withSuggestion("Check the document contains this value; add an alias if it uses a different label"));
                }
                continue;
            }
            validateValue(f, value, path, issues);
        }
    }

    @SuppressWarnings("unchecked")
    private void validateValue(FieldDefinition f, Object value, String path, List<ValidationIssue> issues) {
        switch (f.type()) {
            case STRING -> {
                if (!(value instanceof String s)) {
                    typeError(path, "a string", issues);
                    return;
                }
                checkStringConstraints(f, s, path, issues);
            }
            case INTEGER, DECIMAL -> {
                Optional<BigDecimal> n = toDecimal(value);
                if (n.isEmpty()) {
                    typeError(path, "a number", issues);
                    return;
                }
                if (f.type() == FieldType.INTEGER && n.get().stripTrailingZeros().scale() > 0) {
                    typeError(path, "a whole number", issues);
                    return;
                }
                if (f.minimum() != null && n.get().compareTo(f.minimum()) < 0) {
                    issues.add(ValidationIssue.error("OUT_OF_RANGE", path, "Value " + n.get().toPlainString() + " is below the minimum " + f.minimum().toPlainString(), IssueCategory.SYNTACTIC));
                }
                if (f.maximum() != null && n.get().compareTo(f.maximum()) > 0) {
                    issues.add(ValidationIssue.error("OUT_OF_RANGE", path, "Value " + n.get().toPlainString() + " is above the maximum " + f.maximum().toPlainString(), IssueCategory.SYNTACTIC));
                }
            }
            case BOOLEAN -> {
                if (!(value instanceof Boolean)) typeError(path, "true or false", issues);
            }
            case DATE -> {
                if (!(value instanceof String s) || toDate(s).isEmpty()) {
                    issues.add(ValidationIssue.error("INVALID_DATE", path, "Expected an ISO-8601 date (YYYY-MM-DD)", IssueCategory.SYNTACTIC));
                }
            }
            case CURRENCY -> {
                String reason = value instanceof String s ? FormatValidators.check("iso_currency", s) : "not a string";
                if (reason != null) {
                    issues.add(ValidationIssue.error("INVALID_CURRENCY", path, "Invalid currency: " + reason, IssueCategory.SYNTACTIC));
                }
            }
            case OBJECT -> {
                if (!(value instanceof Map<?, ?> m)) {
                    typeError(path, "an object", issues);
                    return;
                }
                validateFields((Map<String, Object>) m, f.properties(), path, issues);
            }
            case ARRAY -> {
                if (!(value instanceof List<?> list)) {
                    typeError(path, "an array", issues);
                    return;
                }
                FieldDefinition item = f.items();
                for (int i = 0; i < list.size(); i++) {
                    Object v = list.get(i);
                    String itemPath = path + "[" + i + "]";
                    if (v == null) {
                        issues.add(ValidationIssue.error("NULL_ARRAY_ITEM", itemPath, "Array items must not be null", IssueCategory.SYNTACTIC));
                    } else if (item != null) {
                        validateValue(item, v, itemPath, issues);
                    }
                }
            }
        }
    }

    private static void checkStringConstraints(FieldDefinition f, String s, String path, List<ValidationIssue> issues) {
        if (f.format() != null) {
            String reason = FormatValidators.check(f.format(), s);
            if (reason != null) {
                issues.add(ValidationIssue.error("INVALID_FORMAT", path, "Invalid " + f.format() + ": " + reason, IssueCategory.SYNTACTIC));
            }
        }
        if (f.pattern() != null && s.length() <= 1000 && !Pattern.compile(f.pattern()).matcher(s).matches()) {
            issues.add(ValidationIssue.error("PATTERN_MISMATCH", path, "Value does not match the required pattern", IssueCategory.SYNTACTIC));
        }
        if (!f.allowedValues().isEmpty() && !f.allowedValues().contains(s)) {
            issues.add(ValidationIssue.error("VALUE_NOT_ALLOWED", path, "Value must be one of " + f.allowedValues(), IssueCategory.SYNTACTIC));
        }
    }

    private static void typeError(String path, String expected, List<ValidationIssue> issues) {
        issues.add(ValidationIssue.error("INVALID_TYPE", path, "Expected " + expected, IssueCategory.SYNTACTIC));
    }

    // ----------------------------------------------------------------- rules

    private void applyRule(RuleDefinition rule, Map<String, Object> data, List<ValidationIssue> issues, List<String> skipped) {
        Map<String, Object> p = rule.params();
        switch (rule.type()) {
            case "sum" -> {
                List<String> parts = ((List<?>) p.get("fields")).stream().map(String::valueOf).toList();
                String target = String.valueOf(p.get("equals"));
                BigDecimal tolerance = tolerance(p, "0.01");
                Optional<BigDecimal> expected = toDecimal(data.get(target));
                BigDecimal sum = BigDecimal.ZERO;
                for (String part : parts) {
                    Optional<BigDecimal> v = toDecimal(data.get(part));
                    if (v.isEmpty()) {
                        skipped.add("sum(" + String.join(" + ", parts) + " = " + target + "): '" + part + "' is missing");
                        return;
                    }
                    sum = sum.add(v.get());
                }
                if (expected.isEmpty()) {
                    skipped.add("sum(" + String.join(" + ", parts) + " = " + target + "): '" + target + "' is missing");
                    return;
                }
                if (sum.subtract(expected.get()).abs().compareTo(tolerance) > 0) {
                    issues.add(ValidationIssue.error("ARITHMETIC_MISMATCH", target,
                                    String.join(" + ", parts) + " = " + sum.toPlainString() + ", but " + target + " is " + expected.get().toPlainString(),
                                    IssueCategory.MATHEMATICAL)
                            .withRule("sum").withSuggestion("Re-check the amounts; one may have been misread or the document may be miscalculated"));
                }
            }
            case "items_sum" -> {
                String itemsField = String.valueOf(p.get("items"));
                String itemField = String.valueOf(p.get("item_field"));
                String target = String.valueOf(p.get("equals"));
                Optional<BigDecimal> expected = toDecimal(data.get(target));
                if (!(data.get(itemsField) instanceof List<?> items) || items.isEmpty()) {
                    skipped.add("items_sum(" + itemsField + "." + itemField + " = " + target + "): no items");
                    return;
                }
                if (expected.isEmpty()) {
                    skipped.add("items_sum(" + itemsField + "." + itemField + " = " + target + "): '" + target + "' is missing");
                    return;
                }
                BigDecimal sum = BigDecimal.ZERO;
                for (Object item : items) {
                    Optional<BigDecimal> v = item instanceof Map<?, ?> m ? toDecimal(m.get(itemField)) : Optional.empty();
                    if (v.isEmpty()) {
                        skipped.add("items_sum(" + itemsField + "." + itemField + " = " + target + "): an item has no " + itemField);
                        return;
                    }
                    sum = sum.add(v.get());
                }
                if (sum.subtract(expected.get()).abs().compareTo(tolerance(p, "0.05")) > 0) {
                    issues.add(ValidationIssue.error("LINE_ITEMS_MISMATCH", target,
                                    "Line items sum to " + sum.toPlainString() + ", but " + target + " is " + expected.get().toPlainString(),
                                    IssueCategory.MATHEMATICAL)
                            .withRule("items_sum").withSuggestion("A line item may be missing or misread"));
                }
            }
            case "date_order" -> {
                String earlier = String.valueOf(p.get("earlier")), later = String.valueOf(p.get("later"));
                Optional<LocalDate> a = data.get(earlier) instanceof String s ? toDate(s) : Optional.empty();
                Optional<LocalDate> b = data.get(later) instanceof String s ? toDate(s) : Optional.empty();
                if (a.isEmpty() || b.isEmpty()) {
                    skipped.add("date_order(" + earlier + " <= " + later + "): a date is missing");
                    return;
                }
                if (a.get().isAfter(b.get())) {
                    issues.add(ValidationIssue.error("DATE_ORDER_VIOLATION", later,
                            later + " (" + b.get() + ") is before " + earlier + " (" + a.get() + ")", IssueCategory.CONSISTENCY).withRule("date_order"));
                }
            }
            default -> skipped.add("Unknown rule type '" + rule.type() + "'");
        }
    }

    private static BigDecimal tolerance(Map<String, Object> p, String dflt) {
        return p.get("tolerance") instanceof Number n ? new BigDecimal(n.toString()) : new BigDecimal(dflt);
    }

    static Optional<BigDecimal> toDecimal(Object v) {
        if (v instanceof BigDecimal b) return Optional.of(b);
        if (v instanceof Integer || v instanceof Long || v instanceof Short) return Optional.of(BigDecimal.valueOf(((Number) v).longValue()));
        if (v instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? Optional.of(new BigDecimal(n.toString())) : Optional.empty();
        }
        if (v instanceof String s && s.trim().matches("-?\\d+(\\.\\d+)?")) return Optional.of(new BigDecimal(s.trim()));
        return Optional.empty();
    }

    static Optional<LocalDate> toDate(String s) {
        try {
            return Optional.of(LocalDate.parse(s));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
