package com.docuflow.schema;

import java.util.Map;
import java.util.Set;

/**
 * A cross-field validation rule.
 * <ul>
 *   <li>{@code sum}: {@code {"fields": ["subtotal","tax_amount"], "equals": "total_amount", "tolerance": 0.02}}</li>
 *   <li>{@code items_sum}: {@code {"items": "line_items", "item_field": "amount", "equals": "subtotal", "tolerance": 0.05}}</li>
 *   <li>{@code date_order}: {@code {"earlier": "invoice_date", "later": "due_date"}}</li>
 * </ul>
 */
public record RuleDefinition(String type, Map<String, Object> params) {

    public static final Set<String> KNOWN_TYPES = Set.of("sum", "items_sum", "date_order");

    public RuleDefinition {
        params = params == null ? Map.of() : Map.copyOf(params);
    }
}
