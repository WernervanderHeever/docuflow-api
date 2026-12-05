package com.docuflow.storage;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class StorageSecurityTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsAndDecrypts() {
        AesGcmCipher cipher = new AesGcmCipher(KEY);
        byte[] plain = "confidential invoice".getBytes(StandardCharsets.UTF_8);
        byte[] blob = cipher.encrypt(plain, "tenant/2026/12/doc");
        assertFalse(new String(blob, StandardCharsets.ISO_8859_1).contains("confidential"));
        assertArrayEquals(plain, cipher.decrypt(blob, "tenant/2026/12/doc"));
    }

    @Test
    void decryptionFailsForMovedOrTamperedBlobs() {
        AesGcmCipher cipher = new AesGcmCipher(KEY);
        byte[] blob = cipher.encrypt("data".getBytes(StandardCharsets.UTF_8), "a/doc1");
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(blob, "b/doc1"));
        blob[blob.length - 1] ^= 1;
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(blob, "a/doc1"));
    }

    @Test
    void rejectsWrongKeyLength() {
        assertThrows(IllegalArgumentException.class, () -> new AesGcmCipher(Base64.getEncoder().encodeToString(new byte[16])));
    }

    @Test
    void signedUrlsVerifyOnlyForTheSignedDocumentAndExpiry() {
        UrlSigner signer = new UrlSigner("unit-test-url-secret-123456");
        String sig = signer.sign("doc-1", 1_000);
        assertTrue(signer.verify("doc-1", 1_000, sig, 999));
        assertFalse(signer.verify("doc-1", 1_000, sig, 1_001), "expired");
        assertFalse(signer.verify("doc-2", 1_000, sig, 999), "other document");
        assertFalse(signer.verify("doc-1", 2_000, sig, 999), "extended expiry");
        assertFalse(signer.verify("doc-1", 1_000, null, 999));
    }

    @Test
    void detectsFileTypesFromContent() {
        FileTypeDetector d = new FileTypeDetector();
        assertEquals(FileType.PDF, d.detect("%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII)).orElseThrow());
        assertEquals(FileType.PNG, d.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0}).orElseThrow());
        assertEquals(FileType.JPEG, d.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0}).orElseThrow());
        assertEquals(FileType.HTML, d.detect("<!DOCTYPE html><html></html>".getBytes(StandardCharsets.UTF_8)).orElseThrow());
        assertEquals(FileType.DOCX, d.detect(TestZips.ooxml("word/document.xml")).orElseThrow());
        assertEquals(FileType.XLSX, d.detect(TestZips.ooxml("xl/workbook.xml")).orElseThrow());
        assertTrue(d.detect(TestZips.ooxml("random.txt")).isEmpty(), "plain zip is not an Office file");
        assertTrue(d.detect("MZ\u0090\u0000 executable".getBytes(StandardCharsets.ISO_8859_1)).isEmpty());
        assertTrue(d.detect(new byte[0]).isEmpty());
    }

    @Test
    void mapsExtensions() {
        assertEquals(FileType.JPEG, FileType.fromExtension("scan.JPG").orElseThrow());
        assertEquals(FileType.HTML, FileType.fromExtension("page.htm").orElseThrow());
        assertTrue(FileType.fromExtension("noext").isEmpty());
        assertTrue(FileType.fromExtension("archive.zip").isEmpty());
    }
}
