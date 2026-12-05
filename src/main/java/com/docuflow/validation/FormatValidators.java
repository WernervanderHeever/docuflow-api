package com.docuflow.validation;

import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;
import java.util.regex.Pattern;

/** Named format checks. Syntactic only: a valid-looking number is not proof it exists. Framework-free. */
public final class FormatValidators {

    private FormatValidators() {}

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /** @return null when valid, otherwise a short reason */
    public static String check(String format, String value) {
        return switch (format) {
            case "email" -> EMAIL.matcher(value).matches() && value.length() <= 320 ? null : "not a valid email address";
            case "za_id_number" -> zaIdNumber(value);
            case "za_vat_number" -> value.replace(" ", "").matches("4\\d{9}") ? null : "SA VAT numbers are 10 digits starting with 4";
            case "iban" -> iban(value);
            case "iso_currency" -> isoCurrency(value);
            default -> null;
        };
    }

    /** South African ID: 13 digits, YYMMDD birth date, Luhn check digit. */
    static String zaIdNumber(String raw) {
        String v = raw.replace(" ", "");
        if (!v.matches("\\d{13}")) return "SA ID numbers are 13 digits";
        int yy = Integer.parseInt(v.substring(0, 2)), mm = Integer.parseInt(v.substring(2, 4)), dd = Integer.parseInt(v.substring(4, 6));
        boolean dateOk = false;
        for (int century : new int[]{1900, 2000}) {
            try {
                LocalDate.of(century + yy, mm, dd);
                dateOk = true;
            } catch (DateTimeException ignored) {
                // try the other century
            }
        }
        if (!dateOk) return "the first six digits are not a valid YYMMDD date";
        if (v.charAt(10) != '0' && v.charAt(10) != '1') return "citizenship digit must be 0 or 1";
        return luhn(v) ? null : "check digit is invalid";
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    static String iban(String raw) {
        String v = raw.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!v.matches("[A-Z]{2}\\d{2}[A-Z0-9]{10,30}")) return "not a well-formed IBAN";
        String rearranged = v.substring(4) + v.substring(0, 4);
        StringBuilder numeric = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            numeric.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
        }
        return new BigInteger(numeric.toString()).mod(BigInteger.valueOf(97)).intValue() == 1 ? null : "IBAN checksum is invalid";
    }

    static String isoCurrency(String v) {
        if (!v.matches("[A-Z]{3}")) return "currency must be a 3-letter ISO 4217 code";
        try {
            Currency.getInstance(v);
            return null;
        } catch (IllegalArgumentException e) {
            return "unknown ISO 4217 currency code";
        }
    }
}
