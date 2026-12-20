package dev.failureshrink.core.reducer.json;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.util.stream.*;

/** Depth-first traversal. Numeric locations in the audit trail avoid logging property names. */
final class JsonSites implements Iterator<JsonSites.Site> {
    record Site(JsonNode value, JsonPointer path, String location) {
        Iterator<Site> children() {
            if (value.isObject()) {
                var fields = value.properties().iterator();
                return new Iterator<>() {
                    int index;
                    public boolean hasNext() { return fields.hasNext(); }
                    public Site next() {
                        var field = fields.next();
                        return new Site(field.getValue(), path.appendProperty(field.getKey()), location + "/p" + index++);
                    }
                };
            }
            return IntStream.range(0, value.size()).mapToObj(i ->
                    new Site(value.get(i), path.appendIndex(i), location + "/" + i)).iterator();
        }
    }

    private final Deque<Iterator<Site>> stack = new ArrayDeque<>();

    JsonSites(JsonNode root) {
        stack.push(List.of(new Site(root, JsonPointer.empty(), "$")).iterator());
    }
    public boolean hasNext() {
        while (!stack.isEmpty() && !stack.peek().hasNext()) stack.pop();
        return !stack.isEmpty();
    }
    public Site next() {
        if (!hasNext()) throw new NoSuchElementException();
        var site = stack.peek().next();
        if (!site.value().isEmpty() && site.value().isContainerNode()) stack.push(site.children());
        return site;
    }
}
