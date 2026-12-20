package dev.failureshrink.core.verification;

import dev.failureshrink.core.oracle.TestOutcome;
import java.util.List;
import java.util.Map;
import java.util.EnumMap;

public record Verification(int firstExecution, int executions, int minimumMatches,
                           Map<TestOutcome,Integer> counts, boolean inconclusive, boolean accepted) {
    public static Verification summarize(List<Attempt> attempts, Policy policy) {
        var counts = new EnumMap<TestOutcome,Integer>(TestOutcome.class);
        for (var outcome : TestOutcome.values()) counts.put(outcome, 0);
        for (Attempt attempt : attempts) counts.merge(attempt.outcome(), 1, Integer::sum);
        boolean uncertain = attempts.size() != policy.repetitions() || counts.get(TestOutcome.INCONCLUSIVE) != 0
                || counts.get(TestOutcome.TIMEOUT) != 0 || counts.get(TestOutcome.EXECUTION_ERROR) != 0;
        return new Verification(attempts.isEmpty() ? 0 : attempts.getFirst().number(), attempts.size(),
                policy.minimumMatches(), Map.copyOf(counts), uncertain,
                !uncertain && counts.get(TestOutcome.TARGET_FAILURE) >= policy.minimumMatches());
    }
    public int matches() { return counts.get(TestOutcome.TARGET_FAILURE); }
}
