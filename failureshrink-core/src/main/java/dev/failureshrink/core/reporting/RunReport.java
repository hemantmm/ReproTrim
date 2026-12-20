package dev.failureshrink.core.reporting;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.failureshrink.core.engine.ReductionEngine;
import dev.failureshrink.core.verification.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public record RunReport(int schemaVersion, String sourceFilename, String reducedFilename, Sizes original,
                        Sizes finalCandidate, double byteReductionPercent, Map<String,String> signature,
                        Policy configuredPolicy, Verification baseline, Verification finalVerification,
                        ReductionEngine.Stop stop, int totalExecutions, int candidateExecutions, int executionBudget,
                        long timeoutSeconds, long durationMillis, boolean primitiveReduction,
                        List<ReductionEngine.Step> acceptedReductions, String reproductionCommand,
                        List<String> limitations) {
    public record Sizes(int bytes, long jsonNodes, String sha256) {}

    public void write(Path directory) throws IOException {
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(directory.resolve("result.json").toFile(), this);
        var report = new StringBuilder("# FailureShrink reproduction report\n\n");
        report.append("Final verification **").append(finalVerification.accepted() ? "passed" : "failed")
                .append("** (").append(finalVerification.matches()).append("/").append(finalVerification.executions())
                .append(" matches, required ").append(finalVerification.minimumMatches()).append(").\n\n");
        report.append("| Measurement | Original | Final candidate |\n|---|---:|---:|\n")
                .append("| File bytes | ").append(original.bytes()).append(" | ").append(finalCandidate.bytes()).append(" |\n")
                .append("| JSON nodes | ").append(original.jsonNodes()).append(" | ").append(finalCandidate.jsonNodes()).append(" |\n\n")
                .append(String.format(Locale.ROOT, "Byte reduction **%.2f%%**.%n%n", byteReductionPercent))
                .append("Baseline matches ").append(baseline.matches()).append("/").append(baseline.executions()).append(".\n\n")
                .append("Signature (all required)\n\n");
        signature.forEach((key,value) -> report.append("- ").append(key).append(" `").append(value).append("`\n"));
        report.append("\n| Final outcome | Runs |\n|---|---:|\n");
        for (var entry : new TreeMap<>(finalVerification.counts()).entrySet())
            report.append("| ").append(entry.getKey()).append(" | ").append(entry.getValue()).append(" |\n");
        report.append("\nStop reason `").append(stop).append("`. ")
                .append(candidateExecutions).append(" candidate executions, ").append(totalExecutions)
                .append(" total of ").append(executionBudget).append(" allowed. Elapsed ").append(durationMillis)
                .append(" ms. Per-command timeout ").append(timeoutSeconds).append(" s.\n\n");
        if (reproductionCommand != null)
            report.append("## Reproduce\n\nRun this command in a fresh working directory with the same environment. ")
                    .append("Supply any indicated argument variables from the original invocation.\n\n    ")
                    .append(reproductionCommand).append("\n\n");
        report.append("## Limits\n\n");
        limitations.forEach(s -> report.append("- ").append(s).append("\n"));
        report.append("\nSee `executions/attempts.jsonl` and `executions/evaluations.jsonl` for per-run decisions and batch counts.\n");
        Files.writeString(directory.resolve("report.md"), report.toString());
    }
}
