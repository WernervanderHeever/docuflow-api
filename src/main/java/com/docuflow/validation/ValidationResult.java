package com.docuflow.validation;

import java.util.ArrayList;
import java.util.List;

/**
 * Outcome of validation. {@code valid} is true when there are no errors (warnings allowed).
 * {@code checksPerformed} names the categories that ran; external verification is never
 * implied by a valid result.
 */
public record ValidationResult(boolean valid, List<ValidationIssue> errors, List<ValidationIssue> warnings,
                               List<IssueCategory> checksPerformed, List<String> skippedRules) {

    public static ValidationResult of(List<ValidationIssue> issues, List<IssueCategory> checks, List<String> skipped) {
        List<ValidationIssue> errors = new ArrayList<>();
        List<ValidationIssue> warnings = new ArrayList<>();
        for (ValidationIssue i : issues) {
            (i.severity() == ValidationIssue.Severity.ERROR ? errors : warnings).add(i);
        }
        return new ValidationResult(errors.isEmpty(), List.copyOf(errors), List.copyOf(warnings), List.copyOf(checks), List.copyOf(skipped));
    }

    /** Adds issues found outside the engine (e.g. low extraction confidence warnings). */
    public ValidationResult plus(List<ValidationIssue> extra) {
        List<ValidationIssue> all = new ArrayList<>(errors);
        all.addAll(warnings);
        all.addAll(extra);
        return of(all, checksPerformed, skippedRules);
    }
}
