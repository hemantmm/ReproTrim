package dev.failureshrink.core.engine;

import dev.failureshrink.core.model.Artifact;
import dev.failureshrink.core.verification.*;
import java.io.IOException;
import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;

public final class ReductionEngine<T> {
    public enum Stop { FIXED_POINT, INCONCLUSIVE_NEIGHBORS, EXECUTION_BUDGET }
    public record Step(String parentId, String candidateId, String operation, int bytes, Verification evidence) {}
    public record Result<T>(T value, Verification baseline, Policy policy, List<Step> steps, Stop stop) {}
    public interface Progress {
        void baseline(Verification verification);
        void accepted(Step step);
    }

    public static final class BaselineFailure extends Exception {
        public final Verification verification;
        public BaselineFailure(Verification verification) {
            super("Original input failed verification: " + verification.counts());
            this.verification = verification;
        }
    }

    private final Function<T,Artifact> snapshot;
    private final Function<T,Stream<Proposal<T>>> proposals;

    public ReductionEngine(Function<T,Artifact> snapshot, Function<T,Stream<Proposal<T>>> proposals) {
        this.snapshot = snapshot;
        this.proposals = proposals;
    }

    public Result<T> reduce(T original, Verifier verifier, Policy policy, Progress progress)
            throws IOException, InterruptedException, BaselineFailure {
        if (verifier.remaining() < 2L * policy.repetitions())
            throw new IllegalArgumentException("Budget must cover the baseline and final verification.");
        var baseline = verifier.verify(snapshot.apply(original), null, policy, "baseline");
        progress.baseline(baseline);
        if (!baseline.accepted()) throw new BaselineFailure(baseline);
        var observed = new Policy(policy.repetitions(), baseline.matches());
        var steps = new ArrayList<Step>();
        T current = original;
        while (true) {
            boolean uncertain = false;
            boolean changed = false;
            try (var stream = proposals.apply(current)) {
                var it = stream.iterator();
                while (it.hasNext()) {
                    if (verifier.remaining() < 2L * observed.repetitions())
                        return new Result<>(current, baseline, observed, List.copyOf(steps), Stop.EXECUTION_BUDGET);
                    var proposal = it.next();
                    var candidate = snapshot.apply(proposal.value());
                    var result = verifier.verify(candidate, null, observed, "candidate");
                    if (result.accepted()) {
                        var step = new Step(snapshot.apply(current).id(), candidate.id(), proposal.operation(),
                                candidate.size(), result);
                        steps.add(step);
                        progress.accepted(step);
                        current = proposal.value();
                        changed = true;
                        break;
                    }
                    uncertain |= result.inconclusive();
                }
            }
            if (!changed) return new Result<>(current, baseline, observed, List.copyOf(steps),
                    uncertain ? Stop.INCONCLUSIVE_NEIGHBORS : Stop.FIXED_POINT);
        }
    }
}
