package com.docuflow.validation;

/**
 * Kinds of check, kept apart so callers never mistake one for another:
 * a well-formed VAT number (SYNTACTIC) is not a registered VAT number (EXTERNAL).
 */
public enum IssueCategory {
    /** Presence, type, format, pattern, range. */
    SYNTACTIC,
    /** Arithmetic: totals, tax, line-item sums. */
    MATHEMATICAL,
    /** Logical agreement between fields, e.g. due date not before invoice date. */
    CONSISTENCY,
    /** Quality of the extraction itself, e.g. a value read with low confidence. */
    EXTRACTION,
    /** Checks against outside sources (registries, databases). Not performed by this engine. */
    EXTERNAL
}
