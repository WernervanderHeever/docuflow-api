package com.docuflow.conversion.internal;

import com.docuflow.conversion.PdfOperation;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Typed, validated options for a PDF operation. Validated once at submission
 * (fast 400 for bad input) and again in the worker.
 */
record PdfOptions(PdfOperation operation, List<int[]> ranges, Integer every, int degrees, String imageFormat,
                  int dpi, String watermarkText, float opacity, float fontSize, float watermarkAngle,
                  String userPassword, String ownerPassword, boolean allowPrinting, boolean allowCopying) {

    static final int MAX_DPI = 300;

    static PdfOptions parse(PdfOperation op, JsonNode o) {
        if (o == null || o.isNull()) o = com.fasterxml.jackson.databind.node.MissingNode.getInstance();
        List<int[]> ranges = o.hasNonNull("pages") ? parseRanges(o.get("pages").asText()) : List.of();
        Integer every = o.hasNonNull("every") ? o.get("every").asInt() : null;
        int degrees = o.path("degrees").asInt(90);
        String fmt = o.path("format").asText("png").toLowerCase(Locale.ROOT);
        int dpi = o.path("dpi").asInt(150);
        String text = o.path("text").asText(null);
        float opacity = (float) o.path("opacity").asDouble(0.15);
        float fontSize = (float) o.path("font_size").asDouble(60);
        float angle = (float) o.path("angle").asDouble(45);
        String userPw = o.path("user_password").asText(null);
        String ownerPw = o.path("owner_password").asText(null);
        boolean print = o.path("allow_printing").asBoolean(true);
        boolean copy = o.path("allow_copying").asBoolean(false);

        switch (op) {
            case SPLIT -> {
                if (ranges.isEmpty() && every == null) every = 1;
                if (every != null && (every < 1 || every > 1000)) throw bad("'every' must be between 1 and 1000");
            }
            case EXTRACT_PAGES -> {
                if (ranges.isEmpty()) throw bad("'pages' is required, e.g. \"1-3,5\"");
            }
            case ROTATE -> {
                if (degrees % 90 != 0) throw bad("'degrees' must be a multiple of 90");
            }
            case TO_IMAGES -> {
                if (!fmt.equals("png") && !fmt.equals("jpeg") && !fmt.equals("jpg")) throw bad("'format' must be png or jpeg");
                if (dpi < 36 || dpi > MAX_DPI) throw bad("'dpi' must be between 36 and " + MAX_DPI);
            }
            case WATERMARK -> {
                if (text == null || text.isBlank() || text.length() > 100) throw bad("'text' is required (max 100 characters)");
                if (opacity <= 0 || opacity > 1) throw bad("'opacity' must be in (0, 1]");
                if (fontSize < 6 || fontSize > 200) throw bad("'font_size' must be between 6 and 200");
            }
            case PROTECT -> {
                if (userPw == null || userPw.length() < 4 || userPw.length() > 128) {
                    throw bad("'user_password' is required (4-128 characters)");
                }
            }
            default -> { }
        }
        return new PdfOptions(op, ranges, every, ((degrees % 360) + 360) % 360, fmt.equals("jpg") ? "jpeg" : fmt, dpi,
                text, opacity, fontSize, angle, userPw, ownerPw, print, copy);
    }

    /** Parses "1-3,5,8-" (1-based, inclusive; open end = last page). End -1 means "to last page". */
    static List<int[]> parseRanges(String spec) {
        List<int[]> out = new ArrayList<>();
        for (String part : spec.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            try {
                if (p.contains("-")) {
                    String[] ab = p.split("-", -1);
                    int a = Integer.parseInt(ab[0].trim());
                    int b = ab[1].isBlank() ? -1 : Integer.parseInt(ab[1].trim());
                    if (a < 1 || (b != -1 && b < a)) throw bad("Invalid page range: " + p);
                    out.add(new int[]{a, b});
                } else {
                    int a = Integer.parseInt(p);
                    if (a < 1) throw bad("Invalid page number: " + p);
                    out.add(new int[]{a, a});
                }
            } catch (NumberFormatException e) {
                throw bad("Invalid page range: " + p);
            }
        }
        if (out.size() > 200) throw bad("Too many page ranges");
        return out;
    }

    private static IllegalArgumentException bad(String msg) {
        return new IllegalArgumentException(msg);
    }
}
