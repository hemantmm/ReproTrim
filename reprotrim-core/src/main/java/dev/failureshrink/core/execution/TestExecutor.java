package dev.failureshrink.core.execution;

import dev.failureshrink.core.model.Artifact;
import java.io.IOException;
import java.nio.file.Path;

@FunctionalInterface
public interface TestExecutor {
    /** A non-null stagedFile requests verification at that exact path. */
    Execution execute(Artifact input, Path stagedFile) throws IOException, InterruptedException;
}
