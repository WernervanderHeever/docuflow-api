package com.docuflow.extraction;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keyword-scoring document classifier. Fast, explainable and dependency-free;
 * good enough to route common business documents. Framework-free.
 */
public final class DocumentClassifier {

    private static final double MIN_SCORE = 3.0;
    private static final int MAX_HITS_PER_KEYWORD = 3;

    private static final Map<String, Map<String, Double>> KEYWORDS = Map.of(
            "invoice", Map.ofEntries(
                    Map.entry("tax invoice", 4.0), Map.entry("invoice", 3.0), Map.entry("invoice number", 2.0),
                    Map.entry("invoice no", 2.0), Map.entry("bill to", 1.0), Map.entry("due date", 1.0),
                    Map.entry("amount due", 1.5), Map.entry("subtotal", 1.0), Map.entry("qty", 0.5), Map.entry("unit price", 1.0)),
            "receipt", Map.ofEntries(
                    Map.entry("receipt", 4.0), Map.entry("cash", 1.0), Map.entry("change", 1.0), Map.entry("thank you", 1.0),
                    Map.entry("till", 1.0), Map.entry("card", 0.5), Map.entry("amount tendered", 2.0), Map.entry("cashier", 1.5)),
            "bank_statement", Map.ofEntries(
                    Map.entry("bank statement", 4.0), Map.entry("statement", 2.0), Map.entry("opening balance", 3.0),
                    Map.entry("closing balance", 3.0), Map.entry("account number", 1.5), Map.entry("balance", 1.0),
                    Map.entry("debit", 1.0), Map.entry("credit", 1.0), Map.entry("transaction", 1.0)),
            "identity_document", Map.ofEntries(
                    Map.entry("passport", 4.0), Map.entry("identity", 2.0), Map.entry("identity number", 3.0),
                    Map.entry("date of birth", 2.0), Map.entry("nationality", 2.0), Map.entry("surname", 2.0),
                    Map.entry("driving licence", 3.0), Map.entry("driver's license", 3.0), Map.entry("place of birth", 2.0)),
            "medical_document", Map.ofEntries(
                    Map.entry("patient", 3.0), Map.entry("diagnosis", 2.0), Map.entry("prescription", 3.0), Map.entry("icd", 2.0),
                    Map.entry("icd-10", 2.0), Map.entry("practice number", 2.0), Map.entry("medical aid", 3.0),
                    Map.entry("laboratory", 2.0), Map.entry("clinic", 1.0), Map.entry("referral", 1.5)),
            "purchase_order", Map.ofEntries(
                    Map.entry("purchase order", 4.0), Map.entry("ship to", 1.0), Map.entry("order date", 1.5),
                    Map.entry("delivery date", 1.0)));

    private static final Pattern MRZ = Pattern.compile("^[PIVAC][<A-Z][A-Z<]{3}[A-Z0-9<]{20,}$", Pattern.MULTILINE);

    private final Map<String, List<Map.Entry<Pattern, Double>>> compiled = new LinkedHashMap<>();

    public DocumentClassifier() {
        for (Map.Entry<String, Map<String, Double>> type : new TreeMap<>(KEYWORDS).entrySet()) {
            List<Map.Entry<Pattern, Double>> list = new ArrayList<>();
            type.getValue().forEach((kw, w) -> list.add(Map.entry(
                    Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(kw) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE), w)));
            compiled.put(type.getKey(), list);
        }
    }

    public Classification classify(String text) {
        Map<String, Double> scores = new LinkedHashMap<>();
        for (Map.Entry<String, List<Map.Entry<Pattern, Double>>> type : compiled.entrySet()) {
            double score = 0;
            for (Map.Entry<Pattern, Double> kw : type.getValue()) {
                Matcher m = kw.getKey().matcher(text);
                int hits = 0;
                while (hits < MAX_HITS_PER_KEYWORD && m.find()) hits++;
                score += hits * kw.getValue();
            }
            scores.put(type.getKey(), score);
        }
        if (MRZ.matcher(text.replace(" ", "")).find()) {
            scores.merge("identity_document", 6.0, Double::sum);
        }
        List<Map.Entry<String, Double>> ranked = scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).toList();
        double best = ranked.get(0).getValue();
        double second = ranked.size() > 1 ? ranked.get(1).getValue() : 0;
        if (best < MIN_SCORE) {
            return new Classification(Classification.UNKNOWN, 0, scores);
        }
        double confidence = Math.min(0.99, best / (best + second + 2.0));
        return new Classification(ranked.get(0).getKey(), Math.round(confidence * 100) / 100.0, scores);
    }
}
