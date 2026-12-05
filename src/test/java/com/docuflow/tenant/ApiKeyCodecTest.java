package com.docuflow.tenant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApiKeyCodecTest {

    private final ApiKeyCodec codec = new ApiKeyCodec("unit-test-pepper-0123456789");

    @Test
    void generatedKeysParseAndVerify() {
        ApiKeyCodec.GeneratedKey key = codec.generate(KeyEnvironment.LIVE);
        assertTrue(key.plaintext().startsWith("df_live_" + key.prefix() + "_"));
        ApiKeyCodec.ParsedKey parsed = codec.parse(key.plaintext()).orElseThrow();
        assertEquals(key.prefix(), parsed.prefix());
        assertEquals(KeyEnvironment.LIVE, parsed.environment());
        assertTrue(codec.matches(key.plaintext(), codec.hash(key.plaintext())));
    }

    @Test
    void wrongKeyOrPepperDoesNotMatch() {
        ApiKeyCodec.GeneratedKey a = codec.generate(KeyEnvironment.TEST);
        ApiKeyCodec.GeneratedKey b = codec.generate(KeyEnvironment.TEST);
        assertFalse(codec.matches(b.plaintext(), codec.hash(a.plaintext())));
        ApiKeyCodec other = new ApiKeyCodec("a-different-pepper-987654321");
        assertFalse(other.matches(a.plaintext(), codec.hash(a.plaintext())));
    }

    @Test
    void rejectsMalformedKeys() {
        assertTrue(codec.parse(null).isEmpty());
        assertTrue(codec.parse("").isEmpty());
        assertTrue(codec.parse("df_prod_abcdefghijkl_" + "x".repeat(40)).isEmpty());
        assertTrue(codec.parse("df_live_short_" + "x".repeat(40)).isEmpty());
        assertTrue(codec.parse("Bearer something").isEmpty());
    }

    @Test
    void keysAreUnique() {
        assertNotEquals(codec.generate(KeyEnvironment.LIVE).plaintext(), codec.generate(KeyEnvironment.LIVE).plaintext());
    }

    @Test
    void refusesWeakPepper() {
        assertThrows(IllegalArgumentException.class, () -> new ApiKeyCodec("short"));
    }
}
