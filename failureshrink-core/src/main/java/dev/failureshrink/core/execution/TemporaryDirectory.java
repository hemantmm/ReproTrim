package dev.failureshrink.core.execution;

import java.io.IOException;
import java.nio.file.*;

/** Owns a single private directory through ordinary completion and JVM shutdown. */
public final class TemporaryDirectory implements AutoCloseable {
    private final Path path;
    private final Thread hook;

    private TemporaryDirectory(Path path) {
        this.path = path;
        hook = new Thread(() -> {
            try {
                FilesSupport.deleteTree(path);
            } catch (IOException e) {
                System.err.println("Could not clean temporary directory: " + path);
            }
        }, "failure-shrink-temp-cleanup");
        Runtime.getRuntime().addShutdownHook(hook);
    }

    public static TemporaryDirectory create(Path parent) throws IOException {
        Path path = parent == null ? Files.createTempDirectory("failure-shrink-test-")
                : Files.createTempDirectory(parent, ".failure-shrink-");
        try {
            return new TemporaryDirectory(path);
        } catch (IllegalStateException shuttingDown) {
            FilesSupport.deleteTree(path);
            throw shuttingDown;
        }
    }

    public Path path() { return path; }
    public void close() throws IOException {
        try {
            if (Runtime.getRuntime().removeShutdownHook(hook)) FilesSupport.deleteTree(path);
        } catch (IllegalStateException shuttingDown) {
            // The registered shutdown hook now owns cleanup.
        }
    }
}
