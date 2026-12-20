package dev.failureshrink.cli;

import dev.failureshrink.core.engine.ReductionEngine;
import dev.failureshrink.core.execution.*;
import dev.failureshrink.core.reducer.json.*;
import dev.failureshrink.core.reporting.*;
import dev.failureshrink.core.verification.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class ShrinkRun {
    private final RunCommand.Settings settings;
    private final PrintWriter out;
    private final boolean verbose;

    ShrinkRun(RunCommand.Settings settings, PrintWriter out, boolean verbose) {
        this.settings = settings;
        this.out = out;
        this.verbose = verbose;
    }

    int execute(JsonInput original) throws IOException, InterruptedException, ReductionEngine.BaselineFailure {
        Path destination = settings.destination();
        Files.createDirectories(destination.getParent());
        long start = System.nanoTime();
        try (var workspace = TemporaryDirectory.create(destination.getParent())) {
            Path stage = workspace.path();
            RunReport report;
            try (var log = new AuditLog(stage.resolve("executions"))) {
                var verifier = new Verifier(new LocalExecutor(settings.command(), settings.timeout()),
                        settings.signature(), settings.budget(), listener(log));
                var engine = new ReductionEngine<>(JsonInput::artifact, new JsonReducer(settings.primitives())::proposals);
                var result = engine.reduce(original, verifier, settings.policy(), progress(verifier));
                JsonInput best = result.value();
                Verification finalCheck;
                // A test may create sidecars next to its input. Publish only the verified file.
                try (var finalDirectory = TemporaryDirectory.create(destination.getParent())) {
                    Path stagedFile = Files.write(finalDirectory.path().resolve(settings.filename()), best.artifact().bytes(),
                            StandardOpenOption.CREATE_NEW);
                    finalCheck = verifier.verify(best.artifact(), stagedFile, result.policy(), "final");
                    if (finalCheck.accepted()) Files.move(stagedFile, stage.resolve(settings.filename()));
                }
                report = report(original, result, verifier, finalCheck, start);
                report.write(stage);
            }
            // Stage and destination are siblings. Publish with no REPLACE_EXISTING, after closing all writers.
            Files.move(stage, destination);
            out.printf(Locale.ROOT, "Original: %d bytes, %d nodes%nFinal candidate: %d bytes, %d nodes%nByte reduction: %.2f%%%n",
                    report.original().bytes(), report.original().jsonNodes(), report.finalCandidate().bytes(),
                    report.finalCandidate().jsonNodes(), report.byteReductionPercent());
            out.printf("Final verification: %s (%d/%d matches)%nStop: %s | Executions: %d%n",
                    report.finalVerification().accepted() ? "PASSED" : "FAILED", report.finalVerification().matches(),
                    report.finalVerification().executions(), report.stop(), report.totalExecutions());
            if (report.finalVerification().accepted())
                out.println("Saved: " + destination.resolve(settings.filename()));
            out.println("Report: " + destination.resolve("report.md"));
            return report.finalVerification().accepted() ? 0 : 4;
        }
    }

    private Verifier.Listener listener(AuditLog log) {
        return new Verifier.Listener() {
            public void record(Attempt attempt) throws IOException {
                log.record(attempt);
                if (verbose || !attempt.phase().equals("candidate") || attempt.number() % 50 == 0)
                    out.printf("[%d/%d] %s %s — %s%n", attempt.number(), settings.budget(), attempt.phase(),
                            attempt.outcome(), attempt.reason());
            }
            public void evaluated(String phase, String candidateId, Verification evidence) throws IOException {
                log.evaluated(phase, candidateId, evidence);
            }
        };
    }

    private ReductionEngine.Progress progress(Verifier verifier) {
        return new ReductionEngine.Progress() {
            public void baseline(Verification v) {
                if (verifier.signature() != null) out.println("Original signature (AND): " + verifier.signature().description());
                out.printf("Baseline: %d/%d matches%n", v.matches(), v.executions());
            }
            public void accepted(ReductionEngine.Step step) {
                out.printf("[%d] Accepted: %s -> %d bytes (%d/%d matches)%n", verifier.used(), step.operation(),
                        step.bytes(), step.evidence().matches(), step.evidence().executions());
            }
        };
    }

    private RunReport report(JsonInput original, ReductionEngine.Result<JsonInput> result, Verifier verifier,
                             Verification finalCheck, long start) {
        var best = result.value();
        var limits = List.of(
                "A fixed point describes the supported edits tested in the last pass. Global minimality is unproven.",
                "Budgets and inconclusive neighbors can end a run before local minimality is established.",
                "Repeated observations apply to this environment and sample. Flaky failures can change on replay.",
                "Each command ran in a fresh working directory. The final file was verified before publication.",
                "Captured output is capped at 65536 bytes per stream. Raw output and environment values are omitted.");
        String filename = finalCheck.accepted() ? settings.filename() : null;
        return new RunReport(1, settings.source().getFileName().toString(), filename, sizes(original), sizes(best),
                100.0 * (original.artifact().size() - (long)best.artifact().size()) / original.artifact().size(),
                verifier.signature().description(), settings.policy(), result.baseline(), finalCheck, result.stop(),
                verifier.used(), verifier.used() - result.baseline().executions() - finalCheck.executions(),
                settings.budget(), settings.timeout().toSeconds(), (System.nanoTime()-start)/1_000_000,
                settings.primitives(), result.steps(), filename == null ? null :
                ReplayCommand.render(settings.command(), settings.destination().resolve(filename)), limits);
    }
    private static RunReport.Sizes sizes(JsonInput input) {
        return new RunReport.Sizes(input.artifact().size(), input.nodes(), input.artifact().id());
    }
}
