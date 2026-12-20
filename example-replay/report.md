# FailureShrink reproduction report

Final verification **passed** (2/2 matches, required 2).

| Measurement | Original | Final candidate |
|---|---:|---:|
| File bytes | 3477 | 8 |
| JSON nodes | 513 | 3 |

Byte reduction **99.77%**.

Baseline matches 2/2.

Signature (all required)

- exit_code `23`
- exception_header `BatchConflictError sha256=bb9d25940f8070398f9b255c4ba22135227ae70c31f65d6e87d0a653afd595e7`

| Final outcome | Runs |
|---|---:|
| TARGET_FAILURE | 2 |
| DIFFERENT_FAILURE | 0 |
| SUCCESS | 0 |
| TIMEOUT | 0 |
| EXECUTION_ERROR | 0 |
| INCONCLUSIVE | 0 |

Stop reason `FIXED_POINT`. 164 candidate executions, 168 total of 5000 allowed. Elapsed 6683 ms. Per-command timeout 15 s.

## Reproduce

Run this command in a fresh working directory with the same environment. Supply any indicated argument variables from the original invocation.

    'python3' '/Users/hemantmehta/Documents/failure-shrink/examples/basic-json/reproduce.py' '/Users/hemantmehta/Documents/failure-shrink/example-replay/reduced.json'

## Limits

- A fixed point describes the supported edits tested in the last pass. Global minimality is unproven.
- Budgets and inconclusive neighbors can end a run before local minimality is established.
- Repeated observations apply to this environment and sample. Flaky failures can change on replay.
- Each command ran in a fresh working directory. The final file was verified before publication.
- Captured output is capped at 65536 bytes per stream. Raw output and environment values are omitted.

See `executions/attempts.jsonl` and `executions/evaluations.jsonl` for per-run decisions and batch counts.
