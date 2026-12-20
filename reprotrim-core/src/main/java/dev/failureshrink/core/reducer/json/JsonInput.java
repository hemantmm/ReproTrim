package dev.failureshrink.core.reducer.json;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.failureshrink.core.model.Artifact;
import java.io.IOException;

public final class JsonInput {
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private final JsonNode root;
    private final Artifact artifact;

    private JsonInput(JsonNode root, Artifact artifact) {
        this.root = root;
        this.artifact = artifact;
    }

    public static JsonInput parse(byte[] bytes) throws IOException {
        var tree = JSON.readTree(bytes);
        if (tree == null || tree.isMissingNode()) throw new com.fasterxml.jackson.core.JsonParseException(null, "JSON input is empty.");
        return new JsonInput(tree, new Artifact(bytes));
    }

    // The caller transfers sole ownership of this newly constructed tree.
    static JsonInput candidate(JsonNode tree) {
        try {
            return new JsonInput(tree, new Artifact(JSON.writeValueAsBytes(tree)));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not encode JSON candidate.", e);
        }
    }

    public JsonNode tree() { return root.deepCopy(); }
    public Artifact artifact() { return artifact; }

    public long nodes() { return count(root); }

    private static long count(JsonNode tree) {
        long nodes = 1;
        for (JsonNode child : tree) nodes += count(child);
        return nodes;
    }
}
