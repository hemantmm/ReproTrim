package dev.failureshrink.core;

import com.fasterxml.jackson.databind.node.ArrayNode;
import dev.failureshrink.core.engine.*;
import dev.failureshrink.core.reducer.json.*;
import dev.failureshrink.core.verification.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NestedReductionTest {
    @Test void reducesNestedArraysObjectsAndPrimitivesAtEscapedKeys() throws Exception {
        var input = JsonInput.parse("""
                {"unneeded":[1,2], "a/b":{"~":[{},{"name":"👍good","count":100,"enabled":false,"spare":null}]}}
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var verifier = new Verifier((artifact,file) -> {
            var array = JsonInput.parse(artifact.bytes()).tree().at("/a~1b/~0");
            for (var row : array) {
                if (row.path("name").asText().startsWith("👍") && row.path("count").asInt() > 0
                        && row.path("enabled").isBoolean()) return OracleTest.FAILURE;
            }
            return OracleTest.PASS;
        }, null, 200, a -> {});
        var engine = new ReductionEngine<>(JsonInput::artifact, new JsonReducer()::proposals);
        var result = engine.reduce(input, verifier, new Policy(1,1), ArrayReductionTest.QUIET);
        assertEquals("{\"a/b\":{\"~\":[{\"name\":\"👍\",\"count\":1,\"enabled\":true}]}}", result.value().tree().toString());
        assertEquals(ReductionEngine.Stop.FIXED_POINT, result.stop());
        assertEquals(2, input.tree().size());
    }

    @Test void siblingsAndSnapshotsAreIndependent() throws Exception {
        var original = JsonInput.parse("[1,2]".getBytes());
        var proposals = new JsonReducer(false).proposals(original).toList();
        var first = proposals.getFirst().value();
        ((ArrayNode)first.tree()).add(99);
        original.artifact().bytes()[0] = 0;
        assertEquals("[]", first.tree().toString());
        assertEquals("[2]", proposals.get(1).value().tree().toString());
        assertEquals("[1,2]", new String(original.artifact().bytes()));
        assertEquals(0, new JsonReducer(false).proposals(JsonInput.parse("42".getBytes())).count());
    }

    @Test void rejectsInvalidAndAmbiguousDocuments() {
        for (var text : new String[]{"", "{bad", "[] []", "{\"x\":1,\"x\":2}"})
            assertThrows(java.io.IOException.class, () -> JsonInput.parse(text.getBytes()));
    }

    @Test void preservesHighPrecisionValuesWhenRemovingOtherFields() throws Exception {
        String number = "1.123456789012345678901234567891";
        var root = JsonInput.parse(("{\"x\":null,\"value\":" + number + "}").getBytes());
        var reduced = new JsonReducer().proposals(root).findFirst().orElseThrow().value();
        assertEquals("{\"value\":" + number + "}", new String(reduced.artifact().bytes()));
    }
}
