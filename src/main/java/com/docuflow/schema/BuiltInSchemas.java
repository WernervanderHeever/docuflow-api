package com.docuflow.schema;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static com.docuflow.schema.FieldDefinition.simple;
import static com.docuflow.schema.FieldType.*;

/**
 * Ready-made schemas, used when a request names a document type but supplies no
 * schema. Framework-free.
 */
public final class BuiltInSchemas {

    private BuiltInSchemas() {}

    public static final ExtractionSchema INVOICE = new ExtractionSchema(List.of(
            simple("invoice_number", STRING).withRequired(true)
                    .withAliases("invoice no", "invoice #", "inv no", "inv #", "invoice ref", "tax invoice no", "document number"),
            simple("invoice_date", DATE).withRequired(true).withAliases("date of invoice", "issue date", "date issued", "tax date", "date"),
            simple("due_date", DATE).withAliases("payment due", "due by", "pay by", "payment date"),
            simple("purchase_order_number", STRING).withAliases("po number", "po no", "po #", "purchase order", "order number", "your ref"),
            simple("supplier_name", STRING).withAliases("supplier", "vendor", "from"),
            simple("supplier_vat_number", STRING).withAliases("vat number", "vat no", "vat reg no", "vat registration number", "vat reg", "tax id", "vat id"),
            simple("customer_name", STRING).withAliases("bill to", "billed to", "invoice to", "sold to", "customer"),
            simple("subtotal", DECIMAL).withAliases("sub total", "net amount", "total excl vat", "total excluding vat", "amount excl vat", "net total"),
            simple("tax_amount", DECIMAL).withAliases("vat", "tax", "vat amount", "tax amount", "gst", "sales tax", "total vat"),
            simple("total_amount", DECIMAL).withRequired(true)
                    .withAliases("total", "total due", "amount due", "grand total", "balance due", "total incl vat", "total including vat", "amount payable"),
            simple("currency", CURRENCY).withFormat("iso_currency"),
            simple("payment_reference", STRING).withAliases("payment ref", "reference", "remittance reference"),
            FieldDefinition.arrayOf("line_items", List.of(
                    simple("description", STRING).withAliases("item", "details", "product", "service", "particulars"),
                    simple("quantity", DECIMAL).withAliases("qty", "units", "quantity"),
                    simple("unit_price", DECIMAL).withAliases("price", "rate", "unit cost", "unit price", "price each"),
                    simple("amount", DECIMAL).withAliases("line total", "total", "ext price", "amount")))),
            List.of(
                    new RuleDefinition("sum", Map.of("fields", List.of("subtotal", "tax_amount"), "equals", "total_amount", "tolerance", 0.02)),
                    new RuleDefinition("items_sum", Map.of("items", "line_items", "item_field", "amount", "equals", "subtotal", "tolerance", 0.05)),
                    new RuleDefinition("date_order", Map.of("earlier", "invoice_date", "later", "due_date"))));

    public static final ExtractionSchema RECEIPT = new ExtractionSchema(List.of(
            simple("merchant_name", STRING).withAliases("merchant", "store", "shop"),
            simple("transaction_date", DATE).withRequired(true).withAliases("date", "transaction date"),
            simple("receipt_number", STRING).withAliases("receipt no", "receipt #", "slip no", "transaction id"),
            simple("tax_amount", DECIMAL).withAliases("vat", "tax", "vat amount"),
            simple("total_amount", DECIMAL).withRequired(true).withAliases("total", "amount", "total paid", "amount paid"),
            simple("payment_method", STRING).withAliases("paid by", "payment", "tender"),
            simple("currency", CURRENCY).withFormat("iso_currency")),
            List.of());

    public static final ExtractionSchema BANK_STATEMENT = new ExtractionSchema(List.of(
            simple("bank_name", STRING).withAliases("bank"),
            simple("account_holder", STRING).withAliases("account name", "account holder", "name"),
            simple("account_number", STRING).withAliases("account no", "account number", "acc no"),
            simple("statement_period_start", DATE).withAliases("period from", "from date", "statement from"),
            simple("statement_period_end", DATE).withAliases("period to", "to date", "statement to", "statement date"),
            simple("opening_balance", DECIMAL).withAliases("opening balance", "balance brought forward", "previous balance"),
            simple("closing_balance", DECIMAL).withAliases("closing balance", "balance carried forward", "current balance"),
            simple("currency", CURRENCY).withFormat("iso_currency")),
            List.of(new RuleDefinition("date_order", Map.of("earlier", "statement_period_start", "later", "statement_period_end"))));

    private static final Map<String, ExtractionSchema> BY_TYPE = Map.of(
            "invoice", INVOICE, "receipt", RECEIPT, "bank_statement", BANK_STATEMENT);

    public static Optional<ExtractionSchema> forDocumentType(String documentType) {
        return documentType == null ? Optional.empty()
                : Optional.ofNullable(BY_TYPE.get(documentType.toLowerCase(Locale.ROOT)));
    }

    public static java.util.Set<String> documentTypes() {
        return BY_TYPE.keySet();
    }
}
