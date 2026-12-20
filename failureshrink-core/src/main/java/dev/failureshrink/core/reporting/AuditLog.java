package dev.failureshrink.core.reporting;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.failureshrink.core.verification.*;
import java.io.*;
import java.nio.file.*;
import java.util.Map;

public final class AuditLog implements Verifier.Listener, AutoCloseable {
    private final ObjectMapper json = new ObjectMapper();
    private final BufferedWriter attempts;
    private final BufferedWriter evaluations;

    public AuditLog(Path directory) throws IOException {
        Files.createDirectory(directory);
        attempts = Files.newBufferedWriter(directory.resolve("attempts.jsonl"));
        try {
            evaluations = Files.newBufferedWriter(directory.resolve("evaluations.jsonl"));
        } catch (IOException e) {
            attempts.close();
            throw e;
        }
    }

    @Override public void record(Attempt attempt) throws IOException {
        line(attempts, attempt);
    }
    @Override public void evaluated(String phase, String id, Verification verification) throws IOException {
        line(evaluations, Map.of("phase", phase, "candidateId", id, "verification", verification));
    }
    private void line(BufferedWriter writer, Object record) throws IOException {
        writer.write(json.writeValueAsString(record));
        writer.newLine();
        writer.flush();
    }
    @Override public void close() throws IOException {
        try (attempts; evaluations) { /* close both even if one fails */ }
    }
}
