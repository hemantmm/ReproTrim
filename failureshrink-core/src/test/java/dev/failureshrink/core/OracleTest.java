package dev.failureshrink.core;

import dev.failureshrink.core.execution.Execution;
import dev.failureshrink.core.model.Artifact;
import dev.failureshrink.core.oracle.*;
import dev.failureshrink.core.verification.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.failureshrink.core.oracle.TestOutcome.*;

class OracleTest {
    static Execution completed(int exit, String stdout, String stderr) {
        return new Execution(Execution.Status.COMPLETED, exit, 1, stdout, stderr, false);
    }
    static final Execution FAILURE = completed(2, "order 12", "pkg.OrderException: bad id\n at X.run(Order.java:3)");
    static final Artifact INPUT = new Artifact(new byte[]{1});
    static final Execution PASS = completed(0, "", "");

    @Test void allConditionsMustMatch() {
        var sig = FailureSignature.configured(new FailureSignature.Conditions("OrderException", "bad id",
                "bad\\s+id", "Order.java:3", 2, "order \\d+", "^pkg\\.OrderException"));
        assertEquals(TARGET_FAILURE, sig.classify(FAILURE).outcome());
        assertEquals(DIFFERENT_FAILURE, sig.classify(completed(2, "order 12", "OtherException: bad id")).outcome());
        assertEquals(DIFFERENT_FAILURE, sig.classify(completed(2, "", FAILURE.stderr())).outcome());
        assertEquals(DIFFERENT_FAILURE, sig.classify(completed(1, FAILURE.stdout(), FAILURE.stderr())).outcome());
        assertEquals(DIFFERENT_FAILURE, sig.classify(completed(2, FAILURE.stdout(), FAILURE.stderr().replace(" at ", " log "))).outcome());
        assertEquals(SUCCESS, sig.classify(PASS).outcome());
        assertEquals(TIMEOUT, sig.classify(Execution.abnormal(Execution.Status.TIMEOUT, 0)).outcome());
        assertEquals(EXECUTION_ERROR, sig.classify(Execution.abnormal(Execution.Status.EXECUTION_ERROR, 0)).outcome());
        assertEquals(INCONCLUSIVE, sig.classify(new Execution(Execution.Status.COMPLETED, 2, 1, "", "", true)).outcome());
    }

    @Test void inferenceRequiresAnUnambiguousObservedHeaderAndPreservesItsMessage() {
        var inferred = FailureSignature.infer(FAILURE);
        assertEquals(TARGET_FAILURE, inferred.classify(FAILURE).outcome());
        assertEquals(DIFFERENT_FAILURE, inferred.classify(completed(2, "", "pkg.OrderException: another")).outcome());
        assertThrows(IllegalArgumentException.class, () -> FailureSignature.infer(completed(2, "", "exit 2")));
        assertThrows(IllegalArgumentException.class, () -> FailureSignature.infer(completed(2, "", "AError: x\nBError: y")));
        assertEquals(DIFFERENT_FAILURE, inferred.classify(completed(2, "", FAILURE.stderr() + "\nOtherError: wrapper")).outcome());
        assertFalse(inferred.description().toString().contains("bad id"));
    }

    @Test void repeatsThroughMissesButNeverAcceptsAnUnknown() throws Exception {
        var sequence = new ArrayDeque<>(List.of(PASS, FAILURE, FAILURE, FAILURE,
                Execution.abnormal(Execution.Status.TIMEOUT, 0), FAILURE));
        var log = new ArrayList<Attempt>();
        var verifier = new Verifier((a,p) -> sequence.remove(), null, 6, log::add);
        var policy = new Policy(3, 2);
        Verification baseline = verifier.verify(INPUT, null, policy, "baseline");
        assertTrue(baseline.accepted());
        assertEquals(2, baseline.matches());
        Verification next = verifier.verify(INPUT, null, policy, "candidate");
        assertTrue(next.inconclusive());
        assertFalse(next.accepted());
        assertEquals(6, log.size());
        assertThrows(IllegalStateException.class, () -> verifier.verify(INPUT, null, policy, "final"));
    }
}
