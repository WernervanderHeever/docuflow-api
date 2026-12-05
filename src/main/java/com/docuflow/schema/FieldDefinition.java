package com.docuflow.schema;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * One field of an extraction schema.
 *
 * @param aliases       extra labels to look for in the document ("Inv No", "Amount Due")
 * @param pattern       regex the value must match; also used to pick the value out of surrounding text
 * @param format        named format check: see {@link #KNOWN_FORMATS}
 * @param properties    child fields when {@code type == OBJECT}
 * @param items         element definition when {@code type == ARRAY}
 */
public record FieldDefinition(String name, FieldType type, boolean required, String description,
                              List<String> aliases, String pattern, String format,
                              BigDecimal minimum, BigDecimal maximum, List<String> allowedValues,
                              List<FieldDefinition> properties, FieldDefinition items) {

    public static final Set<String> KNOWN_FORMATS = Set.of("email", "za_id_number", "za_vat_number", "iban", "iso_currency");

    public FieldDefinition {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
        properties = properties == null ? List.of() : List.copyOf(properties);
    }

    public static FieldDefinition simple(String name, FieldType type) {
        return new FieldDefinition(name, type, false, null, List.of(), null, null, null, null, List.of(), List.of(), null);
    }

    public FieldDefinition withRequired(boolean r) {
        return new FieldDefinition(name, type, r, description, aliases, pattern, format, minimum, maximum, allowedValues, properties, items);
    }

    public FieldDefinition withAliases(String... a) {
        return new FieldDefinition(name, type, required, description, List.of(a), pattern, format, minimum, maximum, allowedValues, properties, items);
    }

    public FieldDefinition withFormat(String f) {
        return new FieldDefinition(name, type, required, description, aliases, pattern, f, minimum, maximum, allowedValues, properties, items);
    }

    public FieldDefinition withPattern(String p) {
        return new FieldDefinition(name, type, required, description, aliases, p, format, minimum, maximum, allowedValues, properties, items);
    }

    public static FieldDefinition arrayOf(String name, List<FieldDefinition> itemProperties) {
        FieldDefinition item = new FieldDefinition("item", FieldType.OBJECT, false, null, List.of(), null, null, null, null,
                List.of(), itemProperties, null);
        return new FieldDefinition(name, FieldType.ARRAY, false, null, List.of(), null, null, null, null, List.of(), List.of(), item);
    }
}
