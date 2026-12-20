package dev.failureshrink.core.execution;

import dev.failureshrink.core.model.Artifact;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

public final class LocalExecutor implements TestExecutor {
    public static final int OUTPUT_LIMIT = 64 * 1024;
    private final CommandTemplate command;
    private final Duration timeout;

    public LocalExecutor(CommandTemplate command, Duration timeout) {
        if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("Timeout must be positive.");
        this.command = command;
        this.timeout = timeout;
    }

    @Override public Execution execute(Artifact input, Path stagedFile) throws IOException, InterruptedException {
        try (var workspace = TemporaryDirectory.create(null)) {
            Path cwd = workspace.path();
            Path file = stagedFile == null ? Files.write(cwd.resolve("input.json"), input.bytes()) : stagedFile;
            if (!intact(file, input)) throw new IOException("Verification file differs from the candidate.");
            Execution result = run(cwd, file);
            if (!intact(file, input)) throw new IOException("The test command modified its input.");
            return result;
        }
    }

    private static boolean intact(Path file, Artifact input) throws IOException {
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) == input.size()
                && input.contains(Files.readAllBytes(file));
    }

    private Execution run(Path cwd, Path file) throws IOException, InterruptedException {
        long start = System.nanoTime();
        long deadline = start + timeout.toNanos();
        Process p;
        try {
            p = new ProcessBuilder(command.expand(file)).directory(cwd.toFile()).start();
        } catch (IOException e) {
            return Execution.abnormal(Execution.Status.EXECUTION_ERROR, start);
        }
        Set<ProcessHandle> children = ConcurrentHashMap.newKeySet();
        Thread cleanup = new Thread(() -> terminate(p, children), "failure-shrink-cleanup");
        boolean registered = false;
        try {
            Runtime.getRuntime().addShutdownHook(cleanup);
            registered = true;
            p.getOutputStream().close();
            Future<Capture> out = drain(p.getInputStream());
            Future<Capture> err = drain(p.getErrorStream());
            while (p.isAlive()) {
                try {
                    p.descendants().forEach(children::add);
                } catch (RuntimeException unavailable) {
                    throw new IOException("Cannot supervise test descendants on this host.", unavailable);
                }
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return Execution.abnormal(Execution.Status.TIMEOUT, start);
                p.waitFor(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(20)), TimeUnit.NANOSECONDS);
            }
            Capture stdout = out.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            Capture stderr = err.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (System.nanoTime() - deadline >= 0) return Execution.abnormal(Execution.Status.TIMEOUT, start);
            return new Execution(Execution.Status.COMPLETED, p.exitValue(), (System.nanoTime()-start)/1_000_000,
                    stdout.text(), stderr.text(), stdout.truncated() || stderr.truncated());
        } catch (TimeoutException e) {
            return Execution.abnormal(Execution.Status.TIMEOUT, start);
        } catch (ExecutionException e) {
            return Execution.abnormal(Execution.Status.EXECUTION_ERROR, start);
        } finally {
            terminate(p, children);
            try {
                if (registered) Runtime.getRuntime().removeShutdownHook(cleanup);
            } catch (IllegalStateException shuttingDown) {
                // The registered hook is already responsible for cleanup.
            }
        }
    }

    private static void terminate(Process p, Set<ProcessHandle> children) {
        try {
            if (p.isAlive()) p.descendants().forEach(children::add);
        } catch (RuntimeException unavailable) {
            // Supervision failures are surfaced in run(); still kill every known process.
        }
        for (ProcessHandle child : children) if (child.isAlive()) child.destroyForcibly();
        if (p.isAlive()) p.destroyForcibly();
        try {
            p.waitFor(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private record Capture(String text, boolean truncated) {}

    private static Future<Capture> drain(InputStream stream) {
        var task = new FutureTask<>(() -> {
            try (stream; var output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                boolean truncated = false;
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    int take = Math.min(count, OUTPUT_LIMIT - output.size());
                    output.write(buffer, 0, take);
                    truncated |= take < count;
                }
                return new Capture(output.toString(StandardCharsets.UTF_8), truncated);
            }
        });
        Thread.startVirtualThread(task);
        return task;
    }
}
