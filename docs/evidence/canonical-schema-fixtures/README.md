# Current workspace round-trip fixtures

The v2 corpus below establishes a baseline for the **existing workspace schema v2**, not the proposed canonical v3 schema. It provides B10/B11 groundwork for `CANONICAL_SCHEMA_DESIGN.md` §5.4, §6 and §9. The separate exchange/XML tests now establish the limited B11/B12 slices described below; neither full blocker is closed and A2 is not frozen.

## Corpus

The input JSON is hand-authored independently of the Kotlin encoder. Only the repetitive 500-predicate list and the large text payload were expanded mechanically into checked-in literal JSON; tests do not generate input fixtures.

Valid inputs live directly in `core/src/test/resources/canonical-fixtures/v2/`:

| Fixture | Coverage |
| --- | --- |
| `empty-workspace.json` | Empty automation/history lists, false pause and true screen setting. |
| `legacy-workspace-v1.json` | Workspace version 1 without guards, non-default activation/settings and historical run evidence. |
| `all-actions-nested-branches.json` | All six action variants, ordered actions, three nested Branch nodes, both child lists, non-default conditions and HTTP POST/template values. |
| `legacy-guard-v1.json` | All four supported legacy guard operators, whitespace, empty operands and literal variable-looking text. |
| `guard-v2-all-operators.json` | All ten operators and six connector serial names; Even/Odd hidden right operands remain stored. |
| `guard-500-predicates.json` | Exactly 500 predicates and 499 connectors, at the current predicate/container boundary. |
| `unicode-surrogate-text.json` | Multilingual names/operands, composed/decomposed accents, emoji and escaped UTF-16 surrogate pairs, control characters, quotes/backslashes and literal `\${task}` text. |
| `explicit-empty-strings.json` | Explicit empty body/value/comparison/saveAs, null guard and both empty branch arms. |
| `absent-default-strings.json` | Absent optional strings and guards, exercising the existing decoder defaults. |
| `private-settings.json` | Private paused=true and keepScreenOn=false, including manual activation metadata. |
| `run-history-all-statuses.json` | All six RunStatus values, nullable finish time, orphaned historical source IDs/names, signed Long boundaries, success/failure/skipped step distinctions and nested step paths. |
| `schedules-and-http-methods.json` | All five Trigger variants, all three DeviceEvent values, all four HTTP methods across the corpus, day-set order, interval/date/anchor boundaries, zero/false and non-default admission fields. |
| `null-and-empty-guards.json` | Absent/null guards versus an explicitly empty v2 guard. |
| `large-request-body.json` | A 34,000-character UTF-8 request body (102,000 payload bytes; 102,306-byte fixture), below the existing 65,536-character action-body limit. This is a compact large-input baseline, **not** an exact 1 MiB boundary test. |

`invalid/` contains six rejected workspace documents: unknown polymorphic action type, unknown guard version, unknown connector, duplicate automation IDs, schemaVersion 999 and a regex-prefixed `~R…` pattern. Each has a sibling `.expected` file holding the required error substring, plus a `SECRET` operand sentinel that must not appear in that fixture's rejection message. These checks establish the observed cases, not a general redaction guarantee for all malformed input positions or shapes.

## Asserted invariants

`CanonicalRoundTripTest` discovers direct-child valid JSON files and `invalid/*.json` as separate JUnit parameter cases; `golden/` is excluded from discovery. It uses the same `Json { encodeDefaults = true }` configuration as StateStore.

For every valid input:

1. Decode Workspace, migrate with the current migration function and validate. Workspace v1 changes only `schemaVersion`; guard v1 normalization already occurs during the first decode.
2. Encode, decode again, validate and compare every decoded field structurally against the migrated first decode.
3. Compare UTF-8 bytes of repeated encoding and decode/re-encoding, establishing deterministic canonical bytes for that fixture.
4. Compare those bytes with `v2/golden/<name>.json`. A missing golden is created once with `CREATE_NEW`; an existing golden is never overwritten. Golden files are generated encoder output, unlike the hand-authored inputs, and should be reviewed and retained with the fixtures.
5. Exercise a test-local pure copy of **StateStore.kt:143 normalization**: runs become empty, paused becomes false and keepScreenOn becomes true. Decode/validate the exchange output, assert exact equality to that normalized workspace, preserve all automations and require idempotent exchange encoding. This does not copy or test Android streaming byte limits or `requireBoundedJsonStructure`.

Invalid cases must throw during decode, migration or validation, contain their expected substring and omit the operand sentinel from the exception message.

“Canonical” here means the current DTO encoder's compact output, not a general JSON canonicalization standard. Original whitespace, key ordering, escape spelling and omitted default fields are not preserved. Time/UUID-producing defaults are avoided by giving every automation/run a fixed ID and timestamp and every interval an explicit anchor.

## Reuse for B10

The v3 migration acceptance test must map **every checked-in v2 golden → v3 → v2** and recover the **identical v2 golden bytes**, using the frozen v2 encoder/default contract for the final projection. It must preserve action/automation order, activation/admission metadata, hidden guard operands, settings and historical evidence, rather than applying shared-exchange normalization to private data. The legacy input is represented by its migrated v2 golden. Editing a golden to make a lossy migration pass is not acceptance.

This baseline does not implement v3 DTOs, reversible migration, scheduler/engine semantic traces or atomic storage recovery. Those remain B10 work. The separate exchange tests cover current-model strict presence/unknown rejection and secret variants, not the full v3 graph/typed-unset contract, schema/DTO agreement or StateStore transactional import/atomic recovery required by B11.

## Current-model limits and exclusions

No requested fixture was dropped. The current v2 DTO **cannot retain whether a default-valued string was absent or explicitly empty**, nor whether a null guard was absent or explicitly null. Both input spellings are covered, but canonical encoding preserves decoded values rather than that wire-level presence distinction; null guard and empty guard remain distinct. The future v3 unset/presence contract must not be inferred from this baseline.

Surrogate coverage uses valid escaped pairs and emoji, not isolated surrogate code units. The compact large fixture does not prove the exact Android 1 MiB exchange threshold, storage/string/depth rejection limits or streaming behavior. No actions are executed and no network requests occur.

Not covered by this v2 corpus: **Tasker XML import, permission matrix, scenes**, Android runtime/device acceptance, exhaustive malformed JSON/privacy cases, or v3-only optional/typed/extension fields. The limited XML tests below do not establish broader import compatibility.

## Run

From the repository root:

```sh
./gradlew -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=3067 :core:test
```

The corpus contributes 20 parameterized cases: 14 valid and six rejected documents.

## Limited B11/B12 exchange slices

[CanonicalWorkspaceExchange](../../../core/src/main/kotlin/dev/neo/takt/core/CanonicalWorkspaceExchange.kt) implements `autoflow.canonical.workspace` envelope v1 around the **current Workspace v2**, not Workspace v3. It emits explicit false, zero, empty strings/lists and null; the envelope path rejects unknown fields and missing explicit presence instead of silently applying defaults. This does not add typed unset or recover absent-versus-explicit distinctions already lost when legacy input was decoded.

Secret-bearing export is explicit; the default redacted export carries redaction paths and is **not importable**, even as an empty replacement configuration. Exchange normalization removes runs and resets paused/keepScreenOn; it is not private-state preservation. `disabled-copy` preserves requested activation separately, and the [import integration](../../../app/src/main/kotlin/dev/neo/takt/runtime/AutoFlowGraph.kt) creates disabled copies with new IDs. Legacy Workspace v1/v2 documents remain readable. These are bounded codec/policy facts, not StateStore transactional-import or atomic-recovery acceptance.

[TaskerXmlImport](../../../core/src/main/kotlin/dev/neo/takt/core/TaskerXmlImport.kt) inspects only the pinned Tasker 6.7.9 Task/Wait slice. Literal `arg0..arg4` may map to current Wait only when native bounds hold, milliseconds are zero and total duration is 1–300 seconds. Unsupported actions, Task fields, Profile/Scene elements and unrepresentable If/label/se fields block the whole import; they are not dropped into a runnable partial task. The structured report includes source version/SHA-256, mapped paths and losses with path/code/blocking. The parser disables DTD/external entities and bounds bytes, depth, nodes and text.

The authentic [130-ParityFormEvidence.tsk.xml](../tasker-6.7.9-api30/130-ParityFormEvidence.tsk.xml) is **partial configuration evidence used for inspection and blocking validation**, not a successful complete-import fixture. The test recognizes its Wait fields but rejects the unrepresentable `se=false` plus four unsupported actions. The successful minimal Wait XML in [CanonicalWorkspaceExchangeTest](../../../core/src/test/kotlin/dev/neo/takt/core/CanonicalExchangeTest.kt) is explicitly **synthetic**, not an authentic Tasker export. Real complete-import acceptance and broader action/Task/Profile/Scene/provider/plugin mappings remain open, as does Android parser/device acceptance.

### Verified focused command and result

The parent verification run on 2026-12-03 used this exact command from the repository root; documentation synchronization did not rerun Gradle:

```sh
./gradlew -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=3067 \
  :core:test \
  --tests dev.neo.autoflow.core.CanonicalWorkspaceExchangeTest \
  --tests dev.neo.autoflow.core.CanonicalRoundTripTest \
  :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin
```

Recorded result: **BUILD SUCCESSFUL in 9s**; **7 exchange/XML tests + 20 round-trip cases = 27 tests, 0 failures/errors**. Both Android Kotlin compile tasks passed. AGP deprecation and a nullable-receiver warning at `StateStore.kt:100` remained. This focused run does not establish full-suite, runtime/device, persistence-failure recovery, full v3 schema/DTO agreement or complete Tasker XML compatibility.

Warning-fix verification reran the same focused tasks (with `--console=plain`): **BUILD SUCCESSFUL in 1s**, 7 exchange/XML tests and 20 round-trip cases, zero failures/errors. `StateStore` now uses a safe nullable deque lookup; redaction no longer accepts unused source values or force-unwraps the guard. No Kotlin compiler warnings were emitted in this run; existing AGP/Gradle configuration deprecations remain. Local log: `/tmp/takt-canonical-focused-nyuDop.log`. Test XML: `core/build/test-results/test/TEST-dev.neo.autoflow.core.CanonicalWorkspaceExchangeTest.xml` and `core/build/test-results/test/TEST-dev.neo.autoflow.core.CanonicalRoundTripTest.xml`.

**Android XML platform acceptance remains unverified.** `secureXmlReader` security features and `ACCESS_EXTERNAL_DTD` / `ACCESS_EXTERNAL_SCHEMA` properties were exercised only by host-JVM tests, not on Android devices or emulators. Successful Android compilation does not establish that the platform parser accepts these settings or that XML import is device-usable; rejected parser settings fail closed. No device compatibility or runtime acceptance claim is made.
