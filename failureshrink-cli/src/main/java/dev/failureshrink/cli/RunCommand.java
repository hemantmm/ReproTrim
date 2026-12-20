package dev.failureshrink.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import dev.failureshrink.core.engine.ReductionEngine;
import dev.failureshrink.core.execution.CommandTemplate;
import dev.failureshrink.core.oracle.FailureSignature;
import dev.failureshrink.core.oracle.FailureSignature.Conditions;
import dev.failureshrink.core.reducer.json.JsonInput;
import dev.failureshrink.core.verification.Policy;
import picocli.CommandLine.*;
import java.io.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Callable;

@Command(name="run", mixinStandardHelpOptions=true, description="Verify a failure, reduce its JSON input, and save the verified result.")
final class RunCommand implements Callable<Integer> {
    @Spec Model.CommandSpec spec;
    @Parameters(index="0", arity="0..1", paramLabel="INPUT", description="Original JSON file.") Path input;
    @Option(names="--test", paramLabel="COMMAND", description="Executable and arguments containing {input}.") String test;
    @Option(names="--config", description="YAML configuration file.") Path config;
    @Option(names="--timeout", paramLabel="SECONDS", description="Timeout per execution (default 15).") Integer timeout;
    @Option(names="--max-executions", description="Total budget including baseline and final (default 5000).") Integer budget;
    @Option(names="--repetitions", description="Runs per evaluation (default 2).") Integer repetitions;
    @Option(names="--minimum-matches", description="Minimum baseline matches (default all repetitions).") Integer minimum;
    @Option(names="--output", paramLabel="DIR", description="New result directory (default failure-shrink-output).") Path output;
    @Option(names="--filename", description="Reduced filename inside the result directory (default reduced.json).") String filename;
    @Option(names="--no-primitives", description="Reduce arrays and objects only.") boolean structuralOnly;
    @Option(names="--exception-type", description="Match a diagnostic exception type.") String type;
    @Option(names="--stderr-regex", description="Match a Java regex on stderr.") String stderr;
    @Option(names="--stdout-regex", description="Match a Java regex on stdout.") String stdout;
    @Option(names="--exit-code", description="Require this nonzero exit code.") Integer exit;
    @Option(names="--verbose", description="Display each execution's outcome and reason.") boolean verbose;

    record Settings(Path source, CommandTemplate command, Duration timeout, int budget, Policy policy,
                    FailureSignature signature, boolean primitives, Path destination, String filename) {}

    public Integer call() {
        PrintWriter err = spec.commandLine().getErr();
        try {
            var settings = settings();
            JsonInput original;
            try {
                original = JsonInput.parse(Files.readAllBytes(settings.source()));
            } catch (JsonProcessingException e) {
                err.println("Invalid input JSON at " + position(e));
                return 2;
            }
            return new ShrinkRun(settings, spec.commandLine().getOut(), verbose).execute(original);
        } catch (ReductionEngine.BaselineFailure e) {
            err.println(e.getMessage() + ". Check the command and configure failure.match if needed.");
            return 3;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            err.println("Run interrupted.");
            return 130;
        } catch (IllegalArgumentException e) {
            err.println("Invalid settings: " + e.getMessage());
            return 2;
        } catch (IOException e) {
            err.println("I/O error: " + e.getMessage());
            return 5;
        }
    }

    private Settings settings() throws IOException {
        Path cwd = Path.of("").toAbsolutePath();
        Path base = config == null ? cwd : config.toAbsolutePath().getParent();
        Config c;
        try {
            c = Config.load(config);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid YAML configuration at " + position(e) + ": " + e.getOriginalMessage(), e);
        }
        if (input == null && c.input() == null) throw new IllegalArgumentException("Provide an input file.");
        Path source = input == null ? base.resolve(c.input()) : cwd.resolve(input);
        if (!Files.isRegularFile(source)) throw new IllegalArgumentException("Input must be a regular JSON file.");
        String command = first(test, c.execution().command());
        if (command == null) throw new IllegalArgumentException("Provide --test or execution.command.");
        var template = CommandTemplate.parse(command, test == null ? base : cwd);
        int seconds = first(timeout, c.execution().timeoutSeconds(), 15);
        if (seconds < 1) throw new IllegalArgumentException("Timeout must be positive seconds.");
        int runs = first(repetitions, c.verification().repetitions(), 2);
        var policy = new Policy(runs, first(minimum, c.verification().minimumMatches(), runs));
        int max = first(budget, c.reduction().maxExecutions(), 5000);
        if (max < 2L * runs) throw new IllegalArgumentException("Budget must cover baseline and final repetitions.");
        Path dest = output != null ? cwd.resolve(output) : c.output().directory() != null
                ? base.resolve(c.output().directory()) : cwd.resolve("failure-shrink-output");
        dest = dest.toAbsolutePath().normalize();
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("Output already exists. Choose a new directory with --output.");
        String name = first(filename, c.output().filename(), "reduced.json");
        if (name.isBlank() || name.contains("/") || name.contains("\\") || name.chars().anyMatch(Character::isISOControl)
                || Set.of(".", "..", "report.md", "result.json", "executions").contains(name.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("Choose a single, non-reserved output filename.");
        return new Settings(source.toRealPath(), template, Duration.ofSeconds(seconds), max, policy,
                signature(c.failure()), !structuralOnly && first(c.reduction().primitives(), true), dest, name);
    }

    private FailureSignature signature(Config.Failure section) {
        if (section == null && type == null && exit == null && stdout == null && stderr == null) return null;
        var c = section == null ? new Conditions(null,null,null,null,null,null,null) : section.match();
        return FailureSignature.configured(new Conditions(first(type,c.exceptionType()), c.message(), c.messageRegex(),
                c.stackTraceFrame(), first(exit,c.exitCode()), first(stdout,c.stdoutRegex()), first(stderr,c.stderrRegex())));
    }

    private static String position(JsonProcessingException e) {
        var loc = e.getLocation();
        return loc == null ? "unknown location" : "line " + loc.getLineNr() + ", column " + loc.getColumnNr();
    }
    @SafeVarargs private static <T> T first(T... values) {
        for (T value : values) if (value != null) return value;
        return null;
    }
}
