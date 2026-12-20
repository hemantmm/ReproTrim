package dev.failureshrink.core.verification;

import dev.failureshrink.core.oracle.TestOutcome;

public record Attempt(int number, String phase, String candidateId, Integer exitCode, long durationMillis,
                      TestOutcome outcome, String reason, boolean outputTruncated) {}
