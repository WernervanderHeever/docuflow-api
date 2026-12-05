package com.docuflow.tenant;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates, parses and hashes API keys. Framework-free.
 *
 * <p>Key format: {@code df_<env>_<prefix>_<secret>}, e.g.
 * {@code df_live_4fK9aQ2mXc7B_Vt8...}. The prefix is stored in clear and indexed so
 * a key can be looked up in one query; the full key is only ever stored as an
 * HMAC-SHA256 hash with a server-side pepper, so a database leak does not leak
 * usable keys. Plaintext keys are shown to the customer exactly once.
 */
public final class ApiKeyCodec {

    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int PREFIX_LENGTH = 12;
    private static final int SECRET_LENGTH = 40; // ~238 bits of entropy
    private static final Pattern FORMAT = Pattern.compile(
            "^df_(live|test)_([A-Za-z0-9]{" + PREFIX_LENGTH + "})_([A-Za-z0-9]{" + SECRET_LENGTH + "})$");

    private final SecureRandom random = new SecureRandom();
    private final byte[] pepper;

    public ApiKeyCodec(String pepper) {
        if (pepper == null || pepper.length() < 16) {
            throw new IllegalArgumentException("API key pepper must be at least 16 characters");
        }
        this.pepper = pepper.getBytes(StandardCharsets.UTF_8);
    }

    public record GeneratedKey(String plaintext, String prefix, KeyEnvironment environment) {}

    public record ParsedKey(String prefix, KeyEnvironment environment) {}

    public GeneratedKey generate(KeyEnvironment environment) {
        String prefix = randomString(PREFIX_LENGTH);
        String secret = randomString(SECRET_LENGTH);
        String plaintext = "df_" + environment.token() + "_" + prefix + "_" + secret;
        return new GeneratedKey(plaintext, prefix, environment);
    }

    public Optional<ParsedKey> parse(String candidate) {
        if (candidate == null) {
            return Optional.empty();
        }
        Matcher m = FORMAT.matcher(candidate.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedKey(m.group(2), KeyEnvironment.fromToken(m.group(1))));
    }

    public String hash(String plaintext) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(plaintext.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    /** Constant-time comparison of a presented key against a stored hash. */
    public boolean matches(String plaintext, String storedHash) {
        byte[] a = hash(plaintext).getBytes(StandardCharsets.US_ASCII);
        byte[] b = storedHash.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(a, b);
    }

    private String randomString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
