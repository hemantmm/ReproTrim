# Architecture

The ReproTrim Maven reactor builds the Java 21 library `reprotrim-core` and Picocli application `reprotrim-cli`. Both use the `dev.failureshrink` group ID and Java package namespace. The CLI owns YAML validation, command-line precedence, progress output and publication. The core has no dependency on Picocli or YAML.

```text
RunCommand → ShrinkRun → ReductionEngine<JsonInput> ← JsonReducer
                              ↓
                           Verifier → TestExecutor → local process
                              ↓           ↓
                          AuditLog    Execution
                                          ↓
                                    FailureSignature
```

## Candidate identity and ownership

`JsonInput` holds a private Jackson tree and an immutable byte snapshot. The original retains its exact file representation. Generated candidates use UTF-8 and preserve arbitrary-precision decimal values within Jackson’s input limits. Public tree and byte accessors return copies. An `Artifact` identifies a byte sequence using SHA-256. The CLI owns the source path and output metadata. The result history joins parent/child IDs to numbered execution batches.

## Execution and decisions

`TestExecutor` accepts an artifact and an optional staged path. Tests can inject deterministic observations without launching processes. `LocalExecutor` creates a fresh directory per invocation, closes stdin, starts the argument vector, and drains both output pipes concurrently. It retains at most 64 KiB per stream and continues draining excess data. A cutoff prevents a nonzero run from matching on incomplete output.

The runner tracks the process and descendants visible to Java’s `ProcessHandle` API. On timeout, interruption or shutdown it forcibly terminates the root and tracked descendants. The host must allow process enumeration. Processes that detach or are reparented before observation can escape this tree; commands should keep workers in the foreground and join them. Temporary directories are removed on normal completion and orderly JVM shutdown. Abrupt machine failure or an uncatchable kill can leave temporary directories behind.

`FailureSignature` classifies execution evidence. `Verifier` owns the immutable-in-use signature, total execution counter and batch records. `ReductionEngine<T>` accepts candidate generators and a function that extracts immutable bytes from `T`. Generators choose what to try. Only the verifier can supply evidence for an accepted step. Future repository-aware proposers can use the same interface.

## Publication and auditing

The CLI creates a private staging directory beside the requested destination. It streams per-attempt and per-evaluation JSON Lines there. Final verification opens the actual staged file under its requested basename, checks its contents before and after each execution, and moves that same file into the report bundle. Other files created by the test stay in its temporary directories. Once writers close, the bundle moves to a new destination on the same filesystem.

Baseline failure publishes nothing. Failed final verification publishes evidence and omits the reduced input. An I/O error or interruption aborts publication and cleans up temporary files. Commands run with user privileges and may independently modify external state.

## Testing

Core tests exercise matching, inconclusive evidence, budget reservation, immutable proposals, nested reduction, precision, process cleanup and a real 512-element fixture. CLI tests cover configuration precedence, publication, controlled periodic failures, conflicting exception types and final-verification drift. CI builds the shaded JAR and replays the bundled example against its published file.
