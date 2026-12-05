package com.docuflow.ocr;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Runs the Tesseract CLI as a child process (no JNI, so a native crash cannot
 * take down the JVM). Framework-free.
 */
public final class TesseractCliOcrEngine implements OcrEngine {

    /** One or more traineddata names joined by '+', e.g. "eng" or "eng+afr". */
    private static final Pattern LANGUAGE = Pattern.compile("[a-z_]{3,10}(\\+[a-z_]{3,10}){0,4}");

    private final String executable;
    private final Duration timeout;
    private final TesseractTsvParser parser = new TesseractTsvParser();

    public TesseractCliOcrEngine(String executable, Duration timeout) {
        this.executable = executable;
        this.timeout = timeout;
    }

    @Override
    public String name() {
        return "tesseract";
    }

    public static boolean isValidLanguage(String language) {
        return language != null && LANGUAGE.matcher(language).matches();
    }

    @Override
    public List<OcrPage> recognise(Path image, int firstPageNumber, String language) throws IOException {
        if (!isValidLanguage(language)) {
            throw new IllegalArgumentException("Invalid OCR language: " + language);
        }
        ProcessBuilder pb = new ProcessBuilder(executable, image.toAbsolutePath().toString(), "stdout",
                "-l", language, "--psm", "3", "tsv");
        pb.redirectErrorStream(false);
        pb.environment().put("OMP_THREAD_LIMIT", "1"); // one job = one core; parallelism comes from the worker pool
        Process process = pb.start();
        // Drain stderr concurrently so a chatty process can never block on a full pipe.
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread errDrainer = Thread.ofVirtual().start(() -> copy(process.getErrorStream(), err));
        byte[] out;
        try (InputStream stdout = process.getInputStream()) {
            out = stdout.readAllBytes();
        }
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new IOException("Tesseract timed out after " + timeout);
            }
            errDrainer.join(1000);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for Tesseract", e);
        }
        if (process.exitValue() != 0) {
            String msg = err.toString(StandardCharsets.UTF_8).trim();
            throw new IOException("Tesseract exited with " + process.exitValue() + (msg.isEmpty() ? "" : ": " + msg));
        }
        return parser.parse(new String(out, StandardCharsets.UTF_8), firstPageNumber);
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) {
        try (in) {
            in.transferTo(out);
        } catch (IOException ignored) {
            // process ended
        }
    }
}
