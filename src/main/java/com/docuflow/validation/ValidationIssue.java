package com.docuflow.validation;

/**
 * @param field      JSON path of the offending field, e.g. {@code line_items[2].amount}
 * @param suggestion a corrective action where one can be suggested
 */
public record ValidationIssue(String code, String field, String message, IssueCategory category, Severity severity,
                              String rule, String suggestion) {

    public enum Severity { ERROR, WARNING }

    public static ValidationIssue error(String code, String field, String message, IssueCategory category) {
        return new ValidationIssue(code, field, message, category, Severity.ERROR, null, null);
    }

    public static ValidationIssue warning(String code, String field, String message, IssueCategory category) {
        return new ValidationIssue(code, field, message, category, Severity.WARNING, null, null);
    }

    public ValidationIssue withRule(String r) {
        return new ValidationIssue(code, field, message, category, severity, r, suggestion);
    }

    public ValidationIssue withSuggestion(String s) {
        return new ValidationIssue(code, field, message, category, severity, rule, s);
    }
}
