package dev.failureshrink.cli;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RunCommandTest {
    @TempDir Path tmp;
    private final ObjectMapper json = new ObjectMapper();
    private final StringWriter console = new StringWriter();
    private Path output() { return tmp.resolve("result with spaces"); }
    private int run(String... args) {
        var cmd = new CommandLine(new Main()).setOut(new PrintWriter(console, true)).setErr(new PrintWriter(console, true));
        var arguments = new ArrayList<>(List.of("run", "--output", output().toString()));
        arguments.addAll(List.of(args));
        return cmd.execute(arguments.toArray(String[]::new));
    }
    private Path write(String name, String contents) throws IOException {
        return Files.writeString(tmp.resolve(name), contents);
    }
    private JsonNode result() throws IOException {
        return json.readTree(output().resolve("result.json").toFile());
    }

    @Test void realDifferentFailureIsRejectedAndEvidenceLinksToExecutions() throws Exception {
        Path example = Path.of("../examples/different-failure");
        Path input = example.resolve("failing.json");
        byte[] original = Files.readAllBytes(input);
        int status = run(input.toString(), "--test", "python3 "+example.resolve("reproduce.py")+" {input}",
                "--repetitions", "1", "--verbose");
        assertEquals(0, status, console.toString());
        assertArrayEquals(original, Files.readAllBytes(input));
        assertEquals("{\"format\":\"v2\",\"events\":[\"replay\"]}", Files.readString(output().resolve("reduced.json")));
        var report = result();
        assertTrue(report.at("/finalVerification/accepted").asBoolean());
        var attempts = Files.readAllLines(output().resolve("executions/attempts.jsonl"));
        assertEquals(attempts.size(), report.get("totalExecutions").asInt());
        assertTrue(attempts.stream().anyMatch(s -> s.contains("DIFFERENT_FAILURE")));
        assertTrue(attempts.stream().anyMatch(s -> s.contains("SUCCESS")));
        for (var step : report.get("acceptedReductions")) {
            var evidence = json.readTree(attempts.get(step.at("/evidence/firstExecution").asInt()-1));
            assertEquals("TARGET_FAILURE", evidence.get("outcome").asText());
            assertEquals(step.get("candidateId"), evidence.get("candidateId"));
        }
        assertTrue(Files.readString(output().resolve("report.md")).contains("Reproduce"));
    }

    @Test void yamlResolvesProjectPathsAndCliOverridesOutput() throws Exception {
        int status = run("--config", "../examples/nested-json/config.yml", "--filename", "small.json");
        assertEquals(0, status, console.toString());
        assertEquals("{\"orders\":[{\"payment\":{\"status\":\"held\"}}]}", Files.readString(output().resolve("small.json")));
        assertEquals(2, result().at("/finalVerification/executions").asInt());
        assertEquals("small.json", result().get("reducedFilename").asText());
    }

    @Test void controlledFlakyCommandUsesWholeBatchesAndReportsNoSecret() throws Exception {
        var input = write("input.json", "[2,5,8]");
        var script = write("test.py", """
                import json, pathlib, sys
                state = pathlib.Path(sys.argv[2])
                index = int(state.read_text()) if state.exists() else 0
                state.write_text(str(index + 1))
                if 5 in json.loads(pathlib.Path(sys.argv[1]).read_bytes()) and index % 3 != 0:
                    print('ItemError: ' + sys.argv[3], file=sys.stderr)
                    sys.exit(1)
                """);
        String secret = "a-sensitive-inline-argument";
        var command = "python3 '"+script+"' {input} '"+tmp.resolve("state")+"' "+secret;
        assertEquals(0, run(input.toString(), "--test", command, "--repetitions", "3", "--minimum-matches", "2"), console.toString());
        assertEquals("[5]", Files.readString(output().resolve("reduced.json")));
        assertEquals(2, result().at("/finalVerification/counts/TARGET_FAILURE").asInt());
        assertEquals(1, result().at("/finalVerification/counts/SUCCESS").asInt());
        for (String file : List.of("result.json","report.md","executions/attempts.jsonl","executions/evaluations.jsonl"))
            assertFalse(Files.readString(output().resolve(file)).contains(secret));
    }

    @Test void failedFinalVerificationProducesDiagnosticsOnly() throws Exception {
        var input = write("source.json","[1,2]");
        var script = write("filename.py", """
                import pathlib, sys
                if pathlib.Path(sys.argv[1]).name == 'input.json':
                    print('FixtureError: sample',file=sys.stderr)
                    sys.exit(1)
                """);
        assertEquals(4, run(input.toString(), "--test", "python3 '"+script+"' {input}"), console.toString());
        assertFalse(Files.exists(output().resolve("reduced.json")));
        assertFalse(result().at("/finalVerification/accepted").asBoolean());
        assertEquals("[1,2]", Files.readString(input));
    }

    @Test void budgetReservesFinalVerificationOfExactOriginalBytes() throws Exception {
        var input = write("source.json", "[ 17,  231 ]\n");
        assertEquals(0, run(input.toString(),"--test","python3 ../examples/basic-json/reproduce.py {input}",
                "--max-executions","4"), console.toString());
        assertEquals("EXECUTION_BUDGET", result().get("stop").asText());
        assertArrayEquals(Files.readAllBytes(input), Files.readAllBytes(output().resolve("reduced.json")));
        assertEquals(0, result().get("candidateExecutions").asInt());
    }

    @Test void commandSidecarsStayPrivateAndInputMutationAborts() throws Exception {
        var input = write("original.json","[]");
        var sidecar = write("sidecar.py", """
                import pathlib, sys
                source = pathlib.Path(sys.argv[1])
                source.with_suffix('.private').write_text('private data')
                print('SidecarError: target', file=sys.stderr)
                sys.exit(1)
                """);
        assertEquals(0, run(input.toString(), "--test", "python3 '"+sidecar+"' {input}"), console.toString());
        assertFalse(Files.exists(output().resolve("reduced.private")));
        var mutator = write("mutator.py", """
                import pathlib, sys
                pathlib.Path(sys.argv[1]).write_text('changed')
                sys.exit(1)
                """);
        var second = tmp.resolve("second");
        var command = new CommandLine(new Main()).setErr(new PrintWriter(console,true));
        assertEquals(5, command.execute("run", input.toString(), "--test", "python3 '"+mutator+"' {input}",
                "--output", second.toString()));
        assertFalse(Files.exists(second));
        assertEquals("[]", Files.readString(input));
    }

    @Test void validationPreventsOverwriteAndRejectsMalformedFilesAndSettings() throws Exception {
        Path input = write("original.json", "{broken");
        assertEquals(2, run(input.toString(),"--test","java {input}"));
        Files.writeString(input, "[]");
        assertEquals(2, run(input.toString(),"--test","java {input}","--filename","../original.json"));
        assertEquals(2, run(input.toString(),"--test","java {input}","--minimum-matches","3"));
        assertEquals(2, run(input.toString(),"--test","java"));
        var config = write("bad.yml", "execution:\n  unknown_key: 1\n");
        assertEquals(2, run("--config", config.toString()));
        assertFalse(Files.exists(output()));
        Files.createSymbolicLink(output(), input);
        assertEquals(2, run(input.toString(),"--test","java {input}"));
        assertEquals("[]", Files.readString(input));
    }

    @Test void passingUnidentifiedAndMissingCommandsStopAtBaseline() throws Exception {
        var input = write("fixture.json", "[]");
        for (String test : List.of("python3 -c pass {input}", "python3 -c 'raise SystemExit(2)' {input}",
                "missing-failureshrink-executable {input}")) {
            assertEquals(3, run(input.toString(), "--test", test, "--repetitions", "1"), console.toString());
            assertFalse(Files.exists(output()));
        }
        assertTrue(console.toString().contains("INCONCLUSIVE"));
        assertTrue(console.toString().contains("EXECUTION_ERROR"));
    }
}
