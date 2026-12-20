package dev.failureshrink.core.reducer.json;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import dev.failureshrink.core.engine.Proposal;
import dev.failureshrink.core.reducer.collection.Chunks;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.*;

public final class JsonReducer {
    private final boolean primitives;
    public JsonReducer() { this(true); }
    public JsonReducer(boolean primitives) { this.primitives = primitives; }

    public Stream<Proposal<JsonInput>> proposals(JsonInput input) {
        JsonNode root = input.tree();
        Stream<Proposal<JsonInput>> structural = pass(root, false);
        var candidates = primitives ? Stream.concat(structural, pass(root, true)) : structural;
        return candidates.filter(p -> p.value().artifact().size() <= input.artifact().size());
    }

    // Pull one edit at a time. Materializing all full-size sibling candidates is quadratic in memory.
    private Stream<Proposal<JsonInput>> pass(JsonNode root, boolean primitivePass) {
        var proposals = new Spliterators.AbstractSpliterator<Proposal<JsonInput>>(Long.MAX_VALUE, Spliterator.ORDERED) {
            final JsonSites sites = new JsonSites(root);
            Iterator<Proposal<JsonInput>> edits = Collections.emptyIterator();
            public boolean tryAdvance(Consumer<? super Proposal<JsonInput>> sink) {
                while (!edits.hasNext()) {
                    if (!sites.hasNext()) return false;
                    var site = sites.next();
                    edits = at(root, site, primitivePass).iterator();
                }
                sink.accept(edits.next());
                return true;
            }
        };
        return StreamSupport.stream(proposals, false);
    }

    private Stream<Proposal<JsonInput>> at(JsonNode root, JsonSites.Site site, boolean primitivePass) {
        JsonNode value = site.value();
        if (primitivePass) {
            return simpler(value).map(replacement -> edit(root, site, replacement, "Simplify value"));
        }
        if (value instanceof ArrayNode array) {
            return Chunks.removals(array.size()).map(range -> {
                var reduced = array.arrayNode();
                for (int i = 0; i < array.size(); i++)
                    if (i < range.start() || i >= range.end()) reduced.add(array.get(i));
                return edit(root, site, reduced, "Remove array entries [" + range.start() + "," + range.end() + ")");
            });
        }
        if (value instanceof ObjectNode object) {
            var fields = object.properties().iterator();
            return IntStream.range(0, object.size()).mapToObj(index -> {
                String key = fields.next().getKey();
                ObjectNode reduced = object.deepCopy();
                reduced.remove(key);
                return edit(root, site, reduced, "Remove property #" + index);
            });
        }
        return Stream.empty();
    }

    private static Proposal<JsonInput> edit(JsonNode root, JsonSites.Site site, JsonNode replacement, String label) {
        JsonPointer path = site.path();
        JsonNode next = replacement;
        if (!path.matches()) {
            next = root.deepCopy();
            JsonNode parent = next.at(path.head());
            if (parent instanceof ArrayNode array) array.set(path.last().getMatchingIndex(), replacement);
            else ((ObjectNode)parent).set(path.last().getMatchingProperty(), replacement);
        }
        return new Proposal<>(JsonInput.candidate(next), label + " at " + site.location());
    }

    private static Stream<JsonNode> simpler(JsonNode value) {
        if (value.isTextual() && !value.textValue().isEmpty()) {
            String text = value.textValue();
            int length = text.codePointCount(0, text.length());
            int half = length / 2;
            return Stream.of("", text.substring(0, text.offsetByCodePoints(0, half)),
                    text.substring(text.offsetByCodePoints(0, length - half))).distinct().map(TextNode::valueOf);
        }
        if (value.isNumber() && !value.equals(IntNode.valueOf(0))) {
            // Normalize other representations of zero too. Do not expand large decimal exponents.
            if (value.decimalValue().compareTo(java.math.BigDecimal.ONE) > 0)
                return Stream.of(IntNode.valueOf(0), IntNode.valueOf(1));
            return Stream.of(IntNode.valueOf(0));
        }
        if (value.isBoolean() && !value.booleanValue()) return Stream.of(BooleanNode.TRUE);
        return Stream.empty();
    }
}
