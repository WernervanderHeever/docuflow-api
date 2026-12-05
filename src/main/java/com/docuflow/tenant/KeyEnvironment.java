package com.docuflow.tenant;

/** Environment an API key belongs to, so test traffic can be kept apart from live traffic. */
public enum KeyEnvironment {
    LIVE("live"), TEST("test");

    private final String token;

    KeyEnvironment(String token) { this.token = token; }

    public String token() { return token; }

    public static KeyEnvironment fromToken(String token) {
        for (KeyEnvironment e : values()) {
            if (e.token.equals(token)) return e;
        }
        throw new IllegalArgumentException("Unknown key environment: " + token);
    }
}
