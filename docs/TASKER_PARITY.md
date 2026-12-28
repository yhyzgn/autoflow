# Takt · Tasker parity construction and acceptance map

> Status: specification and acceptance map, not evidence of implemented Tasker parity. The first complete version requires the entire fixed 6.7.9 configuration baseline. Complete design precedes that delivery. The [development design](DEVELOPMENT_DESIGN.md) describes the 0.1.0 research/development baseline and its regression rules, not complete-first-version acceptance; [README](../README.md) uses the same distinction.

## 1. Evidence boundary and counts

The parity baseline is the official stable **Tasker 6.7.9** artifact. The English Userguide is unversioned (“5.0+”), so its A-Z lists are a **bounded legacy inventory**, not complete current-stable product scope. Stable release notes, including v6.7.8 (2026-11-02), add required capabilities absent from those lists. Android 8.0/API26 remains Takt's hard support floor; newer capabilities are conditional by actual API.

- **Current unversioned help directory:** 512 detailed pages: 382 action-help, 79 event-help, 51 state-help pages. The official `auto_index.html` fetches this directory and name XML at runtime; reading its static HTML or only legacy A-Z misses current identities. These are help-page counts, not a count of executable native capabilities: setup pages, aliases and the deprecated marker remain distinct.
- **Pinned 6.7.9 APK:** 445 `an_` action-name labels, 95 `en_` event-name labels, 52 `sn_` state-name labels and 32 `cn_` category labels. Resource presence does not prove active functionality, category membership or a complete schema.
- **Pinned APK description metadata:** 412 numeric action IDs, 91 event IDs and 52 state IDs. Only 8 action records and 1 event record contain sparse argument-index help: 14 argument facts total, no complete native form schemas. The metadata's `version: 1` is its format version, not the Tasker version.
- **Public code mappings:** 438 action, 91 event and 56 state numeric identities, excluding two sentinels in each source. These sources are unversioned and demonstrably differ from the pinned APK; they are interoperability evidence, not a synchronized stable manifest.
- **Legacy A-Z:** 278 action headings (277 action entries plus `Deprecated`), 51 event headings and 43 state headings; 6 profile families and 16 legacy scene element types. These remain source-specific snapshots, not stable totals. Earlier emphasis-based extraction produced 82 groups of candidate text and 290 empty groups; **those are not verified parameter schemas or reliable field counts**.
- **Reachable parameter evidence:** 53 detailed-help records with 173 named/semantic field-evidence records; 76 shared-schema groups with 196 field identities, plus a separately labelled picker addendum; six profile-family schemas; 34 Scenes V2 components and 339 factual schema-table rows; 92 published WebView bridge signatures with 204 typed fields. A semantic label is not necessarily the exact native UI label; uncertain labels remain unresolved in their source record. Each set remains partial or bridge-specific, never a complete native UI schema. Pinned [action-schema static evidence](evidence/tasker-6.7.9-action-schema-static/provenance.json) adds source-derived Wait field metadata and common If/Label/Continue Task After Error configuration and storage facts, not native execution or a complete schema; Wait variable-input support, category display meaning, save validation, full visibility and outputs remain unknown.
- **Release reconciliation:** 120 deduplicated native additions (93 actions, 20 events, 6 states, 1 category) and 209 schema-modification records across 20 linked v5.0–v6.3 release pages; 32 separately retained v6.4–v6.7 addition/delta records. Sources overlap: **do not sum these counts into a product total**. Stable inventory/model gates remain blocked.

Stable scope explicitly includes legacy supported configuration, **Scenes V2**, responsive component/modifier trees, its actions/events, Widget V2, new native actions/events/states, structured variables/JSON writing, task/profile/project properties, plugin configuration, sharing/import/export and conditional privileged operations. Absence from legacy A-Z is not permission to exclude a stable feature.

The source boundary is the heading set below, not an inferred list from blogs, screenshots, or a third-party compatibility table:

- [Userguide index](https://tasker.joaoapps.com/userguide/en/index.html)
- [Action A-Z](https://tasker.joaoapps.com/userguide/en/help/ah_index.html)
- [Event A-Z](https://tasker.joaoapps.com/userguide/en/help/eh_index.html)
- [State A-Z](https://tasker.joaoapps.com/userguide/en/help/sh_index.html)
- [Flow Control](https://tasker.joaoapps.com/userguide/en/flowcontrol.html)
- [Variables](https://tasker.joaoapps.com/userguide/en/variables.html)
- [Tasks](https://tasker.joaoapps.com/userguide/en/tasks.html)
- [Scenes](https://tasker.joaoapps.com/userguide/en/scenes.html), [scene properties](https://tasker.joaoapps.com/userguide/en/activity_scenepropertiesedit.html), and [element properties/events](https://tasker.joaoapps.com/userguide/en/activity_elementedit.html)
- [Plugin library](https://tasker.joaoapps.com/pluginslibrary.html) and [developer integration](https://tasker.joaoapps.com/developers.html)
- [Intents](https://tasker.joaoapps.com/userguide/en/intents.html)
- [Official download page](https://tasker.joaoapps.com/download.html)
- [Release-note index](https://tasker.joaoapps.com/changes.html), [v6.7](https://tasker.joaoapps.com/changes/changes6.7.html), [v6.6](https://tasker.joaoapps.com/changes/changes6.6.html), [v6.5](https://tasker.joaoapps.com/changes/changes6.5.html), [v6.4](https://tasker.joaoapps.com/changes/changes6.4.html)
- [Scenes V2 manual](https://tasker.joaoapps.com/userguide/en/scenes_v2.html), [Scenes V2 WebView actions reference](https://tasker.joaoapps.com/userguide/en/scenes_v2/webview-actions.html)
- [Dynamic help index](https://tasker.joaoapps.com/userguide/en/help/auto_index.html), [actual help directory](https://tasker.joaoapps.com/userguide/en/help/), [help version hints](https://tasker.joaoapps.com/userguide/en/help/versions.json), and public [action](https://tasker.joaoapps.com/userguide/en/help/action_names.xml), [event](https://tasker.joaoapps.com/userguide/en/help/event_names.xml), [state](https://tasker.joaoapps.com/userguide/en/help/state_names.xml) name resources
- Developer-linked [ActionCodes](https://tasker.joaoapps.com/code/ActionCodes.java), [EventCodes](https://tasker.joaoapps.com/code/EventCodes.java), [StateCodes](https://tasker.joaoapps.com/code/StateCodes.java), [invocation/argument guide](https://tasker.joaoapps.com/invoketasks.html), and [TaskerIntent](https://tasker.joaoapps.com/code/TaskerIntent.java)
- Scenes V2's [published workspace](https://tasker.joaoapps.com/userguide/en/scenes_v2/workspace.zip), specifically its typed WebView bridge declarations; these describe the bridge, not native action forms

The catalog [`TASKER_PARITY_CATALOG.json`](TASKER_PARITY_CATALOG.json) preserves source-specific identities and URLs. Its `currentEvidence` is authoritative for current research: detailed help, pinned numeric metadata, public constants/name resources, shared schemas, release deltas, V2 tables and bridge signatures are deliberately separate. Legacy `unclassifiedMarkupNotFieldSchema` is not parameter evidence: bold/emphasized words can be warnings, app names or examples, not fields. `unclassifiedLabelCandidates` likewise are discovery candidates only. A named field is still incomplete until control type, default, enum, variable binding, visibility, validation and output semantics are established. No native form is certified parameter-complete; unknowns block model freeze.

### Version and Android-floor evidence

The official download page publishes a stable **Tasker 6.7.9** trial link for Android 5+. A read-only archive/SDK metadata inspection of that official APK reported package `net.dinglisch.android.taskerm`, `minSdk 27`, `targetSdk 36`, SHA-256 `4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06`. This is evidence for the inspected artifact only; it does not turn the unversioned help into a versioned schema and it does not raise Takt's Android floor. Takt must support API 26, while each capability remains conditional on the device OS, hardware, permission, role, helper app, plugin, root/ADB/Shizuku state, and distribution policy.

### Identity reconciliation and developer-source findings

The developer page really links the public Action/Event/State code classes. They add useful numeric identities absent from the legacy action list, for example `HTTP_REQUEST = 339`, `WIDGET_V2 = 461`, calendar operations `463`–`468` and keyboard operations `469`–`470`. They do **not** include newer `FORMAT_JSON`, Java Code or Scenes V2 identities. The pinned metadata adds 14 action numbers absent from the public mapping (473, 474, 477–485, 487, 488, 991), four event numbers (2102–2105), and state 198. Conversely, 40 public action numbers, four event numbers and five state numbers are absent from the metadata. Absence from this descriptive metadata does not establish removal or deprecation.

Public name XML counts are 396/78/48, also different from stable resource labels. Exact resource-key reconciliation finds 395/78/48 shared keys, 50/17/4 stable-only keys, one public-only action key and one changed action label. These are source differences, not added/removed executable counts. Keep numeric-code joins, title matches, aliases and inferred identity summaries independently labelled; never silently merge similarly named entries. The 153 public help-version hints are retained separately, including two keys absent from the fetched detailed directory (`ah_battery_saver_mode`, `sh_matter_light`). A help-version hint is not proof of stable introduction or synchronized documentation.

Following the actual developer links does **not** produce a complete native argument schema: the invocation guide explicitly directs action argument lists to the Tasker UI. TaskerIntent exposes argument transport overloads (string, integer, boolean and package/class), not per-action order/default/enum/visibility rules. Historical ZIP/Encrypt/Say examples are useful samples, not proof of current complete forms. Public Scenes V2 workspace types supply real bridge property types and optionality (e.g. HTTP request fields), but those facts cannot be promoted to native action form defaults or positional arguments. The APK's sparse argument facts improve this evidence without closing A1.

**A0 reconciliation work:** for every help key, resource key, numeric metadata ID, public constant and release addition, record an explicit alias/equivalence decision or unresolved join; distinguish active, deprecated, marker, helper/setup page and external-plugin capability. Map actual category membership only from evidence that associates a native identity with its category. Label dictionaries alone cannot do this. Resolve the current stable supported-set and native form ownership before claiming inventory completeness.

## 2. Current Takt coverage (honest baseline)

Observed source coverage is deliberately small:

- **Triggers:** 5 sealed types (`Manual`, `Once`, `Daily`, `Interval`, `DeviceEvent`) and 8 device events: 3 existing (charging connected, charging disconnected, boot completed) plus 5 new (screen off, screen on, Wi-Fi connected, Wi-Fi disconnected, low battery).
- **Actions:** 12 (`Notify`, `Wait`, `Vibrate`, `HttpRequest`, `SetVariable`, `Branch`, `Loop`, `WaitUntil`, `Stop`, `RingerMode`, `MediaVolume`, `ScreenBrightness`); structured forms, validation and canonical backup mappings are present. Ringer mode requires Do Not Disturb access; selecting vibration on a device without a vibrator fails before changing the ringer mode, reports “此设备没有振动器”, and never silently switches to mute. Media volume needs no special access; system brightness requires Modify system settings access and switches to manual brightness. Missing access or a rejected write fails the step and stops the run. Acceptance requires actual runtime and UI evidence for each declared OS and hardware/permission condition; compilation alone is not execution evidence, and scoped emulator results do not establish physical-device coverage or full native action parity.
- **Conditions:** charging, Wi-Fi and minimum battery remain a workflow-level AND gate. Four literal text/glob operators, six source-derived literal numeric-expression operators and ordered six-rank Boolean composition have scoped source implementations and 50/50 passed JVM core regressions. Narrow Android emulator acceptance for guard v2 composite/numeric behavior, editing, save/reopen and import/export round-trips passed on [API26: 17/17 baseline + 2/2 dark/font-1.5 executions](../.omx/artifacts/api26-acceptance-20261201T174733Z/results.json) and [API35: 14/14 baseline + 2/2 dark/font-1.5 executions, with prior GuardPattern 3/3 reused](../.omx/artifacts/api35-acceptance-20261201T174733Z/results.json); native Tasker execution acceptance remains outstanding. False records a redacted step-level skip and continues; invalid maths is false even for numeric inequality, while structural/budget/depth errors fail the guard. Literal operands remain unexpanded; full native variable-aware conditions, regex execution and the unchanged A0–J scope remain required.
- **Flow:** ordered lists, nested true/false branch, template substitution, count/list loops (1–100 rounds/items, optional local variable), wait-until device condition (1–60-second checks, 1–300-second timeout with end/continue), explicit successful stop and nearest-loop break, stop-on-first-error, coroutine cancellation propagation. Existing 8-minute run budget remains; record cap is 200 steps including a reserved explicit limit-failure step. No labels/Goto, Perform Task/task calls, priorities, configurable collision policy, return values, or parallel scheduling; these remain full-parity gaps. Source/core/compile evidence does not replace device acceptance.
- **Runtime:** private JSON workspace, alarm/worker scheduling, power monitor, notification/vibration/HTTPS platform drivers, step/run records, import/export and pause semantics for the 0.1.0 research/development baseline model, not the complete-first-version contract.
- **Partial overlaps, not whole-action absence:** Notify overlaps notification configuration; Wait overlaps a limited delay; Vibrate overlaps one-shot vibration; HttpRequest overlaps part of HTTP requests; SetVariable overlaps scalar assignment; Branch overlaps simple equality branching. Missing fields/options, condition/error/output behavior and stable extensions must be completed for each.
- **Not represented by the observed model:** full profile/context composition, remaining legacy action/event/state configuration, task/profile properties, arrays/global/structured/project variables, legacy scenes and Scenes V2, plugin protocol, external task calls, Tasker interchange, broad system/media/telephony/file/sensor/location/UI actions and privileged operations. No catalog entry is accepted merely because a loosely related Takt action exists.

A label in an editor is not coverage. A capability is only “implemented” after configuration, validation, required permission/role/helper checks, API guard, execution, cancellation, result/error logging, persistence/import-export, and device evidence all exist.

## 3. Target model and non-negotiable invariants

Use a versioned canonical graph, not a giant action registry or a `when` file. Keep the current `Automation` model migratable, but add narrow typed seams:

- **Profile:** enabled state, one or more context clauses, enter/exit task references, collision/priority policy, and user-visible availability diagnostics.
- **Context:** `application`, `time`, `day`, `location`, `state`, or `event`; event is edge-triggered, state is level-triggered, and time/location have explicit enter/exit/precision semantics.
- **Task:** named or anonymous ordered action nodes; optional labels; child-task calls; result contract; priority, collision, keep-running and cancellation policy.
- **Action:** stable type ID, versioned parameter object, optional per-action condition, capability/permission requirements, sensitive-field policy, and typed output mapping.
- **Data:** local task/scene variables, global variables, arrays, and structured values with explicit type/scope/serialization rules. Never coerce an unknown value to an empty string.
- **Scene:** scene properties, element tree, geometry/content/background, action-bar entries, and element/scene event task bindings.
- **Extension:** plugin identity, action/event/state kind, configuration payload, protocol version, exported result/update contract, permission manifest, and unavailable/error reason.
- **Run evidence:** queued/started/paused/cancelled/interrupted/failed/succeeded/skipped result, action path, output metadata, redaction, and cancellation cause. External side effects are never falsely rolled back.

Invariants for every capability:

1. Validate the complete configuration before publishing or importing it; reject unknown schema versions and preserve the old snapshot on failure.
2. Resolve variables only at the documented boundary and retain type/scope; redact credentials, request bodies, notification contents, and sensitive outputs from logs.
3. Compute required runtime permissions/roles/helpers/plugins before execution; distinguish missing, denied, unsupported, revoked, and temporarily unavailable.
4. Guard every API newer than API 26 and report unavailable behavior instead of silently emulating it or claiming success.
5. Propagate cancellation through waits, network/IPC, child tasks and scene callbacks; stop future actions while recording what already happened.
6. Define duplicate/concurrent behavior per task/profile (ignore, abort-existing, or run-concurrently only where safe) and test it under process death/restart.
7. Persist enough evidence to explain why a profile did not fire, why an action skipped, and which side effects preceded cancellation.

## 4. Dependency-ordered construction map

Each phase below is an exit gate, not a suggestion. Phases can only be parallelized where their input schema and capability contracts are already frozen.

### A — Inventory, schema evidence, and model freeze (separate gates)

**A0 — Inventory gate, currently BLOCKED for stable 6.7.9:** reconcile the complete source-specific inventories above, all supported legacy items, release additions/deltas through 6.7, and stable resource/numeric identities. Use the explicit reconciliation rules in §1; retain aliases and discrepancies, and never sum overlapping counts. A title with an evidence status closes only an inventory row, never a parameter schema.

**A1 — Parameter-complete gate, currently BLOCKED:** capture every reachable field/option/default/type/output from detailed help, release notes, stable resource metadata, and finally unmodified authorized UI where indispensable. Each field records source, type/default/enum evidence and exact unresolved aspects. Include common If/Label/Continue Task After Error fields where applicable, output-prefix fields, task/profile/project properties, scenes, components/modifiers/events, variables, plugins, shared configuration and settings. No blanket unknown may replace a documented field name.

**A2 — Model-freeze gate, currently BLOCKED:** only after A1 is complete, freeze versioned canonical schemas, variable/interpolation and output contracts, permission/API/helper requirements, validation, migration and import/export fixtures. Every required configuration field must round-trip without loss. Unknown defaults, conditional visibility or missing enum members are blockers; an evidence-status label is not a substitute.

Per-item status remains independent: inventory, parameters, model, UI, runtime and device evidence. Fully evidenced local schemas may be designed, frozen and implemented as internal construction slices while other evidence remains unresolved; see §7 for an immediately runnable engineering assignment. Neither such slices, a polished baseline UI nor the first APK are the first **complete** parity version. The complete-first-version scope remains unchanged.

### B — Context/profile engine

Implement the six official context families with separate adapters and one common profile state machine:

- **Application:** package/activity matching, foreground/background transition, accessibility/usage access limitations, and API/vendor failure diagnostics.
- **Time and Day:** one-shot, repeat windows, days/month/date rules, timezone/DST behavior, exact/inexact policy, missed-window policy, and alarm permission behavior.
- **Location:** provider choice, geofence/radius, enter/exit, foreground/background location permissions, approximate-location degradation, battery policy, and no-fix states.
- **State:** level predicates (connectivity, power, display, sensors, telephony, media, device status, variables), polling/listener strategy, debounce, and revocation behavior.
- **Event:** broadcasts, intents, notification/package/file/input/telephony/media events, event payload variables, receiver restrictions, ordered-broadcast stop semantics, and duplicate suppression.
- **Profile composition:** the documented profile contexts use ALL conjunction with per-state inversion; action conditions separately support Boolean combinations. Preserve enter/exit tasks, priority/order/restore/cooldown properties, profile activation evidence, and stale-context reconciliation after boot, time change, process death and permission changes. Do not invent arbitrary OR-profile semantics as a substitute for the documented model.

**Exit:** every context has configuration, validation, permission/role diagnosis, API-26 guard, scheduling/listening, cancellation, persisted reason, and API26/API35 tests. Unsupported contexts remain selectable only as clearly unavailable configurations, never as successful no-ops.

### C — Task, flow, error, cancellation, and concurrency

Implement the documented flow/control surface before adding hundreds of platform actions:

- Per-action conditions with the official operator set: equals, not-equals, match/not-match, regex match/not-match, numeric less/greater/equal/not-equal, even/odd, and set/not-set.
- `If/Else/End If`, `For/End For`, `Goto` (label/top/end-loop/end-if), `Perform Task`, `Return`, `Stop`, `Wait`, and `Wait Until`; bounded loop/call depth, runtime budget, and clear malformed-control-flow errors.
- Named/anonymous tasks, task priorities, same-profile ordering, collision policy, action groups, child input/output, task-local result, and run-log semantics.
- Cancellation causes (user, profile deactivation, global pause, permission loss, timeout, process interruption), cancellation-safe IO, and no implicit replay of acknowledged side effects.

**Exit:** deterministic traces cover nested branches, loops, child tasks, return values, skipped conditions, errors, cancellation at every blocking boundary, duplicate triggers, and process death. No action can hang indefinitely without a bounded policy.

### D — Variables, arrays, and structured values

Preserve documented Tasker semantics at the compatibility boundary rather than substituting an unrelated typed-variable model:

- case-sensitive `%` identifiers, lowercase task/scene locals versus capital-containing globals, lifetime, escaping and indirection; an uninitialized text substitution retains its token, while documented maths handling differs;
- numbered-variable pseudo-arrays with index/range, count, matching, split/join/clear/push/pop/process, multiple-index and documented separator behavior;
- structured JSON, HTML/XML and CSV access, smart search, structure typing and the newer JSON dot-path writing actions, with explicit size/depth and sensitivity limits;
- all built-in runtime variables and event/task payload arrays, including availability/version/API conditions; 79 labelled built-in groups captured from the variable guide are a bounded evidence set, not a complete stable count;
- Project/Profile/Task declarations, picker types, immutable/exported-value behavior and per-type configuration; finish the documented missing form fields instead of using an opaque text substitute;
- child-task argument/result and scene-local sharing semantics, with global persistence and atomic updates. Internal canonical representation is an implementation choice; imported/exported and executed behavior must retain the documented distinctions.

**Exit:** values round-trip through configuration/import/export without scope leakage; logs and crash reports prove redaction; limits prevent memory/recursion abuse.

### E — Native action families (all catalog entries)

The following are **proposed Takt responsibility boundaries**, not source-proven native Tasker categories. Preserve actual native category identities only where primary UI/APK metadata establishes them. Implement all stable-baseline actions, not merely the 277 entries of the legacy A-Z source, behind the same configuration-to-result contract:

- **Flow/task:** control, task calls, returns, waits, labels, conditions, stop/abort.
- **Variables/arrays/data:** variable, array, math, conversion, matching, JSON/structured data.
- **Alert/notification/UI:** flash, popup, notification, sound, vibration, status bar, clipboard, input, keyguard, display.
- **Audio/media/camera:** volume, ringer, media controls, speech, recording, photo/video, screenshot, effects.
- **Network/radio/location:** Wi-Fi, Bluetooth, mobile data, NFC, tethering, GPS/location, HTTP, network tests.
- **Files/storage/crypto:** file/line/binary IO, directory operations, SAF/document URIs, archive, image, encryption, backup.
- **Phone/messaging/contacts/calendar:** calls, SMS/MMS, contacts, call log, calendar, alarm, telephony state.
- **System/settings/apps:** launch/kill/enable/disable, intents, package/app tests, system settings, reboot/root-only operations.
- **Scenes/elements:** scene lifecycle, element property/action, geometry/animation, and zoom families.
- **Plugin and third-party:** action plugin configuration, external applications, and capability discovery.

For every supported stable action identity, including but not limited to the 277 legacy entries, the implementation record must include the exact family identity (or an unresolved blocker), complete parameter schema, common action fields, output variables, side effects, permission/role/helper/plugin conditions, API guards, failure/cancel behavior, serialization version and positive/negative execution evidence. `Deprecated` is a marker, not an executable action. A setup-help page is not a new native action merely because it has an `ah_` URL.

**Exit:** the catalog has no unowned action; unavailable/root/ADB/special-permission/helper/plugin features report their condition explicitly; no menu entry is merely a stub.

### F — Scenes, elements, properties, and events

Implement scenes as a separate persisted graph, not as a special notification action:

- scene types/properties: Overlay, Dialog, Activity; geometry by orientation; orientation; action-bar style/title/subtitle/icon/tab labels; action-bar items with icon/label/task;
- element types: all 16 indexed types, each with its UI/content/background/items schema and geometry;
- element actions: create/destroy/show/hide/edit and property actions (position, size, depth, visibility, text/value/color/image/video/map/web controls, GeoMarkers);
- scene events: key/home tap/tab tap; element events Text Changed, Change, Focus, Tap/Long Tap, Value Selected, Item Tap/Long Tap, Stroke, Item Select, Link Tap, Page Loaded, Video;
- event-local variables, event task priority, lifecycle and visibility, accessibility, orientation, configuration validation, and API/device limitations.

**Exit:** each element's supported tabs/properties/events and unsupported behavior are explicit; scene actions cannot target an uncreated scene; event tasks cancel with scene destruction and produce run evidence.

#### F2 — Scenes V2 is required, not optional

Use the official v6.7 manual and release notes to model a responsive component tree with per-component properties, ordered modifiers, state-variable mapping, Provides inheritance, Show When/Enabled expressions, event handlers, ordered event actions, animations, JSON/file synchronization, component templates, display/overlay properties and all task integration actions. Legacy scene geometry is not a substitute.

The current manual exposes **34 component identities**, retained verbatim in the catalog: Column, Row, Box, FlowRow, FlowColumn, FlexBox, Card, Scaffold, FloatingActionButton, TopAppBar, BottomAppBar, NavigationBar, NavigationItem, Dropdown, Spacer, Variable, ArraysMergeTemplate, Placeholder, Text, Image, Divider, ProgressBar, WebView, Button, IconButton, Switch, Checkbox, TextInput, Slider, RangeSlider, SegmentedButtonRow, Segment, Camera and Video. Preserve component-specific slots/properties/defaults rather than mapping these to a generic box. Required display modes cover the documented Fullscreen/Dialog/Overlay and result variants, AccessibilityOverlay/result, Dream and Physical Display; availability is API/device dependent.

The 339 retained V2 table rows include component properties/defaults/enums, slots, modifiers, screen settings, component actions, 28 event-table rows and 12 event-action rows (source rows, not deduplicated counts). Cover shared ID, Show When, Enabled, Provides inheritance, state/output mapping, Apply When and modifier order; animation/visibility; click/hold/multi-click/swipe, input/key/slider/scroll, media/WebView and screen/variable events; task/command/output/dismiss/cancel/component-action/event dispatch. The current help directory identifies **eight** V2 task integration action pages: Show, Dismiss, Update, Update Overlay, Get Values, Wait For Result, Run Action and Trigger Event. Preserve their exact help keys; notably Run Action uses `ah_execute_scene_v2_component_action` and Get Values uses `ah_get_scene_v2_element_value`. Resolve native IDs and aliases at A0 rather than counting UI labels as new actions. All eight operations and the separate Scene V2 Event are required.


### G — Plugins and external protocol

Use the official plugin-library contract as a compatibility boundary, not as arbitrary exported activities:

- action configuration activity uses the documented Tasker edit-setting intent and returns a versioned configuration payload; runner returns success, output, or error;
- event configuration uses the documented event-edit intent and a trigger/update/result contract;
- state configuration uses the documented condition-edit intent and satisfied/unsatisfied/update contract;
- persist plugin package/signature/version, configuration payload, declared variables, permissions, and unavailable reason;
- sandbox/timeout/cancel external calls, require user consent for sensitive plugin data, and never execute a plugin payload merely because it deserializes;
- support import/export as opaque, versioned plugin payloads with schema validation and migration; do not claim arbitrary third-party compatibility.

**Exit:** a controlled sample plugin action/event/state passes configure → persist → import/export → permission check → execute/update → cancel/error → log, with missing/changed plugin identity rejected safely.

### H — Persistence, import/export, sharing, and settings

Extend the existing atomic workspace model while preserving its research/development baseline safety and explicit old-data migration; its old schema/size/scope restrictions are not exclusions from the complete required configuration surface:

- versioned project/config package containing profiles, tasks, actions, variables declarations, scenes, plugin references and capability requirements;
- import as a validated, disabled, non-running copy; reject unknown versions, duplicate IDs, unsafe paths, excessive depth/size, invalid plugin payloads, and missing required fields atomically;
- export with explicit secret/sensitive-field review and redaction choice; preserve semantics, not transient run state;
- shared configuration via user-selected SAF URIs, intent/shortcut/widget entry points, and controlled external invocation; every entry observes pause, permission and concurrency guards;
- settings for global pause, permissions/roles, battery optimization, exact alarms, notification/accessibility/usage/location/overlay/plugin status, logs, migration, data deletion, and capability diagnostics.

**Exit:** round-trip tests preserve every declared field and unknown-field policy; an interrupted write cannot replace the previous valid snapshot; shared entry points cannot bypass validation or pause.

### I — Android API floor and conditional capability matrix

Maintain a capability matrix for API 26, API 27–33, API 34+, and newer optional APIs. Each row must identify the guarded API call, manifest/runtime permission, special access/role, user settings path, helper/plugin/root/ADB/Shizuku dependency, background restriction, fallback (if any), and observable unavailable result.

Examples that must not be hidden:

- API 33 notification runtime permission; API 34+ foreground-service type/policy constraints.
- Exact alarm authorization and alarm/worker distinction; exact trigger does not guarantee immediate worker execution.
- Background location, notification listener, accessibility, usage access, overlay, battery optimization exemption, VPN, media projection, camera/microphone, telephony/SMS, calendar/contacts, storage/SAF, Bluetooth/nearby-device permissions.
- Root, ADB, Shizuku, OEM APIs, third-party app and hardware dependencies; these are conditional capability states, not blanket exclusions and not universal promises.
- Android's [API-level support guidance](https://developer.android.com/training/basics/supporting-devices/platforms) requires runtime version checks for newer APIs; setting minSdk alone is not a guard. Android 8.0 already imposes [background service and implicit-broadcast restrictions](https://developer.android.com/about/versions/oreo/background).
- Current [foreground-service background-start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) include target/API31 restrictions and API34 while-in-use checks; a nominally granted camera/microphone/location permission is not proof a background start is allowed. [Exact alarm documentation](https://developer.android.com/develop/background-work/services/alarms/schedule) separately defines special access, revocation and rescheduling. Family-specific API references remain required before an individual matrix row is complete.

**Exit:** every capability has a reportable support state on API 26 and API 35; runtime calls are version-guarded; denied/revoked/unsupported paths are tested and logged without false success.

### J — Complete Compose configuration UX (required construction gate)

**Execution priority:** modern, responsive and lively Compose UI/interaction is the current delivery priority. The existing baseline UI can be polished immediately against its already implemented contracts, independently of unresolved full-parity evidence; use restrained purposeful motion, clear hierarchy, responsive feedback and accessible reduced-motion behavior. This does not waive A1/A2 or the complete-editor gate below. A more polished six-action baseline still represents six actions, not every Tasker configuration. UI implementation belongs to the UI owner; API26 fixtures/device work and final integrated checks remain with QA after source freeze.

Depends on A2 plus the relevant B–I capability contracts; it can land family by family but cannot be waived for runtime-only completion. Build a searchable action/context library with actual native identity, Takt grouping, availability/permission diagnosis and no fake working entries. Every parameter requires a complete editor: scalar/multiline/password text, number/range/unit/duration/time/date, bool/tri-state, fixed/dynamic single/multi-select, variable binding/expression/condition tree, arrays/maps/structured JSON, URI/SAF/app/contact/calendar/device/icon/color/image selectors, task/profile/project/scene/component references, ordered collections and plugin-owned configuration.

Expose advanced/conditional options without dropping hidden values, common If/Label/Continue Task After Error/output-prefix fields when applicable, inline validation/error paths, required permissions/helpers, explicit unsupported API states, safe test/run/cancel, output-variable mapping and redacted results. Profile enter/exit tasks, task priority/collision and variable scope must be editable; legacy and V2 scene tree/property/modifier/state/event/action/animation editors must be real Compose experiences, not JSON-only substitutes. JSON is an advanced view of the same canonical model.

**Exit, currently BLOCKED:** every stable configuration type and field can be created, edited, validated, saved, re-opened, imported/exported and executed or explicitly diagnosed as unavailable. UI/model round-trip preserves advanced/conditional fields; search finds every action; TalkBack, large text, keyboard navigation and error focus work. A six-action editor, disabled placeholder button, generated schema name or successful runtime driver alone does not pass.


## 5. Acceptance evidence and status vocabulary

Use these independent statuses in the catalog and implementation records:

- `index-complete`: item appears in a bounded official index snapshot.
- `parameter-complete`: every field/type/default/option and variable/output rule has primary evidence; unknowns are listed.
- `model-complete`: canonical schema, migration, validation, sensitivity and import/export rules exist.
- `runtime-complete`: permission/role/helper checks, API guards, execution, cancellation, failure/result logging exist.
- `device-verified`: positive and negative tests on the declared API/device/permission matrix exist.
- `conditional`: works only with explicit OS, hardware, helper, plugin, root/ADB/Shizuku or special-permission conditions.
- `unsupported`: explicitly rejected with a user-visible reason; never represented as a successful no-op.

A phase exits only when its records, tests, and diagnostics satisfy the status vocabulary. “Listed in the action menu”, “deserializes”, “API exists”, or “APK builds” is not acceptance.

### UI and functional quality gate

UI and functional quality require observable acceptance: coherent Compose hierarchy and interaction states; complete advanced and conditional parameter editing; accessible focus, labels, TalkBack and large text; real permission/unavailable/error/empty/loading states; cancellation and recovery; and traceable source-to-schema-to-editor-to-runtime behavior. JSON-only editors, placeholder controls, silently discarded fields, unsupported operations reported as successful, and directory/field counts presented as implemented parity all fail this gate.

Each family needs both configuration round-trip evidence and positive/negative execution evidence, plus UI inspection of the actual rendered flows on the relevant API/device matrix. A build, a static schema, a screenshot alone or this planning document cannot substitute for that combined evidence.

### Legacy debt policy: APK as evidence, not design target

Tasker's pinned APK records what the legacy product actually does, including accumulated naming drift, extraction mistakes, and historical behavior that may be unsound. Takt uses that APK as evidence for compatibility decisions, not as an instruction to reproduce every quirk; stable behavior is adopted only after validation against Takt's model and requirements.

Every extracted fact that reaches a design must carry a `taktDecision`:

- `adopt`: the behavior is sound and Takt copies it.
- `rename`: the behavior is copied, but Takt uses clear naming; naming drift is always `rename`. Known examples include `an_notification_vibrate` pointing to help page `ah_system_notification_vibrate`, `cn_dialog` labeled “Settings”, `cn_task_control` labeled “Task”, and category code 140 mapping to a `blank` resource with an empty label (see [static schema provenance](evidence/tasker-6.7.9-action-schema-static/provenance.json) and [identity reconciliation](evidence/tasker-6.7.9-identity-reconciliation.json)).
- `diverge`: Takt deliberately does not copy the behavior; cite the defect and state what Takt does instead.

Semantic contradictions are decided per item at A1 with the reason recorded, never silently normalized.

Known diverge candidates from §8 (candidates, not decisions yet; A1 must record the final reason and Takt behavior):

- Empty glob pattern: the guide says an empty pattern matches everything, while the pinned APK's `Expr.k` returns false.
- Case sensitivity: the guide says uppercase anywhere controls the whole pattern, while the pinned APK applies case sensitivity per alternative.
- `cn_dialog` = “Settings” label: candidate for divergence from the legacy label, pending the A1 decision.

This policy does not reduce scope: every stable capability still needs configuration, validation, and execution evidence; it only governs whether Tasker's exact quirk is copied.

```mermaid
flowchart LR
    Evidence[Official index and primary schema evidence] --> Model[Versioned model and migrations]
    Model --> Validate[Validation and capability requirements]
    Validate --> Permissions[Permission/API/helper/plugin guards]
    Permissions --> Execute[Execution, scenes, and cancellation]
    Execute --> Result[Result, redacted logs, persistence, import/export]
    Result --> Device[API26/API35 and conditional-device evidence]
```

## 6. Known evidence gaps (must remain visible)

- Detailed public help, shared guides, release notes, public code/name resources and pinned APK metadata supply considerably more than legacy A-Z, but no one of them supplies a complete version-pinned native form schema. Missing controls/defaults/enums/order/visibility must remain explicit; emphasis-derived legacy labels are not trusted fields.
- Current native category labels are captured, but action-to-category membership and a complete stable identity reconciliation remain unresolved. Public code mappings demonstrably omit some pinned numeric metadata and include others absent from it; neither list is an automatic removal list.
- The public plugin list explicitly says it is incomplete. Plugin compatibility is therefore a protocol capability, not a finite list of plugin names.
- The official 6.7.9 trial APK is API 27+, so it cannot be used as evidence that Tasker or Takt supports API 26 behavior. Takt API26 acceptance requires independent Android documentation and Takt runtime tests.
- Shared-schema conflicts are catalogued, not silently normalized: task/test priorities differ across guide pages; Boolean-operator prose counts conflict with its names; legacy global-array event behavior and `%errmsg` claims conflict with newer release notes. Resolve these against version-pinned authorized UI/runtime evidence before freezing compatibility semantics.
- Published bridge types and V2 property/default tables are real parameter evidence, but are not a native argument schema. Scoped-variable declaration forms, complete preference selectors/defaults, Tasker XML storage/import-export schemas, plugin-specific fields and exhaustive per-capability API26–36 support remain A1/A2 blockers.

## 7. Historical construction baseline: literal-only exact text Equals

**Construction slice, not a reduced first release:** this initial per-action literal-text equality contract established the editor, canonical persistence, validator, engine and step-evidence seams. Section 8 extends those seams with four literal comparison operators, literal numeric expressions and the six-rank composite guard, with core regression coverage. Android platform, Compose and native Tasker acceptance for that extension remain outstanding. Neither slice certifies the entire native If form, action applicability, variable resolver or remaining operators. All remain required for the complete first version. Global A0/A1/A2 uncertainty must not block implementing a fully specified local contract.

**Primary evidence:** [Action Edit](https://tasker.joaoapps.com/userguide/en/activity_actionedit.html) names the left-hand side, operator and right-hand side and says a failing condition skips the action; [Flow Control](https://tasker.joaoapps.com/userguide/en/flowcontrol.html) defines `Equals (eq)` as identical parameters. Thus this slice requires no guessed native default, numerical coercion, plugin or newer Android API. Only the literal-operand sub-schema is frozen here; `%` variables are not silently treated as already-compatible bindings.

**Archived native configuration evidence:** the [Tasker 6.7.9 native provenance](evidence/tasker-6.7.9-api30/provenance.json) records Notify common If and independent If forms accepting fixed-text operands, retaining them after save/reopen, and preserving them in a formal XML export. Native execution semantics were not tested.

1. **Model and compatibility:** add an optional condition to an existing executable action, with two explicitly present literal-string operands and operator `eq`. Preserve text exactly: no trimming, case folding, normalization or numeric conversion. Empty strings are explicit string values, not absent fields. A missing condition on an old 0.1.0 action means unconditional execution as an explicit Takt migration decision, not a claimed Tasker UI default. Reject unknown condition versions/operators atomically rather than dropping them; preserve every old action field and baseline constraint.
2. **Complete slice editor:** offer a real per-action condition editor with left/right text, an unambiguous literal-operand mode and the implemented Equals operator. Support add/edit/remove, accessible labels, inline validation, draft recovery, save/reopen, and import/export round-trip. Other required operators and variable binding must not appear as falsely working controls; their absence keeps the full-editor gate open. Do not substitute a Branch node or raw JSON field for the per-action editor.
3. **Runtime contract:** check cancellation, evaluate the predicate immediately before dispatch, and check cancellation again before an allowed driver call. False means a redacted **step-level skipped** result and continuation to the following action, not skipping the whole task or calling the driver. True enters the unchanged real permission/API/execution/error/cancellation path. No new permissions are needed for equality itself; the selected action still needs its own permissions. Do not log either operand or resolved values.
4. **Persistence and failure:** version the new representation and explicitly migrate old snapshots; exercise draft, private workspace and SAF exchange paths. Malformed/unknown conditions or failed writes retain the previous valid document. This is a real integrated change across existing model/validation/serialization/engine/editor seams, not a second registry or generic schema framework.
5. **Narrow acceptance:** deterministic cases for identical text, case differences, whitespace, explicit empty strings and different Unicode sequences; false predicates make zero driver calls while later steps execute; true predicates retain permission failure and cancellation; round-trip and rejection preserve old/new data; step evidence distinguishes skip from success without leaking operands. Then inspect the actual Compose create/edit/run/cancel flows on API26 and a newer Android API device after the slice's source freeze.

The work can start with the existing six executable actions and manual execution as an internal regression-safe construction slice. The first complete product still requires native variable-aware conditions, the full operator/combiner set and every other configuration family under the unchanged A0–J acceptance map.

## 8. Next condition contracts: textual operators and explicit blockers

The literal `eq` slice above is the existing construction baseline; its reported API26/API35 Takt acceptance is not native Tasker execution evidence. Literal **`neq`**, **`matches`** and **`not_matches`** now have frozen construction contracts below; implementation and acceptance are separate statuses, not presumed passed. Scoped static inspection of the pinned official APK contradicts the unversioned guide on empty glob patterns and cross-alternative case sensitivity. **Regex execution remains blocked** by its safety gate. None of these local slices changes the required A0–J scope, API26 floor, real Compose editor requirement, or complete-first-version gate.

### Sources and representation boundary

- [Flow Control](https://tasker.joaoapps.com/userguide/en/flowcontrol.html) defines the comparison operators and false-condition action skipping; [Pattern Matching](https://tasker.joaoapps.com/userguide/en/matching.html) supplies the glob rules and Java-regex reference; [Action Edit](https://tasker.joaoapps.com/userguide/en/activity_actionedit.html) supplies condition operands and Boolean prose. These pages are official but unversioned.
- The pinned [provenance](evidence/tasker-6.7.9-api30/provenance.json), [comparison selector top](evidence/tasker-6.7.9-api30/51-common-if-operator-options-top.xml), [comparison selector bottom](evidence/tasker-6.7.9-api30/52-common-if-operator-options-bottom.xml), and [Boolean selector](evidence/tasker-6.7.9-api30/57-common-if-boolean-choices.xml) establish actual 6.7.9 labels, not runtime semantics. The native negative glob label is **Doesn't Match**, whereas Flow Control calls it **Not Matches**.
- The [formal exported task](evidence/tasker-6.7.9-api30/130-ParityFormEvidence.tsk.xml) contains `ConditionList sr="if"`, `Condition sr="c0" ve="3"`, and separate `lhs`, `op`, `rhs` elements. Only `EQ` ↔ `<op>0</op>` is joined to saved/reopened forms. No other native comparison/Boolean numeric code is established; picker order is never a code mapping. No native XML import/round-trip or task execution is established by that archive.
- Suggested **Takt canonical wire values**, not native codes: `neq`, `matches`, `not_matches`, `matches_regex`, `not_matches_regex`. Extend the existing guard representation rather than adding another schema convention. Keep the editor's **Literal text** mode explicit: `%name`, `\%name`, and backslashes remain entered operand text in this mode, not Tasker variable bindings. A literal-only guard is not a complete Tasker-compatible condition. Native variable resolution remains required under D.
- Separate [static provenance](evidence/tasker-6.7.9-condition-static/provenance.json) pins the same official APK hash and records exact class/method descriptors, minimal relevant constants/instruction references and private artifact hashes. Full proprietary method excerpts remain outside the repository in `/tmp/takt-tasker-reference/condition-static`; published evidence contains behavior facts, not copied implementation. Static control flow is **not executed-probe evidence** or a complete UI form. `r1.c` resolves operands then calls `Expr.b(Resources,boolean,Expr.Op,left,right)`; the latter names enum members explicitly. No picker-order or ordinal-based XML code mapping is inferred.

### Literal composite guard v2 — core and narrow Android acceptance passed; native acceptance outstanding

**STATIC, not native execution evidence:** APK SHA-256 `4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06`; descriptor chain `s1.I(Context,Z,wp,Bundle,String)Z` → `s1.M(Context,Z,wp,Bundle,s1,s1$a,String)Z` → `r1.c(Context,Z,Expr$Op,wp,Bundle,String)Z` → `Expr.b(Resources,Z,Expr$Op,String,String)Z`. Minimal Boolean facts: ranks low→high `Xor < Or < And < Xor2 < Or2 < And2`; n-ary groups at each rank evaluate subgroups left-to-right lazily. AND stops on first false, OR on first true; XOR requires exactly one true subgroup and stops false on its second true, not parity. Empty lists are true. No proprietary bytecode is copied into this repository; no numeric/regex/variable or native upper-limit claim follows from these facts.

The Takt canonical guard has independent `version:2`, ordered `predicates` (`operator,left,right`) and exactly `max(0,N-1)` named `connectors`. Wire connector names are `And`, `Or`, `Xor`, `And2`, `Or2`, `Xor2` (Kotlin `AND`, `OR`, `XOR`, `AND_HIGH`, `OR_HIGH`, `XOR_HIGH`). Guard v1 is strict, lossless **read-only** migration to one predicate and no connectors; every write emits v2. Workspace schema remains **2**. Unknown versions, fields, operators, connectors and bad counts reject atomically without altering the saved snapshot. Complete structure is validated before lazy execution. Fixed redacted failures are never false or inverted success; cancellation propagates without dispatch.

The 500-predicate bound, 65536 UTF-16 units per operand, shared 4,000,000 evaluation budget across actual scans and all leaves (including equality and numeric work), and numeric expression depth 256 are **Takt safety policy**, not native Tasker limits. The composite/numeric implementation has 50/50 passed JVM core regressions and narrow Android emulator acceptance for platform evaluation, Compose editing, save/reopen and import/export round-trips: [API26 17/17 baseline + 2/2 dark/font-1.5](../.omx/artifacts/api26-acceptance-20261201T174733Z/results.json), [API35 14/14 baseline + 2/2 dark/font-1.5, with prior GuardPattern 3/3 reused](../.omx/artifacts/api35-acceptance-20261201T174733Z/results.json). Native Tasker execution corroboration remains outstanding. This slice does not close full native If editing, variable resolution, complete regex execution or any remaining A0–J gate.


### Closed literal numeric expression contract — core and narrow Android acceptance passed; native acceptance outstanding

**STATIC, not native execution evidence:** the same pinned APK's `Expr.b(Resources,Z,Expr$Op,String,String)Z` calls `Expr.d(String,Z,String,I)Double`, then `xd.b(String)D`; `Expr.j(D,I)D` quantizes a final finite operand using `BigDecimal(Double.toString)`, scale 10 and HALF_UP. The four maths comparisons consume both sides; `Expr.Op.hasRightSide` is false for Even/Odd. Source-derived grammar and wrapper boundaries are implemented in `TaskerNumericCondition.kt` and its focused tests, not inferred from a general-purpose arithmetic language or copied bytecode.

The six Takt canonical operators are `math_less_than`, `math_greater_than`, `math_equals`, `math_not_equals`, `even`, `odd`; these are not native XML codes and are available only in guard v2. This is **post-expansion literal-expression** evaluation: stored operands are not Tasker or Takt variable-expanded. The frozen grammar includes `+ - * / % ^`, left-associative powers, numeric-token signs rather than general unary operators, source-named single-argument functions/constants and numeric-prefix implicit multiplication. Unknown names, malformed brackets, blank arguments and repeated operators fail parsing; do not silently substitute another language's grammar.

Raw empty strings short-circuit before parsing: two empty operands make maths Equals true; exactly one empty operand makes maths Not Equals true; other empty comparisons and empty unary inputs are false. Otherwise operands are parsed and only their final NaN/Infinity is rejected, allowing source-defined intermediate non-finite arithmetic. Finite final operands are rounded as above before comparison. Even is rounded `lhs % 2.0 == 0`; Odd is `!= 0`, including finite fractional remainders. Neither parses RHS. Invalid maths is false even for maths Not Equals, never successful inversion; structural or budget/depth failures still fail the entire guard, and cancellation propagates.

The real guard editor offers all six numeric choices, hides but retains RHS for Even/Odd, and restores the old right text when returning to a binary operator. Draft/private/SAF canonical paths reuse guard v2; strict guard v1 migration remains restricted to its original four operators. Core regressions passed 50/50; narrow platform/Compose acceptance, including numeric-choice and unary-RHS behavior, composite save/reopen and exchange round-trips, passed on [API26 17/17 baseline + 2/2 dark/font-1.5](../.omx/artifacts/api26-acceptance-20261201T174733Z/results.json) and [API35 14/14 baseline + 2/2 dark/font-1.5, with prior GuardPattern 3/3 reused](../.omx/artifacts/api35-acceptance-20261201T174733Z/results.json). Native Tasker runtime acceptance remains outstanding. This closes a literal construction contract only: native variable resolution and full native condition forms remain required, as do regex and the unchanged A0–J scope.

### Closed literal not-equals contract

`neq(left, right) = !eq(left, right)`: both operands are required strings, including explicit empty strings. There is no trimming, case folding, normalization, numeric conversion, wildcard interpretation or variable expansion. Thus `neq("01", "1")`, `neq("a", "A")`, `neq("a", "a ")` and `neq("é", "é")` are true; `neq("", "")` and `neq("%name", "%name")` are false. This follows Flow Control's “not identical” definition and the existing explicit literal mode, not new native runtime evidence. Reuse §7's cancellation, false→redacted-step-skip-and-continue, true→normal-driver-path, atomic validation/persistence and Compose round-trip contracts.

### Pinned glob condition path (`matches` / `not_matches`)

The unversioned Pattern Matching guide states whole-target matching, `/` alternatives, `*` zero-or-more characters, `+` one-or-more, leading-`!` inversion, an empty pattern matching everything and uppercase anywhere controlling the entire pattern. **The pinned condition path differs on the last two points and on repeated edge wildcards.** The method evidence takes precedence for this artifact; keep the source conflict visible rather than silently “fixing” the native behavior into an ordinary glob.

In `Expr.b`, **both** `Matches` and `NotMatches` send the right operand through `Expr.a(Resources,String)` and then `Expr.l(pattern,target)`; negative matching complements the result. This adapter is not conditional on whether the operand came from a variable: supplying literal text does **not** bypass it. `Expr.l` calls `Expr.k(pattern,target,false)`. The separate `Expr.m` treats empty patterns as true, but **the condition dispatcher does not call it**. Thus a null/empty pattern yields **false** in this pinned condition helper, despite the public guide. Explicit literal operands are nonnull; `r1.l` substitutes empty only for null and otherwise preserves text before variable resolution.

**Pinned English value aliases, before glob normalization:** APK resource `0x7f131ce0` (`string/word_on`) has default value **`On`**; `0x7f131cdf` (`string/word_off`) has default value **`Off`**. These are the English fallback values, not inferred picker labels. `Expr.a` uses **case-sensitive `String.equals`** throughout: for a nonempty entire RHS, if it is not exactly `on` but equals the localized `word_on` resource value, append `/on`; otherwise, if it is not exactly `off` but equals localized `word_off`, append `/off`; otherwise preserve it. It does not trim, use ignoreCase, inspect alternatives, or remove `!` before this test. Therefore the English native adapter produces `On/on` from `On` and `Off/off` from `Off`; `on`, `off`, `ON`, `OFF`, `!On`, `On/x`, and whitespace-prefixed values stay unchanged. The [static fact provenance](evidence/tasker-6.7.9-condition-static/provenance.json) records both resource entries and the exact adapter conditions; these are static facts, not native-task execution observations.

**Current slice decision:** reproduce this pinned **English 6.7.9** behavior for `matches`/`not_matches` only, testing the **original entire RHS** before any glob normalization. An allocation-free effective constant `on` for original `On`, and `off` for original `Off`, is equivalent: its insensitive branch already includes every match of the original sensitive `On`/`Off` branch. Model, persistence and UI retain the entered original text. Every other RHS is unchanged; do not adapt a branch-local or post-inversion `On`/`Off`. `eq`/`neq` remain exact string comparisons. Native resource-dependent aliases in other locales are **unimplemented and unclosed**; explicit Literal text mode is not a reason to omit this adapter, and this English slice does not establish all-language native parity. No translation table or additional parameter abstraction is introduced.

Static-derived behavioral normalization of `Expr.k`; an independent bounded matcher must reproduce these outcomes, not copy the original implementation:

1. Return a result initialized to false if pattern is null/empty or target is null. Before ordinary glob handling, recognize `~R` and `!~R`, strip that prefix, invoke the regex helper, and invert only for `!~R`. These prefixes cannot silently become literal glob text while regex execution is unavailable.
2. Otherwise strip **one** leading `!` and remember one final union inversion. Do not recursively strip `!`. Strip **all** leading and trailing `/`, then split using Java `String.split("/")`. Empty internal alternatives survive; removed boundary slashes do not create universal alternatives. The entirely slash-stripped empty string supplies an empty-only alternative.
3. For **each alternative separately**, determine case sensitivity by `alternative.toLowerCase().equals(alternative)` with the **default locale**, not by an ASCII uppercase scan and not across the union. Equal means case-insensitive; unequal means case-sensitive. This contradicts the guide's `Help/*shell` whole-pattern example.
4. Separate maximal literal blocks from `*`/`+` runs. Preserve **every operator in interior wildcard runs** between literal blocks. A maximal **leading** run before the first literal block keeps **only its first operator**; a maximal **trailing** run after the last literal block keeps **only its last operator**. An alternative consisting **only of wildcards** keeps its first operator and, if its length exceeds one, its last operator. Thus `++a` behaves as `+a`, `a+++` as `a+`, `+++` as `++`, and `*+*` as `**` (including an empty match). Ordinary one-token-per-entered-wildcard behavior would be wrong.
5. Literal blocks have literal matching semantics, including regex punctuation and backslashes; there is no user-controlled regex grammar in them. Preserve whole blocks for insensitive matching: ICU full folding can change their matched length and must not be replaced by separate per-code-point comparisons. Wildcard and literal boundaries remain boundaries in the original target, not indexes into a globally folded copy.
6. Each `*` token becomes `.*`, each `+` becomes `.+`; compile using **DOTALL (`0x20`)**, plus **CASE_INSENSITIVE (`0x2`)** for an insensitive alternative. Call `Matcher.matches()` in the condition path, not `find()`; stop at the first successful alternative. Apply the saved single leading inversion after the union. `Expr.k` also has a separate `find=true` mode, but `Expr.l` passes false.

Static-derived condition expectations below are not device-run results. `not_matches` complements the helper Boolean:

| Target | Pattern | Pinned `matches` expectation |
| --- | --- | --- |
| empty or `anything` | empty | false (guide conflict) |
| empty / `a` | `/` | true / false |
| `a` / empty | `/a` or `a/` | true / false |
| empty / `b` / `c` | `a//b` | true / true / false |
| empty / `x` | `!` | false / true |
| `!x` / `x` | `!!x` | false / true |
| `!x` / `x` | `a/!x` | true / false |
| `eggSHELL` | `Help/*shell` | true (per-alternative insensitive branch; guide conflict) |
| empty / newline | `+` | false / true (DOTALL) |
| `xa` / `xxa` | `++a` | true / true (collapsed leading wildcard) |
| `ax` | `a+++` | true (collapsed trailing wildcard) |
| `x` / `xx` | `+++` | false / true (two generated pluses) |

**Escaping boundary:** slash is always a delimiter at this matching layer; no slash escape is recognized. Non-wildcard fragments, including backslashes and regex punctuation, are literal (the native helper's minimal relevant call is `Pattern.quote`). A backslash before `*` or `+` does not quote that wildcard: it is a literal backslash followed by the wildcard. A backslash before `/` cannot prevent splitting. Strings such as `\E` are literal block content, not user regex syntax. Only the very first ordinary-glob `!` is inversion; subsequent/branch-local `!` is literal. Because inversion is recognized before boundary slashes are removed, `/!x` means literal `!x`, whereas `!!x` means NOT literal `!x`. Tasker's earlier variable escaping/resolution remains a separate required layer, not covered by the explicit Takt literal mode.

**Unicode literal-block contract:** Android's [Pattern flags](https://developer.android.com/reference/java/util/regex/Pattern.html) state CASE_INSENSITIVE is Unicode-aware and UNICODE_CASE is ignored. [AOSP Pattern](https://android.googlesource.com/platform/libcore/+/refs/heads/master/ojluni/src/main/java/java/util/regex/Pattern.java) documents ICU4C as the backend since API10: `compile()` translates LITERAL mode into quoted text and passes the supported flags to `com.android.icu.util.regex.PatternNative.create`. ICU's [Case Insensitive Matching specification](https://unicode-org.github.io/icu/userguide/strings/regexp.html#case-insensitive-matching) explicitly says **literal strings, even one character, use full case folding**: `fussball` matches `fußball`, and `ß` matches `ss`. Separate pattern-composition boundaries cannot split a target character's folding expansion; `fu(s)(s)ball` and `fus{2}ball` do not match `fußball`, and `s+` does not find `ß`. Consequently a glob's `ss` literal block may consume one `ß`, but `s+s` must not consume its expansion as two separate literals plus a wildcard. Neither per-code-point simple folding nor globally folding the entire target then wildcard-matching it preserves this contract. Locale-default lowercasing decides **which alternatives** are sensitive before the subsequent ICU matching. Use a platform matcher restricted to one LITERAL block and its actual consumed end position; non-ASCII sensitive blocks also use that platform literal boundary, not surrogate-based approximation. API26/newer-engine Unicode tables, locale cases, astral/wildcard consumption and cancellation belong to narrow platform acceptance checks, **not Tasker-task execution evidence**; no such checks are claimed passed here.

**Frozen Takt safety contract, not a claimed Tasker limit:** the independent matcher owns the normalized wildcard traversal and uses **O(1) greedy wildcard retry state**, never generating wildcard regex. Platform `Pattern` is restricted to an **atomic pure-literal block**, compiled with LITERAL and optional CASE_INSENSITIVE; use the real consumed end position so full-fold boundaries and variable-length matches remain intact. Non-ASCII sensitive literal blocks use the same platform boundary; a JVM ASCII fast path must not bypass it when the target is non-ASCII. Share a **4,000,000 conservative work-unit budget** across the entire predicate, including all alternatives, parsing/scanning and literal operations; charge literal compilation/matching by block length. This budget is conservative accounting, **not an observable count of platform-internal transitions**. Retain existing workspace/operand limits and the **65,536 input-length cap**. Check cancellation before evaluation, every **at most 256 steps of owned scanning/retry work**, and before action dispatch. Atomic platform pure-literal compile/`lookingAt` calls have no user search/backtracking syntax and are checked **immediately before and after each call**; platform APIs expose no internal cancellation hook, so **a single synchronous platform call cannot be interrupted**. Do not split an atomic literal block to manufacture 256-step checks: that changes full-fold semantics. This is bounded cancellation latency under the input cap, not regex preemption. Budget exhaustion is a redacted condition-evaluation failure, never false and never inverted into permission to execute; cancellation remains cancellation. A short JVM pinned-conversion oracle checks normalization/ASCII behavior; API26/API35 platform checks cover Unicode folding, literal boundaries, astral/newline behavior and cancellation. Those platform observations are not Tasker task executions. The implementation owner must still demonstrate these checks, editor/persistence round-trip, and zero driver calls on failure/cancellation before any runtime/device acceptance claim.

### Pinned regex semantics; execution safety remains blocked

`Expr.b` routes `MatchesRegex`/`NotMatchesRegex` through `Expr.h(pattern,target)`; `h` reads the Boolean result of `Expr.i`. The retained `Expr.i` and `fb.a/b/c` establish **Pattern.compile with flags `0` and Matcher.find()**, not full-input or prefix matching. Thus pattern `abc` is expected to match `xabcx`, `abcx`, and `xabc`; full matching requires explicit anchors. Default matching is case-sensitive, dot does not implicitly span newline, and embedded Java/Android flags remain part of the regex. Empty regex returns false **before compilation**, unlike Java's normal empty-regex behavior. Negative regex complements these helper results; `!~R` does the same through the prefixed route, with any outer negative condition adding another inversion.

The method catches **PatternSyntaxException**, records a native diagnostic and returns its initialized false result. Consequently malformed `(` is statically false for positive regex and true after the native negative operator's inversion. This closes the inspected helper's behavior, **not native editor acceptance, observed task continuation, `%err` side effects or aggregate task outcome**. No task was executed. Takt's proposed save/import rejection of malformed fixed literal regex is a **declared safety policy**, not a claim that Tasker rejects it the same way; retain the previous valid snapshot and redact operands from diagnostics. Runtime-generated patterns still need explicit validation/error policy.

[Pattern syntax](https://developer.android.com/reference/java/util/regex/Pattern.html) includes `|`, classes, quantifiers, groups, anchors, backslash quoting, `\Q…\E` and embedded flags such as `(?i)`/`(?s)`. User-entered regex is not a Java source literal: entered `\d` is one regex escape; JSON/XML escaping belongs only to serialization. No glob uppercase heuristic, `/` alternation, variable creation or capture export is implied by regex conditions.

**Regex safety remains an implementation gate:** input caps plus a coroutine timeout around synchronous backtracking do not prove cancellation or worst-case bounds. Preserve the required Java/Android grammar; do not silently substitute a reduced dialect or heuristic denylist. Before execution is exposed, demonstrate a genuinely terminable boundary/bounded evaluator on API26+, bounded concurrent work, input/pattern limits, cancellation, timeout failure and no surviving work. Prefixes `~R`/`!~R` remain explicitly unavailable until that gate closes, never silently literal-glob interpreted. Static semantics do not certify a safe regex runtime or complete native parity.

### Numeric, set/unset, and Boolean: sourced facts only

- Flow Control defines **Maths: Less Than**, **Maths: Greater Than**, **Maths: Equals**, and **Maths: Isn't Equal To** as numeric/expression comparisons with variable substitution, and invalid maths as false even for the negative operator. Those unversioned pages alone do not freeze parsing or rounding. The pinned STATIC chain and literal numeric contract above now close the source-derived expression/wrapper behavior; its core regression-covered literal implementation does not establish native variable substitution or Android/native runtime acceptance. A plain `toDouble` replacement would still be incompatible.
- **Maths: Is Even** / **Maths: Is Odd** use the rounded floating remainder, not integer conversion: `lhs % 2.0 == 0` / `!= 0`. The pinned `Expr.Op.hasRightSide` excludes RHS for these two operators. Takt's focused editor accordingly hides but retains the old RHS; changing back to a binary operator must not lose it. The earlier archive only captured the SET unary form directly; static control flow and Takt UI behavior are not a new native form or execution capture.
- **Is Set** / **Isn't Set** ask whether the specified **variable** has a value; they are not literal-string nonempty/empty predicates. [Variables](https://tasker.joaoapps.com/userguide/en/variables.html) makes identifiers case-sensitive, all-lowercase names local and names containing capitals global; uninitialized text references retain their token, whereas uninitialized maths references become `0`. It separately documents `\%name` variable escaping and indirection. Empty assignment, invalid variable references, built-in availability and unary serialization need their own evidence. These operators cannot be completed by adding a literal-only checkbox.
- Action Edit defines **And** as all true, **Or** as at least one true, and **Xor** as exactly one true, and documents an And short-circuit example. Its prose says “4” operators while naming XOR and high-precedence variants; the pinned selector exposes all six labels. That selector alone does not establish evaluation semantics. The separate pinned **STATIC** ConditionList path documented above closes the six ranks, n-ary exactly-one XOR and left-to-right lazy subgroup evaluation, including skipping the operand-resolution/comparison calls for unreached leaves. Native execution corroboration, resolver-internal failures and caller-level native error aggregation remain unverified; do not invent `%err` rules or infer numeric codes from picker order.

### Ordinary sequence and action-error contract

- [Tasks](https://tasker.joaoapps.com/userguide/en/tasks.html) defines a task as actions performed one after another and says a single queued task executes actions one-by-one until finished. Combined with Flow Control, a false condition skips that action, not the following ordinary sequence. This does not define aggregate task result enums or an all-actions-success rule.
- Action Edit says an action error **stops the task immediately by default**, so remaining actions do not execute. **Continue Task After Error** is present only on selected actions; when checked, the task continues despite the action failure, errors are logged as diagnostics instead of errors, and error popups are suppressed. It does not say the failed action becomes successful, its effects roll back, or the entire task becomes successful.
- Variables documents `%err` as an integer when the last action errored, usually `1` with Run Shell/plugins notable exceptions; every action sets or clears it, so save it before executing another action if it must survive. Do not invent a universal numeric error-code mapping or infer that the final `%err` summarizes the whole task. The guide does not close whether every conditional skip counts as an action for clearing `%err`.
- The same guide describes `%errmsg` as the description of the error that last resulted in `%err`, but also says it is currently never set by Tasker and possibly set by plugins. The official [v5.15.4 release notes](https://tasker.joaoapps.com/changes/changes5.15.html) explicitly fixed `%errmsg` for Java Function errors, proving that “never set by Tasker” is stale. They also fixed actions failing to set `%err` or stopping despite Continue Task On Error, and added that option to Set Variable and two scene-element actions. This supports action-specific error handling, not universal current defaults. Message availability, clearing/persistence, and non-error/cancel behavior remain unresolved for 6.7.9.
- The archived checked Wait form corresponds to `<se>false</se>` for that one configured instance only. It proves neither other-action applicability nor a universal XML/default rule. Aggregate task completion/failure/cancellation status, whether continued errors affect final status, and skipped-versus-error diagnostic details require explicit Takt policy and native evidence before being called compatible; ordinary sequential termination alone is not a sourced overall `SUCCESS` contract.

**Native evidence boundary:** this continuation adds no native execution or operator-code evidence. Any future discriminating native probe must use its own task and unique `%Takt…` result variable, only Variable Set nodes, observed selected operators and a real formal export. If Unicode/newline entry requires synthetic probe XML, first select each operator in the UI and export its actual code; generate a separate controlled Variable-Set-only task and import it through Tasker's formal Import UI. Never guess numeric codes or overwrite existing tasks. Keep **UI-created configuration** and **synthetic XML accepted by native import** provenance distinct; import acceptance does not prove a complete native parameter form. Initialize each result to `unmatched`, conditionally set it to `matched`, and finish with a completion sentinel; isolate malformed regex in a separate task so task termination cannot obscure the other cases. Read actual results from native Variables/Run Log, and report exactly which safe nodes actually executed, not merely which nodes appear in XML. Keep acquired evidence in a separate immutable subdirectory, never overwrite the earlier archive.
