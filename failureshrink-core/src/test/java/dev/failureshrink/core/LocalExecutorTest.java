package dev.failureshrink.core;

import dev.failureshrink.core.execution.*;
import dev.failureshrink.core.model.Artifact;
import java.nio.file.*;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class LocalExecutorTest {
    @TempDir Path tmp;
    Artifact data = new Artifact("[]".getBytes());

    LocalExecutor python(String program, Duration timeout, String... extra) {
        var args = new java.util.ArrayList<>(List.of("python3", "-c", program, "{input}"));
        args.addAll(List.of(extra));
        return new LocalExecutor(new CommandTemplate(args), timeout);
    }

    @Test void capturesBothPipesAndUsesIndependentDirectories() throws Exception {
        var runner = python("import os,sys; print(os.getcwd()); print('bad',file=sys.stderr); sys.exit(3)", Duration.ofSeconds(5));
        var a = runner.execute(data, null);
        var b = runner.execute(data, null);
        assertEquals(3, a.exitCode());
        assertEquals("bad", a.stderr().strip());
        assertNotEquals(a.stdout(), b.stdout());
        assertFalse(Files.exists(Path.of(a.stdout().strip())));
    }

    @Test void outputIsBoundedAndInvalidCommandIsClassified() throws Exception {
        var runner = python("print('x'*200000)", Duration.ofSeconds(5));
        var output = runner.execute(data, null);
        assertTrue(output.truncated());
        assertEquals(LocalExecutor.OUTPUT_LIMIT, output.stdout().length());
        var invalid = new LocalExecutor(new CommandTemplate(List.of("no-such-failureshrink-command", "{input}")), Duration.ofSeconds(1));
        assertEquals(Execution.Status.EXECUTION_ERROR, invalid.execute(data, null).status());
    }

    private LocalExecutor withChild(Path marker, Duration timeout) {
        return python("""
                import subprocess, sys, time, pathlib
                child = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(60)'])
                pathlib.Path(sys.argv[2]).write_text(str(child.pid))
                time.sleep(60)
                """, timeout, marker.toString());
    }

    private void assertChildExited(Path marker) throws Exception {
        var pid = Long.parseLong(Files.readString(marker));
        for (int i = 0; i < 100 && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false); i++)
            Thread.sleep(20);
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
    }

    @Test void timeoutTerminatesChild() throws Exception {
        var marker = tmp.resolve("pid");
        assertEquals(Execution.Status.TIMEOUT, withChild(marker, Duration.ofSeconds(1)).execute(data, null).status());
        assertChildExited(marker);
    }

    @Test void interruptionCleansUpProcessTree() throws Exception {
        var marker = tmp.resolve("pid");
        var runner = withChild(marker, Duration.ofSeconds(30));
        var interrupted = new CompletableFuture<Boolean>();
        var thread = Thread.startVirtualThread(() -> {
            try {
                runner.execute(data, null);
                interrupted.complete(false);
            } catch (InterruptedException e) {
                interrupted.complete(true);
            } catch (Exception e) {
                interrupted.completeExceptionally(e);
            }
        });
        for (int i = 0; i < 200 && !Files.exists(marker); i++) Thread.sleep(10);
        Thread.sleep(80);
        thread.interrupt();
        assertTrue(interrupted.get(5, TimeUnit.SECONDS));
        assertChildExited(marker);
    }

    @Test void placeholderIsOneLiteralArgument() {
        var cmd = CommandTemplate.parse("prog 'a b' \"\" --file={input} '|'", tmp);
        var file = tmp.resolve("x ; echo").toAbsolutePath();
        assertEquals(List.of("prog", "a b", "", "--file="+file, "|"), cmd.expand(file));
        assertThrows(IllegalArgumentException.class, () -> CommandTemplate.parse("prog 'oops", tmp));
    }
}
