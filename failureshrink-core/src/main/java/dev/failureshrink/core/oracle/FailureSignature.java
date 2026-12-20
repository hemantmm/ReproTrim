package dev.failureshrink.core.oracle;

import dev.failureshrink.core.execution.Execution;
import dev.failureshrink.core.model.Artifact;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class FailureSignature {
    private static final String NAME = "[\\p{L}_$][\\p{L}\\p{N}_$]*";
    private static final Pattern TYPE = Pattern.compile(NAME + "(?:\\." + NAME + ")*");
    private static final Pattern HEADER = Pattern.compile(
            "^\\h*(?:Exception in thread \"[^\"]+\"\\h+|Caused by:\\h+)?(" + TYPE + ")(?::.*|\\h*)$");
    private static final Pattern FRAME = Pattern.compile("^\\h*(?:at\\h+.+|File\\h+\".+\", line\\h+.+)$");
    private record Rule(String name, String description, Predicate<Execution> matches) {}
    private final List<Rule> rules;

    private FailureSignature(List<Rule> rules) {
        if (rules.isEmpty()) throw new IllegalArgumentException("Configure at least one failure.match condition.");
        this.rules = List.copyOf(rules);
    }

    public record Conditions(String exceptionType, String message, String messageRegex, String stackTraceFrame,
                             Integer exitCode, String stdoutRegex, String stderrRegex) {}

    public static FailureSignature configured(Conditions conditions) {
        var rules = new ArrayList<Rule>();
        String type = conditions.exceptionType();
        if (type != null) {
            if (!TYPE.matcher(type).matches()) throw new IllegalArgumentException("Invalid exception_type.");
            rules.add(new Rule("exception_type", type, e -> lines(e).anyMatch(line -> {
                var header = HEADER.matcher(line);
                return header.matches() && (header.group(1).equals(type)
                        || (!type.contains(".") && header.group(1).endsWith("." + type)));
            })));
        }
        if (conditions.exitCode() != null) {
            int code = conditions.exitCode();
            if (code == 0) throw new IllegalArgumentException("exit_code must describe a nonzero exit.");
            rules.add(exitRule(code));
        }
        if (conditions.message() != null) {
            String msg = required("message", conditions.message());
            rules.add(new Rule("message", digest(msg), e -> e.stdout().contains(msg) || e.stderr().contains(msg)));
        }
        if (conditions.stackTraceFrame() != null) {
            String frame = required("stack_trace_frame", conditions.stackTraceFrame());
            rules.add(new Rule("stack_trace_frame", digest(frame), e -> lines(e)
                    .anyMatch(s -> FRAME.matcher(s).matches() && s.contains(frame))));
        }
        addRegex(rules, "message_regex", conditions.messageRegex(), true, true);
        addRegex(rules, "stdout_regex", conditions.stdoutRegex(), true, false);
        addRegex(rules, "stderr_regex", conditions.stderrRegex(), false, true);
        return new FailureSignature(rules);
    }

    public static FailureSignature infer(Execution e) {
        if (e.status() != Execution.Status.COMPLETED || e.exitCode() == 0 || e.truncated())
            throw new IllegalArgumentException("Inference requires a complete nonzero execution.");
        var headers = diagnosticHeaders(e);
        if (headers.size() != 1)
            throw new IllegalArgumentException("No unique exception header. Configure failure.match or --stderr-regex.");
        String header = headers.keySet().iterator().next();
        return new FailureSignature(List.of(exitRule(e.exitCode()), new Rule("exception_header",
                headers.get(header) + " " + digest(header), r -> diagnosticHeaders(r).keySet().equals(Set.of(header)))));
    }

    private static Map<String,String> diagnosticHeaders(Execution e) {
        var headers = new LinkedHashMap<String,String>();
        lines(e).forEach(line -> {
            var match = HEADER.matcher(line);
            if (match.matches() && (match.group(1).endsWith("Exception") || match.group(1).endsWith("Error")))
                headers.put(line.strip(), match.group(1));
        });
        return headers;
    }

    public Decision classify(Execution e) {
        Decision early = preliminary(e);
        if (early != null) return early;
        for (Rule rule : rules) {
            if (!rule.matches().test(e)) return new Decision(TestOutcome.DIFFERENT_FAILURE, "Missing " + rule.name());
        }
        return new Decision(TestOutcome.TARGET_FAILURE, "All signature conditions matched");
    }

    /** Returns null only for complete nonzero results that require signature matching. */
    public static Decision preliminary(Execution e) {
        if (e.status() == Execution.Status.TIMEOUT) return new Decision(TestOutcome.TIMEOUT, "Command exceeded timeout");
        if (e.status() == Execution.Status.EXECUTION_ERROR)
            return new Decision(TestOutcome.EXECUTION_ERROR, "Could not start command or capture output");
        if (e.exitCode() == 0) return new Decision(TestOutcome.SUCCESS, "Command exited zero");
        if (e.truncated()) return new Decision(TestOutcome.INCONCLUSIVE, "Output exceeded capture limit");
        return null;
    }

    public Map<String,String> description() {
        var result = new LinkedHashMap<String,String>();
        rules.forEach(r -> result.put(r.name(), r.description()));
        return Collections.unmodifiableMap(result);
    }

    private static Rule exitRule(int code) {
        return new Rule("exit_code", String.valueOf(code), e -> e.exitCode() == code);
    }
    private static java.util.stream.Stream<String> lines(Execution e) {
        return java.util.stream.Stream.concat(e.stdout().lines(), e.stderr().lines());
    }
    private static String required(String name, String value) {
        if (value.isBlank()) throw new IllegalArgumentException(name + " must contain text.");
        return value;
    }
    private static String digest(String text) {
        return "sha256=" + new Artifact(text.getBytes(StandardCharsets.UTF_8)).id();
    }
    private static void addRegex(List<Rule> rules, String name, String source, boolean stdout, boolean stderr) {
        if (source == null) return;
        Pattern pattern = Pattern.compile(required(name, source), Pattern.MULTILINE);
        if (pattern.matcher("").find()) throw new IllegalArgumentException(name + " must not match empty output.");
        rules.add(new Rule(name, digest(source), e -> (stdout && pattern.matcher(e.stdout()).find())
                || (stderr && pattern.matcher(e.stderr()).find())));
    }
}
