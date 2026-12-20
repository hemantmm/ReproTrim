package dev.failureshrink.core.execution;

public record Execution(Status status, Integer exitCode, long durationMillis,
                        String stdout, String stderr, boolean truncated) {
    public enum Status { COMPLETED, TIMEOUT, EXECUTION_ERROR }

    public static Execution abnormal(Status status, long started) {
        return new Execution(status, null, (System.nanoTime() - started) / 1_000_000, "", "", false);
    }
}
