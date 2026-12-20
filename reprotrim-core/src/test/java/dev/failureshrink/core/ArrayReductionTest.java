package dev.failureshrink.core;

import dev.failureshrink.core.engine.*;
import dev.failureshrink.core.execution.*;
import dev.failureshrink.core.reducer.collection.Chunks;
import dev.failureshrink.core.reducer.json.*;
import dev.failureshrink.core.verification.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArrayReductionTest {
    static final ReductionEngine.Progress QUIET = new ReductionEngine.Progress() {
        public void baseline(Verification v) {}
        public void accepted(ReductionEngine.Step step) { assertTrue(step.evidence().accepted()); }
    };
    @Test void chunksReachAllSingletonsIncludingRemainder() {
        var ranges = Chunks.removals(5).toList();
        assertEquals(new Chunks.Range(0,5), ranges.getFirst());
        for (int i = 0; i < 5; i++) assertTrue(ranges.contains(new Chunks.Range(i,i+1)));
        assertTrue(Chunks.removals(0).findAny().isEmpty());
    }

    @Test void reduces512ElementsToPairWithActualProcess() throws Exception {
        var example = Path.of("../examples/basic-json");
        var original = JsonInput.parse(Files.readAllBytes(example.resolve("failing.json")));
        var executor = new LocalExecutor(CommandTemplate.parse("python3 reproduce.py {input}", example), Duration.ofSeconds(5));
        var verifier = new Verifier(executor, null, 200, a -> {});
        var engine = new ReductionEngine<>(JsonInput::artifact, new JsonReducer()::proposals);
        var result = engine.reduce(original, verifier, new Policy(1,1), QUIET);
        assertEquals("[17,231]", result.value().tree().toString());
        assertEquals(512, original.tree().size());
        assertEquals(ReductionEngine.Stop.FIXED_POINT, result.stop());
        assertTrue(verifier.verify(result.value().artifact(), null, result.policy(), "final").accepted());
    }

    @Test void reservesFinalBatchAndRequiresObservedBaselineRate() throws Exception {
        var verifier = new Verifier((a,p) -> OracleTest.FAILURE, null, 6, a -> {});
        var engine = new ReductionEngine<>(JsonInput::artifact, new JsonReducer()::proposals);
        var original = JsonInput.parse("[1,2]".getBytes());
        var result = engine.reduce(original, verifier, new Policy(3,1), QUIET);
        assertEquals(ReductionEngine.Stop.EXECUTION_BUDGET, result.stop());
        assertEquals(3, result.policy().minimumMatches());
        assertEquals(3, verifier.remaining());
        assertEquals(List.of(), result.steps());
        assertSame(original, result.value());
    }

    @Test void inconclusiveNeighborsPreventMinimalityClaimAndAreNeverAccepted() throws Exception {
        var original = JsonInput.parse("[13]".getBytes());
        var verifier = new Verifier((a,p) -> a.id().equals(original.artifact().id()) ? OracleTest.FAILURE
                : Execution.abnormal(Execution.Status.TIMEOUT, System.nanoTime()), null, 20, a -> {});
        var engine = new ReductionEngine<>(JsonInput::artifact, new JsonReducer()::proposals);
        var result = engine.reduce(original, verifier, new Policy(1,1), QUIET);
        assertEquals(ReductionEngine.Stop.INCONCLUSIVE_NEIGHBORS, result.stop());
        assertSame(original, result.value());
        assertTrue(result.steps().isEmpty());
    }

    @Test void refusesToGenerateAnythingAfterPassingBaseline() throws Exception {
        var verifier = new Verifier((a,p) -> OracleTest.PASS, null, 5, a -> {});
        var engine = new ReductionEngine<JsonInput>(JsonInput::artifact, a -> { throw new AssertionError(); });
        assertThrows(ReductionEngine.BaselineFailure.class, () -> engine.reduce(JsonInput.parse("[]".getBytes()),
                verifier, new Policy(1,1), QUIET));
        assertEquals(1, verifier.used());
    }
}
