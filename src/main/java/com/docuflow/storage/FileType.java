package com.docuflow.storage;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** File types the platform accepts or produces. */
public enum FileType {
    PDF("application/pdf", "pdf", Set.of("pdf")),
    PNG("image/png", "png", Set.of("png")),
    JPEG("image/jpeg", "jpg", Set.of("jpg", "jpeg")),
    TIFF("image/tiff", "tiff", Set.of("tif", "tiff")),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx", Set.of("docx")),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx", Set.of("xlsx")),
    PPTX("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx", Set.of("pptx")),
    HTML("text/html", "html", Set.of("html", "htm"));

    private final String mediaType;
    private final String defaultExtension;
    private final Set<String> extensions;

    FileType(String mediaType, String defaultExtension, Set<String> extensions) {
        this.mediaType = mediaType;
        this.defaultExtension = defaultExtension;
        this.extensions = extensions;
    }

    public String mediaType() { return mediaType; }
    public String defaultExtension() { return defaultExtension; }

    public boolean isImage() { return this == PNG || this == JPEG || this == TIFF; }

    public boolean isOfficeOrHtml() { return this == DOCX || this == XLSX || this == PPTX || this == HTML; }

    public static Optional<FileType> fromExtension(String filename) {
        if (filename == null) return Optional.empty();
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) return Optional.empty();
        String ext = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (FileType t : values()) {
            if (t.extensions.contains(ext)) return Optional.of(t);
        }
        return Optional.empty();
    }
}
