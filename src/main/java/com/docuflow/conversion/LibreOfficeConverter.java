package com.docuflow.conversion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Converts Office documents and HTML to PDF with headless LibreOffice.
 * Framework-free.
 *
 * <p>Each conversion gets its own throwaway LibreOffice user profile, so
 * conversions can run in parallel (LibreOffice locks its profile directory).
 * HTML is converted with LibreOffice's writer filter, which does not fetch
 * remote resources by default.
 */
public final class LibreOfficeConverter {

    private final String executable;
    private final Duration timeout;

    public LibreOfficeConverter(String executable, Duration timeout) {
        this.executable = executable;
        this.timeout = timeout;
    }

    /**
     * @param extension source file extension without the dot ("docx", "xlsx", "pptx", "html")
     */
    public byte[] toPdf(byte[] input, String extension) throws IOException {
        if (!extension.matches("[a-z]{3,5}")) {
            throw new IllegalArgumentException("Bad extension: " + extension);
        }
        Path work = Files.createTempDirectory("docuflow-lo-");
        try {
            Path source = work.resolve("input." + extension);
            Files.write(source, input);
            Path profile = work.resolve("profile");
            Path outDir = work.resolve("out");
            Files.createDirectories(outDir);
            ProcessBuilder pb = new ProcessBuilder(executable,
                    "-env:UserInstallation=" + profile.toUri(),
                    "--headless", "--norestore", "--nolockcheck", "--nodefault", "--nologo",
                    "--convert-to", "pdf", "--outdir", outDir.toString(), source.toString());
            pb.redirectErrorStream(true);
            pb.redirectOutput(work.resolve("soffice.log").toFile());
            Process process = pb.start();
            try {
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    throw new IOException("LibreOffice timed out after " + timeout);
                }
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted during conversion", e);
            }
            Path pdf = outDir.resolve("input.pdf");
            if (process.exitValue() != 0 || !Files.exists(pdf)) {
                String logText = Files.exists(work.resolve("soffice.log"))
                        ? Files.readString(work.resolve("soffice.log"), StandardCharsets.UTF_8).trim() : "";
                throw new IOException("LibreOffice conversion failed (exit " + process.exitValue() + ")"
                        + (logText.isEmpty() ? "" : ": " + abbreviate(logText)));
            }
            return Files.readAllBytes(pdf);
        } finally {
            deleteRecursively(work);
        }
    }

    private static String abbreviate(String s) {
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }

    private static void deleteRecursively(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // best effort
                }
            });
        } catch (IOException ignored) {
            // best effort
        }
    }
}
