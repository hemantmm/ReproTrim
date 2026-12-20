package dev.failureshrink.cli;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import dev.failureshrink.core.oracle.FailureSignature.Conditions;
import java.io.IOException;
import java.nio.file.*;

record Config(String input, Execution execution, Failure failure, Reduction reduction,
              Verification verification, Output output) {
    record Execution(String command, Integer timeoutSeconds) {}
    record Failure(Conditions match) {}
    record Reduction(Integer maxExecutions, Boolean primitives) {}
    record Verification(Integer repetitions, Integer minimumMatches) {}
    record Output(String directory, String filename) {}

    static Config load(Path path) throws IOException {
        Config config = new Config(null, null, null, null, null, null);
        if (path != null) {
            var mapper = YAMLMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build();
            config = mapper.readValue(path.toFile(), Config.class);
            if (config == null) throw new IllegalArgumentException("Expected a YAML configuration object.");
            if (config.failure != null && config.failure.match() == null)
                throw new IllegalArgumentException("failure requires a match section.");
        }
        return new Config(config.input,
                config.execution == null ? new Execution(null, null) : config.execution,
                config.failure, config.reduction == null ? new Reduction(null, null) : config.reduction,
                config.verification == null ? new Verification(null, null) : config.verification,
                config.output == null ? new Output(null, null) : config.output);
    }
}
