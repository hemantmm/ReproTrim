package dev.failureshrink.core.verification;

public record Policy(int repetitions, int minimumMatches) {
    public Policy {
        if (repetitions < 1 || minimumMatches < 1 || minimumMatches > repetitions)
            throw new IllegalArgumentException("Require 1 <= minimum_matches <= repetitions.");
    }
}
