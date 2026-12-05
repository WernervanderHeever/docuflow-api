package com.docuflow.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Identifies a file from its content (magic bytes), never from the client's
 * declared content type. Uploaded documents are untrusted input. Framework-free.
 */
public final class FileTypeDetector {

    private static final int MAX_ZIP_ENTRIES_SCANNED = 2000;

    public Optional<FileType> detect(byte[] content) {
        if (content == null || content.length < 4) {
            return Optional.empty();
        }
        if (startsWith(content, 0, "%PDF-".getBytes(StandardCharsets.US_ASCII)) || pdfHeaderNearStart(content)) {
            return Optional.of(FileType.PDF);
        }
        if (startsWith(content, 0, new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})) {
            return Optional.of(FileType.PNG);
        }
        if (startsWith(content, 0, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return Optional.of(FileType.JPEG);
        }
        if (startsWith(content, 0, new byte[]{'I', 'I', 0x2A, 0x00}) || startsWith(content, 0, new byte[]{'M', 'M', 0x00, 0x2A})) {
            return Optional.of(FileType.TIFF);
        }
        if (startsWith(content, 0, new byte[]{'P', 'K', 0x03, 0x04})) {
            return detectOoxml(content);
        }
        if (looksLikeHtml(content)) {
            return Optional.of(FileType.HTML);
        }
        return Optional.empty();
    }

    /** The PDF spec allows the header within the first 1024 bytes. */
    private static boolean pdfHeaderNearStart(byte[] content) {
        byte[] marker = "%PDF-".getBytes(StandardCharsets.US_ASCII);
        int limit = Math.min(content.length - marker.length, 1024);
        for (int i = 1; i <= limit; i++) {
            if (startsWith(content, i, marker)) return true;
        }
        return false;
    }

    /** Inspects entry names only (no decompression of contents), so zip bombs are not expanded. */
    private static Optional<FileType> detectOoxml(byte[] content) {
        boolean contentTypes = false;
        FileType kind = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            int scanned = 0;
            while ((entry = zip.getNextEntry()) != null && scanned++ < MAX_ZIP_ENTRIES_SCANNED) {
                String name = entry.getName();
                if (name.equals("[Content_Types].xml")) contentTypes = true;
                else if (name.startsWith("word/")) kind = FileType.DOCX;
                else if (name.startsWith("xl/")) kind = FileType.XLSX;
                else if (name.startsWith("ppt/")) kind = FileType.PPTX;
                if (contentTypes && kind != null) return Optional.of(kind);
            }
        } catch (IOException | IllegalArgumentException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static boolean looksLikeHtml(byte[] content) {
        int len = Math.min(content.length, 2048);
        for (int i = 0; i < len; i++) {
            byte b = content[i];
            if (b == 0) return false; // binary
        }
        String head = new String(content, 0, len, StandardCharsets.UTF_8).replace("﻿", "").trim().toLowerCase(Locale.ROOT);
        return head.startsWith("<!doctype html") || head.startsWith("<html")
                || (head.startsWith("<?xml") && head.contains("<html"));
    }

    private static boolean startsWith(byte[] content, int offset, byte[] prefix) {
        if (content.length < offset + prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (content[offset + i] != prefix[i]) return false;
        }
        return true;
    }
}
