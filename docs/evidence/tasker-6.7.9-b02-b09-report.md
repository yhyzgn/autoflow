# Tasker 6.7.9 evidence update — B02 / B05 / B07 / B08 / B09

Pinned reference: `Tasker.6.7.9.apk`, SHA-256 `4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06`.

| Gate | Status | New evidence | Fact advanced | Still unresolved |
|---|---|---|---|---|
| B02 | Partial; open | [config-families](tasker-6.7.9-b02-config-families.json) | Source-specific counts reconcile to 431 action records / 1,382 raw argument tuples and 91 events / 52 states / 273 fields. The evidence records six partial profile-family field sets, 35 context option lists, legacy scene surfaces, 34 Scenes V2 components/339 table rows/92 bridge methods, plugin protocol entry points, and concrete Wait/Shake field slices. | Full native forms; Variable Value; task/profile/project/settings and variable/output models; full legacy/V2 scenes, plugin payloads, preferences and Tasker XML remain incomplete. |
| B05 | Partial; open | [visibility/helper trace](tasker-6.7.9-b05-visibility-helper.json) | Traces conditional visibility mask → GONE UI consumer; helper enablement/visibility callbacks; Q4 field-index save iteration; Wait five field descriptors; V3 binding lifecycle and direct/delegated postbinding path. | Wait’s concrete visibility/enablement, selected helper, async callback effects and hidden-value UI save/reopen fixture remain unknown. No all-true Wait mask is asserted. |
| B07 | Partial; open | [capability requirements](tasker-6.7.9-b07-capability-requirements.json) | Maps current Takt implementations to their Android providers, manifest permissions, runtime checks, API33/34 guards, exact-alarm gate, and boot/charging providers. Separates Takt minSdk 26 from the inspected Tasker APK minSdk 27. | The Tasker 431-action/143-context per-capability permission/API/helper/role/provider matrix, unimplemented Takt families, background restrictions and device evidence remain open. APK-global SDK values do not settle these. |
| B08 | Partial; open | [validation/error trace](tasker-6.7.9-b08-validation-errors.json) | Records Wait’s five-field all-zero save reject, M4→D5→Q4 gate, type-specific paths and final helper validation; Continue’s inverse stop-on-error storage; static regex `Matcher.find()` and syntax-error catch; current Takt bounded literal matcher and cancellation behavior. | Full Wait/helper acceptance, Tasker runtime Continue/error/output/cancel semantics, regex resource limits and native error fixtures remain unknown. |
| B09 | Partial; open | [decision audit](tasker-6.7.9-b09-decision-audit.json) | Separates explicit adopt/rename/diverge ledger items from unresolved contradictions; records every 76 modern rename-hint `(code,nameKey)` pair and all 15 context rename fields. | The 76 hints still require identity/semantic review; task/test priority, operator prose, array/`%errmsg`, `cn_dialog`, label/XML and regex boundaries remain unsettled where `decision:null`. |

No assigned blocker is claimed fully closed. Static evidence, catalog counts and current Takt code are not Tasker runtime/device acceptance; A2 remains unfrozen. No APK extraction was rerun, no product/test code or shared provenance/design file was changed, and no build/device/model API was run.

## Source method anchors

- **B02:** `a1.A0()` legacy action table; `tq.e.<clinit>()` / `uq.t.p()` modern registry; `fn.C.events` / `j2.P.states`; `fn.M(...)` / `j2.V(...)` context option consumers; `ActionEdit.Q4()` / `D5()` for the bounded Wait example. Registry/catalog JSON pointers are in the B02 artifact.
- **B05:** `yq.g.c(...)`, `yq.h.b(...)`, `yq.c.a(...)`, `gv.w0.v2(...)`; `helper.k.X3(I)`, `helper.k.j3(II)`, `helper.k.l3(I)`; `ActionEdit.V3(...)`, `Q4()`, `M4()`, `D5()`; `gv.c0.W4(...)` / `N4(...)`; `helper.p.K0(...)` / `Z0(...)`.
- **B07:** Takt `AndroidScheduler.canUseExact/schedule/enqueue`, `PowerMonitorService.onStartCommand`, `SystemEventReceiver.onReceive`, `PlatformDriver.notify/execute/request`, and `AutomationWorker.doWork/unmetCondition`.
- **B08:** Tasker `ActionEdit.M4/D5/Q4`, `HasArgsEdit.x2/E1`, `helper.k.f4`, `Expr.i`, `fb.a`; Takt `Validation.kt`, `ActionGuardMatcher.kt`, `WorkflowEngine.execute`, and `AutomationWorker.doWork`.
- **B09:** Decision/contradiction sources are `CANONICAL_SCHEMA_DESIGN.md` §7 and `TASKER_PARITY.md` §6/§8; the complete modern rename-hint and context-field source pointers are in the B09 artifact.

## Reproducibility hashes

SHA-256 of each pinned input/evidence/source file used for this update (input hashes are not hashes of the new evidence files):

| Source | SHA-256 |
|---|---|
| `/tmp/takt-tasker-reference/Tasker.6.7.9.apk` | `4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06` |
| `docs/TASKER_PARITY.md` | `04d695a76f589a9d20b814b9f68f97a2a6e1c8375c4abcf91b34cd0027650ace` |
| `docs/CANONICAL_SCHEMA_DESIGN.md` | `5bc5ca70026994592d3ac5462d8ddae2593c7a24ec1db72a40020ea5546eea3d` |
| `docs/TASKER_PARITY_CATALOG.json` | `83eec90c41b65de397932353c085442ec8d37a4908bdaa6948a77a5fdb895b43` |
| `docs/evidence/tasker-6.7.9-legacy-action-registry.json` | `d0796b14fadf119e69dbf2f23ccf234bfecbc246fa53e0c9d82015ce6e0a1b07` |
| `docs/evidence/tasker-6.7.9-modern-action-registry.json` | `9ce75327dc6fba437d19a451c7813a26af83d8ce7e4baf6532190a358e6c75b1` |
| `docs/evidence/tasker-6.7.9-legacy-event-state-registry.json` | `0e335daa9ceb5e6fe13e7fa1d3f158d0e69b650cf9e86e3ef7aae1526dbaba4a` |
| `docs/evidence/tasker-6.7.9-event-state-parameter-schema.json` | `e2c0dd24b5c870663ec2e16ac2b239997e21a6c90c69e4623c81ea1c7122dac5` |
| `docs/evidence/tasker-6.7.9-identity-reconciliation.json` | `a7e83adf8f7a883cd7dbbcc4caadce91bf56e13cee70de2934119d585cef8a77` |
| `docs/evidence/tasker-6.7.9-defaults-and-enums.json` | `7526049090d670898885c7dc8edee1f3427242b3f2938bfe99d98e824c51aa07` |
| `docs/evidence/tasker-6.7.9-action-schema-static/provenance.json` | `388c7d341e11b6aef9c729f94aa59efcdf521905d5f7fd2fb5df5d64f2fc6f8d` |
| `docs/evidence/tasker-6.7.9-condition-static/provenance.json` | `9b714be510fb060af80167dd8cc0e452d7568c7b13d4add6b3ab3f75a0e8d41c` |
| `/tmp/takt-action-schema-static/ActionEdit.smali.txt` | `b08c306323fac1f69b47272dda474d523b6979c8a5973141d2c6bed9daa17e52` |
| `/tmp/takt-action-schema-static/wait-code30-facts.json` | `f455b3438a959196e1831727f156454cc343d8f00d7ba92635d517d510e22577` |
| `/tmp/takt-action-schema-static/wait-code30-boundaries.facts.json` | `5f798108d30051b04691197bc3c88b69222d5a06c37043a2657c84f03b288641` |
| `/tmp/takt-action-schema-static/yqg.waitVisibility.smali.txt` | `5a6f4e708204a6c79296e76925e2e6593026260b94aae76dc477e5d36880abac` |
| `/tmp/takt-action-schema-static/k.fieldEnabled.smali.txt` | `86ee6ccedf227bdc436d77f4e25e257d6da8d838c6237ea4e1031e8f56e95b4b` |
| `/tmp/takt-action-schema-static/k.fieldVisibility.smali.txt` | `5aa5d2cd04719689a37e21c048cd42ad04da826e327a64f723bf6fe5e115223e` |
| `/tmp/takt-action-schema-static/k.bindAction.smali.txt` | `b66d40acf19767dc3a0370919f340c04534b38d727df30d5b0ba64666727fc93` |
| `/tmp/takt-action-schema-static/p.postBindBase.smali.txt` | `7a69e32bc30fe45e34347ada7cab1153c17689c63352616dac3cfe038245f849` |
| `/tmp/takt-action-schema-static/p.postBindDelegated.smali.txt` | `f7ac032d557d6abc3b00da871af266a6d7a8d9686a09854da844bb1b25bc9119` |
| `/tmp/takt-action-schema-static/common-fields.facts.json` | `e5d7af3a133d94b4135f0045999dfa6677e6cb41d3de572063f474585905072b` |
| `/tmp/takt-boolean-static/c.smali.txt` | `4e494ee94818f96d3839f4734f660adff26d1682356d044b33213cff9c228f97` |
| `app/build.gradle.kts` | `d323dfe1ad059a9bb29753b7ffa0f9a77d27c149317ca9f6ac5e91d353156987` |
| `app/src/main/AndroidManifest.xml` | `febaa241cedcfc16d5799ab47997dee18b7615fd94662d90480a785661c367c1` |
| `app/src/main/kotlin/dev/neo/takt/runtime/AndroidScheduler.kt` | `1a5961d66ef93ceed7545c711aa1b31d26ef0042192708711effeb802fdd1b27` |
| `app/src/main/kotlin/dev/neo/takt/runtime/Receivers.kt` | `c444619d284f6fb4d22c1c0c878d47c7299118957b1710a9a5ea09f8517adc9c` |
| `app/src/main/kotlin/dev/neo/takt/runtime/PowerMonitorService.kt` | `3eff3ac6a364a87d9d5b16a50bcebfe13ba2b6878e6f90797c3ec57148385e04` |
| `app/src/main/kotlin/dev/neo/takt/runtime/PlatformDriver.kt` | `de9ae3631327b2f8daf6e289bbb80d279b918e6fda38f1f6009a483e5a669192` |
| `app/src/main/kotlin/dev/neo/takt/runtime/AutomationWorker.kt` | `b660d36b1d3aa187e0b8449ef8ffa02a0e86e33beac5a286ff8ec5f93e401be0` |
| `core/src/main/kotlin/dev/neo/takt/core/Validation.kt` | `7c53efaad51e236f6cf715e2d5caa409e1473bd11a73169b2b1d57df3d5d60a1` |
| `core/src/main/kotlin/dev/neo/takt/core/ActionGuardMatcher.kt` | `2fe1802e8f6620960f4a794deaa5b8e4c3743642752d44e790ff7e81b419e0aa` |
| `core/src/main/kotlin/dev/neo/takt/core/WorkflowEngine.kt` | `94fa007ce60f7f5a21bdcaf876459937a19690b4200587d7719f9a0cc940537b` |

## Focused delivery validation

Executed after resuming the interrupted evidence delivery: Python standard-library `json`, `re`, `pathlib` and `hashlib` assertions, scoped to the five evidence files and their referenced inputs. No build, product test suite, device run, APK extraction or model API was invoked.

- Five JSON artifacts parsed with a duplicate-key-rejecting object hook: passed; no duplicate keys.
- 54 JSON pointer references resolved, including structured source anchors: passed. Initial checks exposed invalid/compound pointers; these were corrected before the final passing run.
- 22 structured source-file anchors exist; every supplied line range lies within its source file: passed. Method names are research anchors, not automatically verified symbol identities.
- Count assertions: 431 action records, 1,382 action fields, 91 events, 52 states, 273 context fields, six profile-family slices, 76 unique modern rename-hint codes, and 15 context rename fields: passed.
- Decision vocabulary assertions (`adopt`, `rename`, `diverge` or unresolved `null`) and partial/open statuses: passed.
- Bytecode-body marker scan on the five new evidence JSON files: passed; none found.
- All 33 recorded SHA-256 input hashes, including the pinned APK, matched current files; changed inputs: zero.

These checks establish artifact integrity and reference resolution, not native semantic completeness or runtime parity. Every B02/B05/B07/B08/B09 item remains open as detailed above and in its JSON artifact.
