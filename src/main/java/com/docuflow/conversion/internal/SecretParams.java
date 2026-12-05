package com.docuflow.conversion.internal;

import com.docuflow.storage.AesGcmCipher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * Passwords in job options are encrypted before the job row is written, so they
 * never sit in the database (or its backups) in plain text.
 */
@Component
class SecretParams {

    private static final List<String> SECRET_FIELDS = List.of("user_password", "owner_password");
    private static final String PREFIX = "enc:v1:";
    private static final String AAD = "docuflow-job-secret";

    private final AesGcmCipher cipher;

    SecretParams(AesGcmCipher cipher) {
        this.cipher = cipher;
    }

    JsonNode seal(JsonNode options) {
        if (!(options instanceof ObjectNode obj)) return options;
        ObjectNode copy = obj.deepCopy();
        for (String f : SECRET_FIELDS) {
            if (copy.hasNonNull(f)) {
                byte[] enc = cipher.encrypt(copy.get(f).asText().getBytes(StandardCharsets.UTF_8), AAD);
                copy.put(f, PREFIX + Base64.getEncoder().encodeToString(enc));
            }
        }
        return copy;
    }

    JsonNode open(JsonNode options) {
        if (!(options instanceof ObjectNode obj)) return options;
        ObjectNode copy = obj.deepCopy();
        for (String f : SECRET_FIELDS) {
            String v = copy.path(f).asText("");
            if (v.startsWith(PREFIX)) {
                byte[] dec = cipher.decrypt(Base64.getDecoder().decode(v.substring(PREFIX.length())), AAD);
                copy.put(f, new String(dec, StandardCharsets.UTF_8));
            }
        }
        return copy;
    }
}
