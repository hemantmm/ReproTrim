package dev.failureshrink.core.verification;

import dev.failureshrink.core.execution.*;
import dev.failureshrink.core.model.Artifact;
import dev.failureshrink.core.oracle.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

/** One sequential session, one fixed signature, one budget covering every invocation. */
public final class Verifier {
    @FunctionalInterface public interface Listener {
        void record(Attempt attempt) throws IOException;
        default void evaluated(String phase, String candidateId, Verification evidence) throws IOException {}
    }
    private final TestExecutor executor;
    private final Listener listener;
    private final int limit;
    private int used;
    private FailureSignature signature;

    public Verifier(TestExecutor executor, FailureSignature signature, int limit, Listener listener) {
        if (limit < 1) throw new IllegalArgumentException("Execution budget must be positive.");
        this.executor = executor;
        this.signature = signature;
        this.limit = limit;
        this.listener = listener;
    }
    public int used() { return used; }
    public int remaining() { return limit - used; }
    public FailureSignature signature() { return signature; }

    public Verification verify(Artifact artifact, Path staged, Policy policy, String phase)
            throws IOException, InterruptedException {
        if (remaining() < policy.repetitions()) throw new IllegalStateException("Insufficient execution budget.");
        var attempts = new ArrayList<Attempt>();
        for (int i = 0; i < policy.repetitions(); i++) {
            if (Thread.interrupted()) throw new InterruptedException();
            used++;
            var result = executor.execute(artifact, staged);
            Decision decision = FailureSignature.preliminary(result);
            if (decision == null) {
                if (signature == null) {
                    if (!phase.equals("baseline")) throw new IllegalStateException("Missing baseline signature.");
                    try {
                        signature = FailureSignature.infer(result);
                    } catch (IllegalArgumentException e) {
                        decision = new Decision(TestOutcome.INCONCLUSIVE, e.getMessage());
                    }
                }
                if (decision == null) decision = signature.classify(result);
            }
            var attempt = new Attempt(used, phase, artifact.id(), result.exitCode(), result.durationMillis(),
                    decision.outcome(), decision.reason(), result.truncated());
            listener.record(attempt);
            attempts.add(attempt);
        }
        var evidence = Verification.summarize(attempts, policy);
        listener.evaluated(phase, artifact.id(), evidence);
        return evidence;
    }
}
