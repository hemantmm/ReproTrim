# Configuration

`failure-shrink run INPUT --test COMMAND` works with built-in defaults. Use `run --config FILE` for a repeatable project setup. CLI options override the corresponding YAML fields individually. Unknown keys, duplicate keys, trailing documents and invalid thresholds are errors.

```yaml
input: failing.json
execution:
  command: "node reproduce.js {input}"
  timeout_seconds: 15
failure:
  match:
    exception_type: OrderError
    message_regex: 'order [0-9]+ cannot settle'
    stack_trace_frame: OrderService.java:142
    exit_code: 1
reduction:
  max_executions: 5000
  primitives: true
verification:
  repetitions: 5
  minimum_matches: 4
output:
  directory: failure-shrink-output
  filename: reduced.json
```

## Options

| CLI | YAML | Default or meaning |
|---|---|---|
| Positional input | `input` | Required JSON file |
| `--test` | `execution.command` | Required command containing `{input}` |
| `--timeout` | `execution.timeout_seconds` | 15 positive integer seconds per invocation |
| `--max-executions` | `reduction.max_executions` | 5,000 across all phases, at least twice the repetition count |
| `--no-primitives` | `reduction.primitives` | Primitive simplification enabled by default |
| `--repetitions` | `verification.repetitions` | 2 trials for each baseline, candidate and final evaluation |
| `--minimum-matches` | `verification.minimum_matches` | All repetitions by default, range 1 through repetitions |
| `--output` | `output.directory` | New directory, default `failure-shrink-output` in the launch directory |
| `--filename` | `output.filename` | `reduced.json`. Use a single filename distinct from the audit and report names |
| `--verbose` | — | Show every invocation’s classification and reason |

Paths supplied on the CLI resolve from the launch directory. Paths specified in YAML resolve from the configuration file’s parent. An existing output directory or symlink is refused. A verified budget-limited result is a successful run and records `EXECUTION_BUDGET`.

## Command syntax

Whitespace separates arguments. Single or double quotes group text and allow empty arguments. Outside single quotes a backslash can escape a quote, backslash, or whitespace. Substitution occurs **after** tokenization, including inside arguments such as `--fixture={input}`. The command inherits `PATH` and the environment. Standalone existing file operands become absolute paths. Use absolute paths for directories, classpaths, or paths embedded in flags.

No implicit shell expansion occurs. Put pipelines, project setup, environment changes or redirection in a trusted wrapper. stdin is closed. stdout and stderr are drained independently and decoded as UTF-8. Keep fixtures read-only from the command’s perspective. A command that changes its input aborts the session.

## Failure conditions

Explicit conditions are combined with AND. Each completed invocation must exit nonzero to qualify. Conditions examine bounded stdout and stderr independently.

| YAML field under `failure.match` | CLI override | Match |
|---|---|---|
| `exception_type` | `--exception-type` | Diagnostic header naming the class. A simple name also matches the last component of a qualified name |
| `message` | — | Case-sensitive literal substring in either stream |
| `message_regex` | — | Java regular-expression search in either stream |
| `stack_trace_frame` | — | Literal substring on a Java/JS `at …` or Python `File "…", line …` frame |
| `exit_code` | `--exit-code` | Exact nonzero exit code |
| `stdout_regex` | `--stdout-regex` | Java regular-expression search in stdout |
| `stderr_regex` | `--stderr-regex` | Java regular-expression search in stderr |

Regex searches use multiline anchors. Empty conditions and regexes that match empty output are rejected. Supply focused patterns for large logs. Regex evaluation occurs locally after process capture. The process timeout applies to the command and its output drains.

Without explicit conditions, inference recognizes simple and qualified type names ending in `Exception` or `Error`, including Java thread and cause prefixes. The observed header, including its message, must be unique and recur exactly after trimming surrounding whitespace. The exit code must recur as well. Chained diagnostics or changing identifiers usually need configured conditions.

## Outcomes and repetitions

| Outcome | Evidence |
|---|---|
| `TARGET_FAILURE` | Nonzero exit and all conditions matched |
| `DIFFERENT_FAILURE` | Nonzero exit with a signature mismatch |
| `SUCCESS` | Zero exit |
| `TIMEOUT` | Command or output drain exceeded the deadline |
| `EXECUTION_ERROR` | The executable could not start or capture failed |
| `INCONCLUSIVE` | Insufficient evidence, such as a truncated nonzero diagnostic or ambiguous initial signature |

Each evaluation uses its full configured batch. Any timeout, execution error or inconclusive observation prevents acceptance of the batch. Otherwise the number of target matches must reach the threshold. For candidates and the final file this threshold is the **observed baseline match count**. One successful trial can coexist with sufficient target-failure matches in the same batch.

## CLI exit codes

| Code | Meaning |
|---:|---|
| 0 | Final file verified, or help/version displayed |
| 2 | Invalid arguments, JSON or configuration |
| 3 | Baseline did not establish the target at the configured threshold |
| 4 | Final verification failed. The output contains diagnostics only |
| 5 | File I/O, process supervision, or input integrity failure |
| 130 | Interrupted run (external signals may use the host’s signal exit status) |
