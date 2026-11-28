package asm.patchify.loader;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Minimal, dependency-free diagnostics sink for the patch pipeline.
 *
 * <p>Log4j output from inside the game class loader does not always reach the
 * game log (the launcher installs its own logging configuration), so patch
 * failures are additionally written to stderr and appended to
 * {@code <java.io.tmpdir>/sin30-patches.log}. Both channels are always
 * available, which matters because a failed retransform otherwise leaves no
 * trace the operator can read.</p>
 */
final class PatchDiagnostics {
    private static final String LOG_NAME = "sin30-patches.log";

    private PatchDiagnostics() {
    }

    static void record(String stage, String subject, Throwable cause) {
        StringWriter trace = new StringWriter();
        if (cause != null) {
            cause.printStackTrace(new PrintWriter(trace));
        }
        String line = "[sin30] " + stage + " failed: " + subject
                + (cause == null ? "" : " -> " + cause)
                + System.lineSeparator()
                + trace;
        System.err.print(line);
        System.err.flush();
        appendToFile(line);
    }

    static void note(String message) {
        String line = "[sin30] " + message + System.lineSeparator();
        System.err.print(line);
        System.err.flush();
        appendToFile(line);
    }

    static Path logPath() {
        return Path.of(System.getProperty("java.io.tmpdir", "."), LOG_NAME);
    }

    private static void appendToFile(String text) {
        try {
            Path target = Path.of(System.getProperty("java.io.tmpdir", "."), LOG_NAME);
            Files.writeString(target, text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
            // Diagnostics must never break the injection path.
        }
    }
}
