# Reduction algorithm

FailureShrink first snapshots and parses the original file, rejecting duplicate keys, multiple top-level values and malformed documents. The baseline command receives a private copy with the original bytes. The verifier fixes the failure signature and records the observed target count before any candidate generation.

## Search order

1. Walk containers depth-first in document order. At each array, try removing the whole array contents, then each of two contiguous partitions, four partitions, and so on up to singleton removals. Partition boundaries use integer fractions so the last element participates even at uneven lengths. Relative order is preserved.
2. At each object in the same walk, try dropping one property at a time in insertion order. Each trial changes a single container while preserving its ancestors and siblings.
3. After exhausting structural edits, optionally visit primitive values. A string can become empty or retain half of its Unicode code points from either end. A number can become zero, or one when its value exceeds one. A false boolean can become the shorter true literal. Null is terminal and can disappear with its containing property or array element.
4. Serialize each candidate to compact JSON. Skip candidates with more bytes than the current input. Run a complete verification batch for each trial. On the first acceptance, record the parent and candidate digests and the batch evidence, then restart from the root.
5. When the pass ends without an acceptance, stage the current bytes and verify them with a fresh batch. Publish the file only if this final check passes.

The array search uses the complement-removal form of delta debugging. Restarting from coarse partitions after acceptance lets newly redundant subtrees disappear. Proposals are pulled one at a time. There is no cache of verification decisions, including for previously rejected byte sequences, since the command can be flaky.

## Termination and minimality

Structural edits reduce the number of nodes. Primitive edits have a fixed decreasing order toward shorter strings, zero and true. The engine reserves one whole batch for final verification. A budget that cannot fund another candidate batch stops the search without consuming that reserve.

| Stop reason | Interpretation |
|---|---|
| `FIXED_POINT` | A full pass over supported non-growing edits produced no acceptable neighbor |
| `INCONCLUSIVE_NEIGHBORS` | The final pass included neighbors with unresolved execution evidence |
| `EXECUTION_BUDGET` | Another complete candidate batch would spend the final-verification reserve |

For deterministic commands, a fixed point is 1-minimal relative to these edits and the chosen signature. A single pass cannot rule out removing several interdependent properties together, substituting other values, or reaching a smaller result through a different accepted path. For flaky commands a fixed point describes only the sampled trials. The reports always include actual byte and node measurements. Nodes count every container and primitive, including the root.

A full pass can require a command batch per element or property. Repeated accepted edits can make the search quadratic or worse in input size and total copied bytes. The execution budget limits the number of invocations. Large documents must fit in memory with room for tree copies and serialization.
