package com.docuflow.storage;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * HMAC-SHA256 signatures for expiring download links. Framework-free.
 * A link is valid only for the exact document and expiry it was signed for.
 */
public final class UrlSigner {

    private final byte[] secret;

    public UrlSigner(String secret) {
        if (secret == null || secret.length() < 16) {
            throw new IllegalArgumentException("URL signing secret must be at least 16 characters");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(String resourceId, long expiresEpochSeconds) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] sig = mac.doFinal((resourceId + "\n" + expiresEpochSeconds).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    public boolean verify(String resourceId, long expiresEpochSeconds, String signature, long nowEpochSeconds) {
        if (signature == null || nowEpochSeconds > expiresEpochSeconds) {
            return false;
        }
        byte[] expected = sign(resourceId, expiresEpochSeconds).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
    }
}
