# FailureShrink

FailureShrink turns a failing JSON fixture into a smaller file that still reproduces the failure you care about. Give it the fixture and a local test command. It checks the original, tries edits one at a time, and runs the command again on the file it will publish. Each accepted edit links to its execution evidence.

## Build and run

Use JDK 21 and Maven 3.9+. The build tests and examples also use Python 3 on `PATH`. The packaged tool requires Java and the runtime for your own test command.

```sh
mvn clean verify
./bin/failure-shrink run examples/basic-json/failing.json \
  --test 'python3 examples/basic-json/reproduce.py {input}'
```

The example starts with 512 event IDs. Its command exits 23 with `BatchConflictError: conflicting event IDs` only when IDs 17 and 231 occur together. A measured run produced the following result.

| Measurement | Original | Reduced |
|---|---:|---:|
| Array elements | 512 | 2 |
| File bytes | 3,477 | 8 |
| Target matches | 2 of 2 | 2 of 2 |

The saved file was `[17,231]`, a **99.77% byte reduction**. The run used 168 executions including baseline and final verification. Inspect the published file or run the reproduction command directly.

```sh
cat failure-shrink-output/reduced.json
python3 examples/basic-json/reproduce.py failure-shrink-output/reduced.json
```

The second command should reproduce the diagnostic and exit 23. To run the reducer again, give `--output` a new directory. You can add the checkout’s `bin` directory to `PATH` or copy the standalone `failureshrink-cli/target/failure-shrink.jar` and invoke `java -jar failure-shrink.jar run ...`.

## Your own fixture

```sh
failure-shrink run failing.json --test 'node reproduce.js {input}'
failure-shrink run failing.json --test 'node reproduce.js {input}' \
  --stderr-regex 'order cannot settle' --repetitions 10 --minimum-matches 8 \
  --timeout 15 --max-executions 1000 --output order-repro
failure-shrink run --config examples/nested-json/config.yml
failure-shrink run --help
```

Use a foreground command that takes a file path, exits zero on success, and emits a stable diagnostic on failure. Each invocation starts in a new temporary directory. Existing file arguments such as `reproduce.js` resolve against the launch directory or the configuration file’s directory. A project that needs relative resources can use a wrapper script to locate them. The wrapper must propagate the test’s exit status.

## Choosing the failure

By default the oracle looks for a single distinct exception header in the first classifiable nonzero baseline run. It requires the same complete header and exit code on subsequent matches. If a diagnostic changes on every invocation, use explicit match conditions. A message pattern, exception type, stack frame and exit code can together distinguish two failure paths through the same program. All configured conditions must match. Exit-code-only matching is available when you explicitly choose it.

For a nondeterministic test, `--repetitions 10 --minimum-matches 8` runs ten trials per evaluation. If the original matches nine times, candidates and the final file must also match at least nine times. A timeout, execution error, or incomplete nonzero diagnostic makes the whole evaluation inconclusive. The reducer keeps the last accepted candidate.

## Reading a result

| Path inside the output directory | Contents |
|---|---|
| `reduced.json` | Exact bytes that passed final verification |
| `report.md` | Sizes, baseline signature, final outcomes, elapsed time, limits and a replay command |
| `result.json` | Structured measurements, stop reason and the ordered history of accepted edits |
| `executions/attempts.jsonl` | Candidate identity, outcome, explanation, exit code and duration for each invocation |
| `executions/evaluations.jsonl` | Per-batch counts, required matches and acceptance decision |

A completed fixed-point pass gives an observed **1-minimal result for the supported edits**. Other combinations of edits may yield a smaller reproduction. Budget exhaustion and unresolved timeouts are reported separately. Final verification also runs when the original is already locally minimal or the candidate budget runs out. [Reduction algorithm](docs/reduction-algorithm.md)

## Running local commands

The child process inherits your environment and user permissions. A temporary working directory isolates per-test files but provides no security sandbox. Use trusted commands and configurations. FailureShrink invokes an argument vector directly. Shell features require an explicit shell or wrapper script.

The tool keeps command output in memory up to 64 KiB per stream and omits it from reports. Reports identify message patterns by digest, retain the executable and script path, and replace arbitrary command operands with variables for replay. The reduced input itself contains the surviving fixture values. Review that file and local paths before sharing results.

## Scope and contributing

This release handles JSON documents that fit in memory. Generated candidates use compact UTF-8 JSON, so whitespace-sensitive commands may reject structural edits. Tests must tolerate fresh working directories and candidate paths. Commands that detach background services require external lifecycle management. Repeated verification measures observed behavior and cannot establish a failure probability.

To contribute, build from the repository root, add a small fixture or regression test for the behavior you change, and run `mvn clean verify`. New candidate generators use the same execution and verification path. The project uses the MIT license. [Architecture](docs/architecture.md) · [Configuration and exit codes](docs/configuration.md) · [License](LICENSE)
