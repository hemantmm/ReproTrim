package dev.failureshrink.core.reducer.collection;

import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.stream.*;

public final class Chunks {
    private Chunks() {}
    public record Range(int start, int end) {}

    /** Whole collection, balanced halves, quarters, ... individual entries. */
    public static Stream<Range> removals(int size) {
        var ranges = new Spliterators.AbstractSpliterator<Range>(Long.MAX_VALUE, Spliterator.ORDERED) {
            int parts = 1;
            int index = 0;
            public boolean tryAdvance(Consumer<? super Range> consumer) {
                if (parts == 0 || size == 0) return false;
                int start = (int)((long)index * size / parts);
                int end = (int)((long)++index * size / parts);
                consumer.accept(new Range(start, end));
                if (index == parts) {
                    parts = parts == size ? 0 : (int)Math.min(size, 2L * parts);
                    index = 0;
                }
                return true;
            }
        };
        return StreamSupport.stream(ranges, false);
    }
}
