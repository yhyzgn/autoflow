# Canonical schema 冻结提案

> 状态：**proposal / A2 BLOCKED，尚未冻结**。本文只提出模型、判定规则和验收合同，不代表已有生成器、431 个执行器、迁移器或 Tasker XML codec。所有 JSON 均为设计示例，不是当前产品可导入的文件。本文不修改产品、测试、构建或证据 JSON。

## 1. 目标、范围与证据边界

目标是让配置从编辑、校验、保存、重开到 canonical JSON 交换保持语义和值；将 Profile/Context/Task/Action/Data/Scene/Extension/RunEvidence 分开，不把 Android 执行逻辑塞入大注册表。纯 Kotlin `core` 保存类型、校验与序列化合同；Android adapter 负责权限、API、provider、执行与可用性。最低 API 仍为 26。

依据 [TASKER_PARITY §3–5](TASKER_PARITY.md)：A2 只能在 A1 完整后冻结 versioned schemas、变量/插值/输出、permission/API/helper、validation、migration 和 import/export fixtures。**未知默认值、未知条件显隐、遗漏 enum 成员任一项都阻止冻结**；标记 `parameter-evidence` 不等于 `parameter-complete`。具体、完整阻塞清单以 §9 的 B01–B12 为准，不能以本文发布关闭 A2。

非目标：复刻 APK 历史类/位名、根据 label 猜权限或变量支持、把 help 页面数量当功能数、把 bridge 类型当 native form、把 XML 与 canonical JSON 混成一种无损格式。也不排除 Scenes V2、插件、结构化变量等完整版本必需范围。

### 1.1 输入索引与冲突优先级

| 代号 | 输入 | 本文使用的事实 |
| --- | --- | --- |
| P | [Parity map](TASKER_PARITY.md) | §3 模型不变量、§4 A0/A1/A2、§5 `taktDecision`、§8 guard 语义及局限 |
| L | [Legacy actions](evidence/tasker-6.7.9-legacy-action-registry.json) | 299 records、792 fields；tuple 原值，不是完整表单 |
| M | [Modern actions](evidence/tasker-6.7.9-modern-action-registry.json) | 132 records、590 fields；组成、flags、35 uncovered 行、76 rename hints |
| S | [Static provenance](evidence/tasker-6.7.9-action-schema-static/provenance.json) | category/flags consumers、Wait/Notify、common fields、Wait save boundary、event flags |
| C | [Event/state registry](evidence/tasker-6.7.9-legacy-event-state-registry.json) | 91 events、52 states、273 fields；含静态 provider specs，不含任意运行时插件扩展 |
| E | [Event/state parameter schema](evidence/tasker-6.7.9-event-state-parameter-schema.json) | 解码路径、35 option lists（28 arrays + 7 synthetic）、未知项 |
| I | [Identity reconciliation](evidence/tasker-6.7.9-identity-reconciliation.json) | 452 action rows（405 number/key pairs）、97 event rows、57 state rows；help/category/lifecycle joins |

证据是上述文件当前内容；本文的类型、ID、迁移和安全策略是 **Takt 提案**，不是 Tasker 已证事实。较新的具体 consumer 证据优先于同一 provenance 中较早片段的 unknown 摘要。例如 S 的 `categoryAndFlagFacts` 已证明 action category consumer，不能继续把 Wait category 105 称为完全未知；这不补齐 Wait outputs/visibility。

**Notify 校正边界：**当前 L 和 S `notifyCode523Facts.action.rawConstructor.argumentTuples[7]` / `fields[index=7]` 都记录 LED Colour 为 **rawType 0**，由 `a1.P0` 选择 `array/led_colours`；`Permanent`、`Repeat Alert`、`Live Update` 才是 rawType 3。若后续引用或旧副本写成“LED rawType 3”，该处需回头修正，不能据此设计类型；本任务不改 JSON。S 还保留曾发生 Title/Text/Icon descriptor 错位的 correction，采用校正后的 `w:1`、`s:3:?`、空串。

## 2. Canonical 参数类型与映射

### 2.1 三层分离与版本

1. **Evidence tuple**：保留 `registry`、`nativeCode`、`index`、`rawType`、`labelKey`、`label`、`descriptor`、`extraInt1`、`extraInt2`、record flags、provider identity 和 evidence pointer。action tuple 宽 5，event 宽 4，state 宽 5；event 缺少的列记为 `null`，不能补 0 冒充原值。
2. **ParamSpec**：`key`、显式 `type`、完整默认/域/可选性、`bindingModes`、`visibleWhen`、`validation`、`sensitivity`、`nativeIndex`、`taktDecision`。`nativeIndex` 是原字段 index，绝不使用译名、屏幕位置或排序位置作为身份。
3. **ParamValue**：实例参数 object，以稳定 `key` 索引；值是 typed literal、显式 unset 或获准的 binding，不复制控件状态。Spec 和 value 各自版本化；隐藏字段保留原值。

包 `schemaVersion=3`，spec 格式 `specSchemaVersion=1`，每个 spec 的 `specVersion` 为正整数；ActionNode 固定引用 `(typeId,specVersion)`，不能用最新 spec 重解释旧值。文档阶段允许 `resolution=unresolved` 的研究记录，但它不是可发布的 ParamSpec，也没有 `UnknownField` 可执行兜底。已证“无默认值”使用 `default:{"kind":"unset"}`；尚不知道默认值使用研究侧 `defaultEvidence:"unresolved"`，两者不得互换。

### 2.2 小型闭合类型集

以下 11 种为提案中的 sealed types。下面 JSON 数组每项各展示一种，值域是 **Takt 示例**，不声称是 Tasker 某字段的完整 schema。`default` 是 value，不是 UI placeholder。共同的 binding/visibility/sensitivity 规则见 §2.4。

```json
[
  {"key":"count","type":"IntField","min":0,"max":99,"default":{"kind":"literal","value":0}},
  {"key":"mode","type":"EnumField","options":[{"id":"off","nativeValue":0,"label":"Off"},{"id":"on","nativeValue":1,"label":"On"}],"default":{"kind":"literal","value":"off"}},
  {"key":"text","type":"StringField","multiline":true,"lineCount":3,"optional":true,"validation":{"kind":"text","maxChars":65536},"default":{"kind":"literal","value":""}},
  {"key":"enabled","type":"BoolField","default":{"kind":"literal","value":false}},
  {"key":"app","type":"AppField","selection":"single","allowActivity":true,"default":{"kind":"unset"}},
  {"key":"icon","type":"IconField","sources":["resource","contentUri"],"default":{"kind":"unset"}},
  {"key":"selection","type":"BundleSelectField","providerId":"sample.provider","payloadSchemaVersion":1,"payloadSchemaId":"sample.selection","default":{"kind":"unset"}},
  {"key":"destination","type":"VariableField","purpose":"writeTarget","scopes":["task"],"valueType":"string","default":{"kind":"literal","value":{"scope":"task","name":"response"}}},
  {"key":"delay","type":"DurationField","unit":"seconds","min":1,"max":300,"default":{"kind":"literal","value":5}},
  {"key":"task","type":"ReferenceField","targetKind":"task","default":{"kind":"unset"}},
  {"key":"document","type":"StructuredField","valueSchemaId":"sample.document","valueSchemaVersion":1,"default":{"kind":"literal","value":{"format":"json","value":{"count":1}}}}
]
```

- `IntField` 是有符号 64 位整数；原生 32 位域在 spec 显式约束。小数/数组/object 由 `StructuredField` 的版本化 **具体值 schema** 表达，禁止 `Any`/无校验 `JsonElement` 替代表单。
- `EnumField.options` 保留完整顺序、稳定 option ID、原生值和 label。显示 label 不当存储 ID。已发现的 35 context option lists 逐个绑定到 E 的 `usedBy`；synthetic 列表 `resourceKey=null` 是真实构造方式，不是缺少 enum。
- `AppField` 值示例为 `{"packageName":"sample.app","activityName":null}`；是否支持 activity/多选必须逐字段证明。`IconField` 值为显式来源及标识，如 `{"source":"contentUri","uri":"content://sample/icon/1"}`；不能把 URI 访问授权当成可随 JSON 转移。
- `BundleSelectField` 值含 provider/version 和经该 provider schema 校验的配置对象；summary 是展示派生值，不是配置，不默认 multi-select。若是 Android Bundle，必须以带类型 tag 的安全值编码保留其类型，拒绝任意 Parcelable/可执行类反序列化；不支持的 Bundle 类型导致导入失败而非静默丢失。
- `VariableField` 表达变量名/目标/filter，不等同“任何字段都能插值”。`DurationField` 保留单位与整数值；Wait 五分量的 UI 可组合展示，但底层仍逐项保留 `nativeIndex`，不擅自归一化 native 导入的表达式。
- `ReferenceField` 覆盖 task/profile/project/scene/component 引用；`StructuredField` 覆盖显式数组/树/颜色等有具体 schema 的数据，不授权把未知原生参数塞进通用对象便声称完整。11 种类型能承载数据，不等于场景/偏好字段已完整。

### 2.3 Evidence → Takt 判定表

判定函数输入必须是 **`(registry, rawType, descriptorShape, flagsFirstField, provider)`**，再使用 `(nativeCode,index)` 特例和实际 options consumer；不是 `rawType -> type` 字典。优先采用具体 provider/options consumer，然后 generic branch，最后 descriptor。无法唯一判定则阻止该 spec 冻结。

| Registry | rawType / descriptor shape | flags-first-field / provider 条件 | Takt type 与限制 |
| --- | --- | --- | --- |
| L/M action | 0；`min:max[:default]` | 实际 options resolver 不提供列表 | `IntField`；`b.f/b.e/b.d` 分别解 min/max/default；两段默认 min；`?` 是 unspecified sentinel，不是允许用户输入 MIN_VALUE |
| L/M action | 0；空 descriptor 或其他 shape | options consumer 返回完整列表，如 Notify 523 index 7 | `EnumField`；LED 完整顺序 Red/Green/Blue/Yellow/Turquoise/Purple/Orange/Pink/White；default 仍未证，不能取首项 |
| L/M action | 0；空 descriptor/异常 bounds | 没有明确 resolver | **unresolved**，不能按 Int 全范围放行；例如 descriptor `0:0:3` 不能凭文法生成合法 Int default |
| L/M action | 1；`prefix[:lines[:?]]`，如 `w:1`、`s:3:?` | 逐字段 string/helper consumer | `StringField` 候选；逐项解行数、required/validation；`w`/`s` 字符本身不证明完整值域、密码或变量支持 |
| L/M action | 2；通常空串 | app/model consumer 证明 package/activity 结构 | `AppField`；逐项核实 selection/default；不能从 rawType2 单独推断多选 |
| L/M action | 3；通常空串 | `a1.I1` 选择 enum，常见为 index0 且 `(flags & 3)!=0`；code323 等例外需 consumer | `EnumField`；必须查实际列表，不能猜 Off/On/Toggle；mask1/2 各自业务名仍未知 |
| L/M action | 3；空串或 provider descriptor | `a1.I1` 走 checkbox / provider 明确 boolean | `BoolField`；Notify 的三个布尔字段属此类，默认未证不能补 false |
| L/M action | 4；Notify Icon 空串 | icon consumer 已识别 | `IconField` 候选；来源、默认、validation 继续逐项闭合 |
| L/M action | 5；空串等 | provider-owned 参数，如 Output Variables | `BundleSelectField` 候选；不得因 label 自动生成 `outputs:[]` 或变量数组 |
| C event/state | 0；`min:max[:default]` 或空串 | `j2.V` / `fn.M` / provider 返回列表 | `EnumField`；**E 所有已确认 enum 均来自 rawType0**，含 28 arrays + 7 synthetic |
| C event/state | 0；numeric shape | 无 options；provider/`fn.L` 选 SeekBar 或 numeric text | `IntField`；控件选择不改变整数值类型，也不证明变量支持；state min save enforcement 尚未知 |
| C event/state | 1；`prefix[:lineCount[:?]]` | Event `j2.O` 返回整串，State `fn.I` 取首 token | `StringField`；第二 token 行数默认1；第三 `?` 表示 shared empty-validation optional；`>2` 显示 maxLines999 不等于值截断999行 |
| C event/state | 1；`var` | variable-name filter consumer | `VariableField(purpose=nameFilter)`，保留原变量名与方言，不当插值支持；其余未知 prefix 不自动升级为专用 picker |
| C event/state | 2；通常空串 | app chooser | `AppField`；依据 E 的 chooser/summary consumer，仍需补实例结构及默认 |
| C event/state | 3；`""` / `true` / `bosta` | MyCheckBox/model consumer | `BoolField`，**不是 action 首字段 enum 的复制**；descriptor 值需默认 consumer 验证，尤其 `bosta` 不猜 |
| C event/state | 4 | 未观察到字段 | **无映射证据**；不能声称支持 event/state icon |
| C event/state | 5；通常空串 | provider binding + Bundle metadata | `BundleSelectField`；已证 selectable summary，不证明整个配置/输出模型已解码 |
| 任一 | 任意 | 只有 extraInt1/extraInt2 或 seekbar flags | 只保留原值，不推断 optional/variable/default/permission |
| Takt 自有 spec | 无 rawType | 明确变量、时长、引用或结构化合同 | `VariableField` / `DurationField` / `ReferenceField` / `StructuredField`；必须声明版本与校验，不能伪装为 APK 已证字段 |

**`taktDecision`：**历史 rawType 重载整体采用 `diverge` 候选（canonical 不继承不透明数字分类）；语义解码后的类型命名采用 `rename`（显式 `type`）。兼容 adapter 仍按完整判定元组解码旧值；不能借 diverge 改变已有选项含义。

### 2.4 变量、默认、显隐与校验

- `bindingModes` 是逐字段白名单：`literal`、`template`、`variable`、`expression`。插值是值外层，如 `{"kind":"template","dialect":"autoflowTemplateV2","text":"现在 ${time}"}`；`StringField` 不自带插值。E 的 273 字段变量支持全部未知，不能批量开启。
- 保存不展开变量；执行时在 action 入场、guard 通过后且 side effect 前解析一次；未触达的 lazy guard leaf 不解析。解析后再做域/权限/敏感性检查，取消信号贯穿 resolver 与 driver。
- `visibleWhen` 使用有类型、引用已存在参数的有限条件树，不是任意 Kotlin/JS。隐藏仅影响编辑器可见性，不删除值；禁用值是否参与执行由 spec 明确。未知显隐规则阻止冻结，不默认 `always`。
- unset、空串、0、false、空列表必须可区分。`? -> Integer.MIN_VALUE` 是 native parser sentinel，canonical 使用 unset；state 初始 UI0/event text 可显示空白作为独立 UI adapter 事实，不能把未知持久化语义升级成默认0。
- 校验分 structural、cross-field、resolved-value、capability 四阶段。Wait code30 已证 literal 五分量全0拒绝；跨过该检查不等于所有 helper validation 成功。完整 native Wait 不能只靠这一条规则宣称 parameter-complete。

## 3. ActionSpec、身份与覆盖

### 3.1 稳定 ID、spec 与 instance

默认把 `an_` 去前缀、下划线换 `-`、加 `action.`，如 `an_http_request -> action.http-request`。这是 Takt ID 派生规则，不是沿用 I 中 legacy catalog title match。命名漂移用明确 rename override，原 `nameKey/helpToken/nativeCode` 保留在 interchange metadata；ID 一经冻结不随翻译或 help URL 改变。

`word_deprecated` 是多个 code 共用 key，不能映成同一个 `action.deprecated`。采用 `action.deprecated-native-<code>` 作为**互异研究身份**，并记录 `taktDecision=rename`；真实 lifecycle 仍须逐项证明。其他同名 key 发生冲突时也需要显式、经审查的 disambiguator，不静默最后写入覆盖。native identity 为 `(productVersion,kind,nativeCode)`；code 不能代替 Takt ID，跨 kind/category 数字不共用命名空间。

ActionSpec 字段如下；要求完整 schema 的列表可以为空，但只有已证“无”才允许空。`outputs=[]`/`permissions=[]` 不得代替 unknown。

| 字段 | 合同 |
| --- | --- |
| `specSchemaVersion`, `specVersion`, `kind` | wire 格式、该能力参数版本、固定 `action` |
| `id`, `nativeCode`, `nativeIdentity` | Takt stable string；Tasker int（Takt 自有 spec 为 null）；产品版本、nameKey、helpToken、registry/layer |
| `category` | Takt key、native code、native namespace、原 key/label；action thirdInt 经 `a1.M -> ActionEdit.c5 -> l.C -> a1.Q` 已证明，不当 ordinal |
| `commonFields` | `if`、`label`、`continueAfterError` 各含 availability/default/visibleWhen/validation |
| `params` | 有序 ParamSpec 列表；每项 `nativeIndex` 对应原 tuple index，稳定 `key` 对应实例 object |
| `outputs` | typed result name/type/scope/cardinality/sensitivity、产生/清除时机、失败/取消下有效性、可绑定目标；prefix 也是配置而非输出证明 |
| `permissions`, `apiFloor`, `requirements` | 参数条件化 permission；Takt 最低可执行 API；roles/special access/hardware/helper/plugin/root/ADB/Shizuku/background constraints；不依据 Tasker APK minSdk27 把 Takt 提到27 |
| `validation`, `sensitivity`, `lifecycle` | 完整交叉校验、敏感字段策略、`active/deprecated-marker/helper-setup-page/plugin-dependent/unknown` 与来源；另设 Takt `availability`，不能把未知 lifecycle 当 active |
| `evidence`, `taktDecision` | source pointer 和 adopt/rename/diverge + reason；状态分 inventory/parameters/model/runtime/device，不相互冒充 |

完整 shape 示意（**synthetic spec，无 native availability 主张**）：

```json
{
  "specSchemaVersion":1,"specVersion":1,"kind":"action","id":"autoflow.action.sample-wait","nativeCode":null,
  "nativeIdentity":null,"category":{"key":"task","nativeCode":null,"nativeNamespace":null},
  "commonFields":{"if":{"available":true,"default":null},"label":{"available":true,"default":null},"continueAfterError":{"available":false,"default":false}},
  "params":[{"key":"delay","nativeIndex":null,"type":"DurationField","unit":"seconds","min":1,"max":300,"default":{"kind":"literal","value":5},"bindingModes":["literal"],"visibleWhen":{"kind":"always"}}],
  "outputs":[],"permissions":[],"apiFloor":26,"requirements":[],"validation":[{"kind":"positiveDuration","param":"delay"}],
  "sensitivity":{},"lifecycle":{"status":"active","source":"takt-owned-proposal"},"taktDecision":{"decision":"adopt","reason":"Takt explicit duration contract"}
}
```

实例保存 `nodeId,typeId,specVersion,params,commonFields,outputBindings`，不是保存 native flag；示例：

```json
{"nodeId":"n1","typeId":"autoflow.action.wait","specVersion":1,"params":{"seconds":{"kind":"literal","value":5}},"commonFields":{"if":null,"label":null,"continueAfterError":false},"outputBindings":[]}
```

### 3.2 Common fields

S `commonFieldFacts` 的 fresh constructor 默认是 If absent/null、Label absent/null、Continue false（native stop-on-error=true）。这是构造及 normal editor 证据，不是所有克隆/import/provider mutation 的默认结论。

- `if.available` 的基础能力为 `(flags & 8)==0`；normal editor 另排除 `{300,40,38}`，需合并 mode/code/provider visibility。guard 是独立版本合同；disabled If 不可偷偷执行或清空。
- `continueAfterError.available` 为 `(flags & 4)!=0`，并受 mode/helper 约束。mask1/2 不称作 restore/reversible；flags5 是 mask1+mask4，不是第五种语义。
- Label 没有来自 flags 的独立 availability bit；Wait normal editor 已证可配，code300 有强制 label 分支，不把 Wait 推广到所有 actions。
- canonical Label 保留显式空串和空白，与 absent 区分；native UI trim/empty-to-null 和 XML reader 直接保留的差异见 ledger。编辑器不能在打开/保存时偷偷 trim。
- Continue 只改变失败后的调度，失败不变成功、不撤销 side effect、不猜 `%err/%errmsg`。Task aggregate outcome 和 cancellation 不是 flags 能证明的。

### 3.3 431 个 specs 与 35 个 uncovered 行

M `composition`：`6 tq.e.c + 126 uq.t.p + 299 legacy = 431`，共 **1382** 个参数；无现代内部或跨层 code collision。提案是每个注册 record 独立对应一个 ActionSpec research record，包含共享 `word_deprecated` 的独立 code，不按 label 合并；不声称 431 都能执行/已完成参数。M 的真实组合 lookup order 和静态 HashMap 顺序不作为 Takt 展示排序。

I 的 **452 行/405 exact pairs** 是另一份 identity union，不能减去431就推导 missing 数。M 的 **35 uncovered** 是其固定285 gap rows上的 exact modern coverage 快照，不是35个已确认独立、从两个 registry 都缺失的能力。I 更新后的 remaining 摘要与该快照口径也不同，必须带文件/字段/口径引用。以下35行逐项建立 **`availability=unsupported` 诊断记录**，不是空 params 的可执行 stub；全部保留 review reason。`unsupported` 是当前 Takt 配置/导入诊断，不是 Tasker removed 的结论。

| # | 输入身份 | unsupported reason / 后续身份裁决 |
| --- | --- | --- |
| 1 | code423 `SET_PASSPHRASE` | absent from static registries；实际原因未知 |
| 2 | code428 `ENCRYPT_DIR` | absent from static registries；实际原因未知 |
| 3 | code429 `DECRYPT_DIR` | absent from static registries；实际原因未知 |
| 4 | code434 `ENCRYPT_FILE` | absent from static registries；实际原因未知 |
| 5 | code435 `DECRYPT_FILE` | absent from static registries；实际原因未知 |
| 6 | code436 `ENTER_PASSPHRASE` | absent from static registries；实际原因未知 |
| 7 | code437 `CLEAR_PASSPHRASE` | absent from static registries；实际原因未知 |
| 8 | `an_ai_chat` | absent from static registries by exact key；实际原因未知 |
| 9 | `an_battery_saver_mode` | exact key 缺失；helpToken alias 候选 code419 `word_deprecated` / `battery_saver_mode`，未证明等价 |
| 10 | `an_bluetooth_tether` | absent from static registries by exact key；实际原因未知 |
| 11 | `an_clear_ai_conversation` | absent from static registries by exact key；实际原因未知 |
| 12 | `an_clear_passphrase` | absent from static registries by exact key；不得自行与code437合并 |
| 13 | `an_content_provider_read` | absent from static registries by exact key；实际原因未知 |
| 14 | `an_decrypt_dir` | absent from static registries by exact key；不得自行与code429合并 |
| 15 | `an_decrypt_file` | absent from static registries by exact key；不得自行与code435合并 |
| 16 | `an_dialog_text` | exact key 缺失；helpToken alias 候选 code377 `an_dialog_text_image` / `dialog_text`，未证明等价 |
| 17 | `an_do_not_disturb` | absent from static registries by exact key；实际原因未知 |
| 18 | `an_encrypt_dir` | absent from static registries by exact key；不得自行与code428合并 |
| 19 | `an_encrypt_file` | absent from static registries by exact key；不得自行与code434合并 |
| 20 | `an_enter_passphrase` | absent from static registries by exact key；不得自行与code436合并 |
| 21 | `an_generate_ai_image` | absent from static registries by exact key；实际原因未知 |
| 22 | `an_google_cloud_vision` | absent from static registries by exact key；实际原因未知 |
| 23 | `an_google_natural_language` | absent from static registries by exact key；实际原因未知 |
| 24 | `an_google_speech_to_text` | absent from static registries by exact key；实际原因未知 |
| 25 | `an_keyguard_pattern` | absent from static registries by exact key；实际原因未知 |
| 26 | `an_list_variables` | absent from static registries by exact key；实际原因未知 |
| 27 | `an_mock_location` | absent from static registries by exact key；实际原因未知 |
| 28 | `an_notify_v2` | absent from static registries by exact key；实际原因未知 |
| 29 | `an_physical_activity` | absent from static registries by exact key；实际原因未知 |
| 30 | `an_scan_barcode` | absent from static registries by exact key；实际原因未知 |
| 31 | `an_set_passphrase` | absent from static registries by exact key；不得自行与code423合并 |
| 32 | `an_shred_file` | absent from static registries by exact key；实际原因未知 |
| 33 | `an_test` | **不属于 absent from static registries**：L 已有 code115；仅 modern gap snapshot 未覆盖，等待 lifecycle/完整 schema 裁决，不再生成第二个 action |
| 34 | `an_vibrate_mode` | absent from static registries by exact key；实际原因未知 |
| 35 | `an_work_profile` | exact key 缺失；helpToken alias 候选 code441 `an_work_profile_private_space` / `work_profile`，未证明等价 |

这些记录进入 unavailable catalog，可解释/导出诊断；不得进入 ready-to-run task。将来证实 alias 时显式迁移身份，不保留两个可执行别名。不能通过 unsupported 排除已证 stable 能力的完整版本责任。

## 4. EventSpec / StateSpec

沿用 ActionSpec 的 identity/category/params/outputs/permissions/apiFloor/requirements/lifecycle/evidence/version 字段和相同 ParamSpec；`commonFields` 显式为不适用，而不是从 action flags 推导。事件过滤配置与 action guard 也不共用未经证明的 defaults。

EventSpec 增加 `triggerMode="edge"`、`eventCapabilities={priorityUi,abortBroadcast}`、payload output contract；实例保存用户选择的 `broadcastPriority`、`abortBroadcast`，与能力位分离。S `eventStateCategoryAndFlagFacts.eventFlags` 证明：

- `flags[0]` 对非插件事件支持 priority UI / per-profile dynamic receiver 路径；settings 及 code448/461 另有显隐条件。不是任务运行优先级，也不是已有 priority 值。
- `flags[0] && flags[1]` 允许 abort 选项；还需实例 `b1()` 和 profile/context/receiver 检查，不能仅凭能力位调用 abort，更不能承诺所有广播均可中止。
- State 没有这两个构造 boolean，不能复制事件 flags。StateSpec 使用 `triggerMode="level"`，实例 `inverted` 控制状态反转；变化影响 Profile activation/enter/exit，不是每次收到同值回调都执行任务。

只展示 E 已证明的局部研究片段（不是完整 frozen spec）：

```json
{
  "kind":"event","id":"event.battery-changed","nativeCode":203,
  "category":{"key":"power","nativeCode":80,"nativeNamespace":"event"},
  "triggerMode":"edge","params":[],"resolution":"research"
}
```

Battery Changed 的 **参数数0已证**，不表示 priority/abort/outputs/requirements 全部为空。Active User state154 有一个 `0:999999:?` 整数字段，descriptor default 为 unset，native UI 初始0是独立事实；不能直接生成 default0 的 frozen spec。

category 使用 event `j2.q -> j2.t -> d2$b.getView` 与 state `fn.j -> fn.m -> cn$b.getView`，不复用 action 数字映射。例如 event203 category80=Power，而 action category80=Net；event140=Calendar，action140=blank，state140也不能按这些含义解释。

静态 provider spec 不自动等于外部插件。只有已证明依赖外部 provider/plugin 的身份才设 `lifecycle=plugin-dependent`；保存 Extension 的 package/signature/protocol/config/result/update requirements；provider 未安装/签名变更/协议不匹配应明确 unavailable。未确定的 lifecycle 保持 unknown。C 的 special Variable Value 参数不在273-field范围内，必须补证，不能当零参数 State。

## 5. Canonical graph、数据与迁移

### 5.1 Graph 合同

`WorkspaceV3` 包含 `schemaVersion,projects,profiles,tasks,data,scenes,extensions,runs,settings`。引用以 stable ID 链接；导入先验证整个图再发布；duplicate ID、dangling reference、错误 node kind 或无限制递归均失败，旧快照不变。

| 实体 | 必需合同 |
| --- | --- |
| `Project` | 名称、成员引用、声明变量、项目属性；不能省略为 action group |
| `Profile` | id/name/description/enabled/updatedAt、非空 `contexts`、`composition=all`、`enterTaskId`/`exitTaskId`、priority/collision/restore/cooldown、availability diagnostics |
| `Context` | family 为 application/time/day/location/state/event；specId/version/params；state inversion；time/location 显式 enter/exit/precision/timezone/missed-window；edge 与 level 互斥语义 |
| `Task` | 有名/匿名、ordered ActionNodes、可选 label、child-call/result contract、priority/collision/keepRunning/cancellation；manual entry、admissionFilters、activation metadata 用于当前模型无损迁移 |
| `ActionNode` | nodeId/typeId/specVersion/typed params/commonFields/outputBindings；branch 保留两个 child lists，call 引用 taskId；不是靠 label 拼接控制流 |
| `Data` | typed value：string/integer/decimal/boolean/null/array/object；local task/scene、project/profile、global 声明及 scope/lifetime/serialization；unset 单独存在；typed output 不做隐式空串转换 |
| `Scene` | `sceneVersion` 区分 legacy geometry tree 与 V2 responsive component/slot tree；properties、geometry/content/background、action bar、ordered modifiers、state mapping、event task bindings；逐属性类型/默认/选项仍需 A1 |
| `Extension` | identity/kind/config payload/protocolVersion/permission manifest/result/update contract/unavailable reason；配置合法不等于允许执行 |
| `RunEvidence` | queued/started/paused/cancelled/interrupted/failed/succeeded/skipped、node path、output metadata、redaction、cancellationCause；不假装回滚已发生 side effects |

Profile contexts 仅 ALL conjunction，state 可逐项 inversion，不增设任意 OR-profile 替代 action Boolean guard。手动 Task 不伪造一个“Manual Context”第七家族；没有自动激活上下文的 Task 可以直接引用执行。

### 5.2 插值、输出与敏感性

新 canonical 保留 `dialect` 而不是偷偷把 `${name}` 改成 `%name`。`autoflowTemplateV2` 使用 [WorkflowEngine](../core/src/main/kotlin/dev/neo/takt/core/WorkflowEngine.kt) 当前 `${[A-Za-z_][A-Za-z0-9_.]*}` grammar，缺失变量失败；`task/time/date` 的初始值保留 worker 的名称、HH:mm、ISO date 语义。Tasker compatibility resolver 另需冻结 `%` 大小写/scope、escaping/indirection、array/structured access、text unresolved token 与 maths0 的区别；证据不足时不可悄悄用 Takt resolver 顶替。

当前 guard 左右文本是 **literal**，迁移后不能展开 `${}` 或 `%`。版本化 operands 标记 `literal`；完整 parity 才能添加有证据的 variable binding。输出 contract 区分 action result 与写入变量；HTTP 的 `saveAs=""` 表示无 binding，不创建空名变量。取消/失败时已产生的输出是否提交必须逐 spec 明确，不能从 Output Variables label 推导。

敏感策略逐字段定义 `public/sensitive/secret` 与传播；凭据、request body、notification content、敏感 outputs 不写普通日志。默认 RunEvidence 仅保留输出类型/大小/脱敏状态，不保存值。显式 secret-bearing 导出需用户审阅；脱敏 export 带 manifest 和重新配置诊断，**不称为无损备份**。

### 5.3 schemaVersion 2 → 3：字段级映射

来源：[Models](../core/src/main/kotlin/dev/neo/takt/core/Models.kt)、[Validation](../core/src/main/kotlin/dev/neo/takt/core/Validation.kt)、[Schedule](../core/src/main/kotlin/dev/neo/takt/core/Schedule.kt)、[AutomationWorker](../app/src/main/kotlin/dev/neo/takt/runtime/AutomationWorker.kt)、[StateStore](../app/src/main/kotlin/dev/neo/takt/runtime/StateStore.kt)。这是迁移计划，当前 `migrateToCurrentVersion` 只支持1→2和2原样，尚无3 codec。

迁移前按 V2 DTO/默认规则解码、按旧约束验证，不能先用 V3 默认“修好”非法旧数据。先在内存构造新图并完整验证，再原子写入；失败保留原始存储；不重放执行票据/副作用。新创建的 graph 不默认沿用旧 schema 的数量/深度限制作为完整 parity 范围，但迁移输入必须仍符合旧合法集合。

每个 Automation 的 task ID 为确定性的 `task-<oldId>`、profile ID 为 `profile-<oldId>`，node ID 由 task ID+原始 action index path 构造；命名空间单独校验冲突。派生 ID 算法/长度约束在 B10 fixtures 中冻结，不能用随机 UUID 导致重试复制。以下关系可逆，不需要留一份 opaque Automation JSON。

| V2 字段 | V3 目标与保持规则 |
| --- | --- |
| `Automation.id` | Task `activation.sourceId` 原值；run linkage 及人工触发从此解析 task/profile；派生 ID 不覆盖原 ID |
| `name`,`description`,`updatedAt` | Task 同名字段原值；Profile 存 task 关联而非第二份可独立修改的旧元数据 |
| `enabled` | Task `activation.scheduledEnabled`；有 Profile 时 Profile enabled 取此值并由该绑定统一维护；手动 Task 也保留该原值，不能因无需 scheduler 删除 |
| `exact` | Task `activation.precisionRequested` 原布尔值，所有 trigger 包括 Manual 均保留；有定时 Context 时据此求精度需求，不保证即时执行 |
| `Trigger.Manual` | `activation.kind=manual`，仅 Task manual entry，不建空 Profile；是否 enabled 与手动准入分开 |
| `Trigger.Once.atEpochMillis` | time Context `schedule.kind=once`、同名64位毫秒，严格大于now的 `nextAfter` 语义；绑定 `activation.kind=once` |
| `Trigger.Daily.hour/minute/days` | time schedule `kind=daily`，hour/minute、1–7 day set 原值；不得把空/全日集合重写为新意义；zonePolicy=systemDefault，保留现有 atZone/DST 解析，不冻结成迁移时的时区 |
| `Trigger.Interval.minutes/anchorEpochMillis` | time schedule `kind=interval`、原分钟与毫秒anchor；继续从anchor算严格晚于now的slot，不把anchor改成迁移时间 |
| `Trigger.DeviceEvent.event` | event Context 的 Takt-owned charging-connected/charging-disconnected/boot-completed ID；不把 disconnect 错当 state inversion，不猜 Tasker nativeCode |
| `Conditions.charging` | Task `admissionFilters.charging.required` 原布尔值；false=不要求，不是“必须未充电” |
| `Conditions.wifi` | `admissionFilters.wifi.required` 原布尔值；true仍是 activeNetwork Wi-Fi transport，不扩大为任意已连接 Wi-Fi |
| `Conditions.minimumBattery` | `admissionFilters.minimumBattery.percent` 原值，0=不要求；保留整数 `level*100/scale` 比较及不可读时 skip 的行为 |
| `actions` | Task nodes 原顺序递归映射；保留两个分支列表，包括未走到分支及空 ifFalse |
| 每种 `Action.guard` | Node `commonFields.if`；null仍null；guard v2 `version,predicates,connectors` 全保留；不得把空 predicates 与null合并，也不删 Even/Odd 隐藏 RHS |

**重要：**旧 Conditions 是 worker 开始时一次性 AND admission gate，且手动入口也经过 worker；不能直接迁成持续 level contexts，导致充电/Wi-Fi改变时额外触发 enter/exit。迁移放在 Task `admissionFilters`，明确 `sampleAt=runStart`、失败 `skipped`、首次失败顺序 charging→battery→wifi；新建 full Profile 才使用真正的 Context state machine。旧 scheduling/catch-up/token 去重策略须由版本化 `activation.policyId=autoflowSchedulerV2` 保留并在 B10补 fixtures，不凭本提案重写。

六种 action 保留为 **Takt-owned、实际执行合同**，ID `autoflow.action.notify/wait/vibrate/http-request/set-variable/branch`，specVersion1；不是在 native 431 specs 上补假默认。与 Tasker native 的 partial overlap 分开标注，后续升级成 full native-compatible spec 需要独立显式迁移，不做可执行 alias/shim。

| V2 Action 字段 | V3 对应，逐值不丢失 |
| --- | --- |
| `Notify.title`,`body` | 同名 String values，显式 `autoflowTemplateV2` binding；不插入 Tasker Icon/LED 等缺失字段 |
| `Wait.seconds:Long` | `params.seconds` DurationField(unit=seconds)，原整数1–300；不转Int、毫秒或截断；原有总等待校验保持 |
| `Vibrate.milliseconds:Long` | `params.milliseconds` DurationField(unit=milliseconds)，原整数1–5000；不把 one-shot 改成 pattern |
| `HttpRequest.url`,`body` | 同名 template values；HTTPS/无userinfo等旧校验保持 |
| `HttpRequest.method` | Enum IDs GET/POST/PUT/DELETE 原值，无自动扩大方法集 |
| `HttpRequest.saveAs` | VariableField 的原字符串，允许显式空串；非空时 `outputBindings` 派生为 response→task-local target，空串时[]；原字段是唯一真源，bindings不得独立漂移 |
| `SetVariable.name`,`value` | name为 task-local VariableField；value为 `autoflowTemplateV2` String；同样大小写、保留字和长度规则，不按 `%` 大写自动升级global |
| `Branch.variable`,`equals` | variable为 task-local readTarget；equals为 template；先读变量，未定义失败，再按精确字符串比较 |
| `Branch.ifTrue`,`ifFalse` | 同名 ordered child node lists；保留嵌套路径、只执行选中分支、取消与首错停止行为；不简单改成 guard 跳过一串动作 |
| 全部 `guard` | 原 literal guard v2；connector 六个 serial names/顺序及优先级 `Xor < Or < And < Xor2 < Or2 < And2`，不降格成普通 Boolean 同优先级链 |

| 其余 V2 字段 | V3 对应 |
| --- | --- |
| `Workspace.schemaVersion` | 从2改3，guard version仍2；不是把所有 nested versions统一改3 |
| `Workspace.automations` | profiles/tasks按上述映射，保存 task display/order 字段以逆映射原 automation list 顺序 |
| `Workspace.paused`,`keepScreenOn` | `settings.paused`、`settings.keepScreenOn` 原值；私有迁移不套用共享导出的清洗默认 |
| `Workspace.runs` | 私有数据迁入 `runs`，不是导入为待执行任务 |
| `RunRecord.id/automationId/automationName` | evidence id原值、taskRef由sourceId解析并保留sourceAutomationId；name作为历史snapshot原值，即使源Automation已删仍可保留历史而不造Task |
| `startedAt/finishedAt/status/source/message` | 同名值；六种旧RunStatus逐一映射同义状态，RUNNING→started并保留原status；启动恢复的interrupted转换另记事件，不在纯迁移中覆盖历史 |
| `StepLog.path/label/success/message/skipped` | 原path/label/message与两个bool全部保留；新derived outcome由它们计算，不能丢掉false+false和false+true的区别；继续拒绝success&&skipped |

### 5.4 可逆与 fixture 验收

“无损”指所有合法、已解码 V2 字段的值/行为合同可逆，不承诺恢复 JSON 空格、key顺序或未编码默认值。冻结前实现独立 `V2 -> V3 -> V2` projection，只对迁移后未新增 V3 能力的集合定义逆映射；编辑成V3-only能力后明确拒绝降级，不悄悄删除。

fixtures 必须覆盖五 Trigger、三 DeviceEvent、六 action、所有字段非默认值、false/0/空串/null/空分支、HTTP空/非空saveAs、隐藏 RHS、guard null/empty/v1解码成v2、六 connectors、nested branch、边界Long/日期/anchor、settings与所有run/step状态。逐字段 equality 和版本化 semantic trace 证明旧值不变；另设 `V3 -> JSON -> V3` 保留 hidden/optional/typed outputs/extension/scene字段的 fixtures、非法版本/字段/enum/引用的 atomic-failure fixtures。guard v1 是独立codec已支持的四operator迁移，不扩展为任意operator输入。

当前 [ActionGuardCodec](../core/src/main/kotlin/dev/neo/takt/core/ActionGuardCodec.kt) 已有严格版本解码、拒绝unknown fields并输出统一脱敏错误，可复用其边界原则，不能声称整个 V3 codec 已存在。

## 6. 两条 interchange 路径

### 6.1 Takt canonical JSON：严格、有版本、无损配置

包格式含 `format="takt.canonical"`、`schemaVersion=3`、spec revisions和graph。固定 DTO + kotlinx.serialization sealed discriminators，递归 `ignoreUnknownKeys=false`；拒绝未知版本/type/字段/enum、重复object keys/IDs、dangling references、超深/超大结构、不安全路径/插件payload。opaque Extension payload也只能在其声明的具体schema内出现，不提供全局unknown-field漏洞。

先限量读取、strict decode、migrate已知旧版本、结构与能力校验、完整图校验；全部成功后原子替换。导入为**disabled/non-running copy**，重分配ID且一次性重写引用，不自动授予权限或执行插件。为同时满足无损配置与安全导入，包内 `enabled`/precision等期望值原样保存在 `requestedActivation`；安装侧独立 `importHold=true` 阻止调度，用户确认激活后再应用，不能用覆盖enabled=false冒充round-trip。

无损canonical config export保存每个已声明字段，包括hidden/advanced/default/unset；Transient receiver/alarm/work tickets、锁、运行中协程不进入共享包。RunEvidence可私有保存；共享默认不带runs。当前 StateStore 共享导出清空runs并重置paused/keepScreenOn的行为是V2交换策略，不是V3无损定义；V2交换文件原本未包含的历史无法在迁移中复原。是否脱敏另用显式redacted variant，不把脱敏包称为无损。

### 6.2 Tasker XML `.tsk`：单独的 lossy / best-effort adapter

这里只提出 `.tsk` **导入**；不承诺 Tasker XML export 或 Tasker→Takt→Tasker 无损，不能把 XML acceptance 当 native runtime通过。禁用DTD/外部实体，限制字节/节点/深度，解析只在隔离内存中发生，不执行URL/Intent/provider代码。导入报告按 action/arg 路径列出 mapped/unsupported/ambiguous/loss；存在必要字段无法映射时不发布可运行Task，旧snapshot保持。

| XML 证据/元素 | Takt 映射 | 边界/损失 |
| --- | --- | --- |
| `Action/code` | 按固定Tasker版本与kind查nativeCode→唯一Takt ID/specVersion | 禁止标题相似join；无code mapping或lifecycle未定则unsupported |
| `argN` | 用registry原 `index=N` 找ParamSpec.nativeIndex，再解具体XML值模型 | 依据字段顺序而非label；XML N与tuple index对应仍需真实样本闭合，不可把一个样本推广所有arg类型 |
| Int/Str/App/Icon/Bundle 值 | 经registry+descriptor+flags-first-field+provider解码到typed value | XML每种具体结构尚不完整；未知类型/字段保留在单独导入诊断，不塞可执行params或静默忽略 |
| `ConditionList sr="if"` | Node `commonFields.if`，按observed operator code/operand/connector映射到guard | S 已证嵌套If表示；完整native operator codes未冻结，绝不按picker序号猜；缺失If→null |
| `<label>` | nullable label，原字符包括empty保留 | 原生UItrim与XML reader不一致，Takt不在解析时偷偷trim |
| `<se>false</se>` | `continueAfterError=true`，取native stop-on-error的反值 | S已证缺省se=true即continue=false；只适用于已证XML版本/路径，不推断任意旧版本 |
| Task identity/name/action顺序 | 新Task与ordered nodes、原生ID记source provenance | ID重分配；其余task/profile/project配置未经映射必须report loss，不假装tsk等同完整workspace |
| Tasker变量/输出/plugin/scene引用 | 专用compat dialect/Extension/ReferenceField | 只接受已闭合schema；缺少provider/引用或语义有争议则unsupported，不自动改成Takt template |

XML import必须给出已映射/未映射字段清单、原source hash/version和用户可见loss report。未知原始片段只可留在非执行导入报告供审查，不作为canonical escape hatch。允许明确接受损失的转换也不能生成no-op冒充成功；安全/必要配置缺失就拒绝该配置发布。

## 7. `taktDecision` ledger

以下是本提案遇到的已知 quirk/证据债务裁决。`proposed` 不等于 A1 已批准；现有冻结guard slice不因本表改语义。每条落地 spec 还应携带对应 source pointer 与最终reason。

| 事实/债务 | 证据 | 提案决定与理由 |
| --- | --- | --- |
| `an_notification_vibrate` code258 对 `ah_system_notification_vibrate`，prefix页另为`ah_notification_vibrate` | I `helpKeyJoins.conflicts` | `rename`；Takt采用清楚名称并保留两个source join，不能自动认作两个动作 |
| `cn_dialog` label=Settings，code30 | S category mapping、P §5 | `rename`→Takt category `settings`；保留native key/code/membership，不继承“dialog”误导，也不改变为弹窗类别 |
| `cn_task_control` label=Task，code105 | S category mapping | `rename`→`task`；显示名与行为清晰，membership不变 |
| action category140=`blank`/空label；event999也空label | S 两套category maps | `rename`→分别有namespace的`uncategorized`，UI显示“未分类”；不发明Tasker原标签，不据空label排除records |
| 多个code共享`word_deprecated` | L、M code419 | `rename`独立ID，lifecycle另证；marker和deprecated可执行旧动作不能混同 |
| nameKey/helpToken漂移：820 stay_on_while_plugged_in→stay_on；248 accessibility_lock_screen→turn_off_display；335 test_current_app→app_info；433 mobile_data_status_direct→mobile_data_direct；377 dialog_text_image→dialog_text；419 word_deprecated→battery_saver_mode；421 get_screen_info→get_screen_info_assistant；441 work_profile_private_space→work_profile；426 wifi_net_control→wifi_control | M `taktDecisionRename`/records | `rename`；保留原key和token，最终ID不从helpToken反推alias；精确字段以records为准 |
| M其余label/key/field/category/public-constant漂移与blank项 | M全部76条`taktDecisionRename` | `rename`候选全量纳入审查，下面列出全部code清单；literal差异不是历史bug证明，也不是语义等价证明 |
| state跨家族nameKey：135 an_auto_sync、188 an_dark_mode、190 en_any_sensor、193 an_matter_light、194 an_work_profile；event2096 sn_sleeping、2104 cn_scene_v2 | C parseValidation | `rename`按真实registry.kind派生state/event ID，不按前缀把state变action；E对应15个renameFields同样处理 |
| 空field label/key，缩写与错拼如`pl_file_to_save_with_ouput` | E unknowns、M code339 | `rename`明确字段key/label；原nativeIndex/labelKey保留，不靠修正后的拼写join |
| rawType跨registry及action first-field重载 | S flags/enumBinding，E rawTypeSemantics | `diverge`候选：canonical显式type；解码后的Bool/Enum命名`rename`，行为域仍按证据保留，不造rawType-only decoder |
| Notify LED被描述为rawType3或旧descriptor错位 | L parseValidation、S Notify correction | `diverge`于错误提取，不复制；当前LED证据是rawType0/index7。若旧副本不同需回修证据，不在本任务改JSON |
| mask1/2只有combined first-field consumer已证，单独业务名未知 | S flags | `adopt`已证分支，未知保留blocker；不命名restore-on-exit；value5不单独造enum |
| `?` default sentinel，state初始UI0/event numeric text可空 | E anchors/fields | `diverge`候选于UI隐式填值；canonical unset与0分开，UI可展示native hint但必须显式确认；持久化/执行语义尚未知，不能声称兼容裁决已闭合 |
| numeric descriptor两段默认min，空descriptor MIN/MAX sentinel | S Wait/Notify、E parsers | `adopt`已证默认规则；sentinel映射unset/未知域而不是用户字面值；异常bounds需resolver，不照抄非法default |
| Wait五分量全0 save rejected | S waitCode30BoundaryFacts | `adopt` literal cross-field rule；完整helper validation/variable grammar仍blocked |
| Label UI trim/empty→null，XML reader能保留empty | S commonFieldFacts | `diverge`候选：canonical原值保留，必要时单独验证label有效性；避免save/reopen数据损失；XML adapter报告差异 |
| Continue native存stop-on-error反值、se缺省true | S commonFieldFacts | `rename`为正向`continueAfterError`；adopt已证转换，失败状态不能冒充success |
| Event bool flags有priority/abort consumers、state无对应flags | S eventStateCategoryAndFlagFacts | `adopt`能力与实例值分离，event专有命名；不复用到state或Task priority |
| Event2088/2091各有尾随单个0，被tuple整除忽略 | C parseValidation | `diverge`于不完整tuple输入：研究证据保留，canonical严格拒绝残缺字段；不生成虚假参数 |
| E `var`是变量名filter，不等于expansion；Bundle summary不是output schema | E descriptorTokens/unknowns | `rename`为VariableField/nameFilter和BundleSelectField；不推断variableInputSupport或outputs |
| guide空glob匹配一切 vs APK `Expr.k` false | P §8 | `adopt`当前已冻结pinnedEnglish literal guard合同；`diverge`是未来新dialect候选，不在迁移改变旧guard |
| guide uppercase控制整pattern vs APK逐alternative/default-locale | P §8 | 同上`adopt`现有slice并保留矛盾；不得用统一ASCII-uppercase或另一glob库替代 |
| leading/trailing wildcard压缩、单次!、slash无escape、DOTALL、Unicode full-fold | P §8 | `adopt`已有guard slice；原pattern原值保留，不把normalized执行串写回配置 |
| English On/Off aliases与其他locale未闭合 | P §8 | `adopt`仅现有English scope；其他locale保持blocker，不声称“literal无需alias” |
| XOR n-ary exactly-one、六级precedence；unary RHS隐藏但保留 | P §8/Models | `adopt`已有guard v2；不转成left-associative binary XOR，不删RHS |
| numeric异常/rounding/grammar；regex静态find但不可安全执行 | P §8 | `adopt`已冻literal numeric；regex安全边界未闭合前unavailable，不缩小Java grammar假装兼容；malformed regex导入拒绝为`diverge`安全提案 |
| Task priority/test priority、operator prose计数、legacy global-array、%errmsg与release notes冲突 | P §6/§8 | `diverge`/`adopt`均待逐项A1裁决；禁止由本文猜默认或错误变量生命周期 |
| API27 Tasker APK、label/key缺失、help存在不等于native可执行 | P §1/§6、I、M uncovered | `diverge`于错误范围推断；Takt API26不变，缺失仅诊断，不能写removed或丢stable责任 |
| sentinel处理不一致：event8 field1初始空白、未编辑保存−1；state154初始显示`"0"`、保存0 | [Defaults/enums](evidence/tasker-6.7.9-defaults-and-enums.json) `evidence.contextBinding/contextSave`、`integerFields` | `diverge`：Takt只用单一显式`unset`表示未设定，与字面0分开；native adapter保留已证差异，不将历史隐式填值升级为canonical默认 |
| action rawType3既可为toggle-backed selector，也可为checkbox；已解码29个selector | [Defaults/enums](evidence/tasker-6.7.9-defaults-and-enums.json) `counts.actionType3SelectorFields`、`enums` | `rename`为有完整选项的`EnumField`或真正的`BoolField`；`diverge`于rawType3一律布尔的分类，不能将Off/On/Toggle域压成true/false |
| `an_battery_saver_mode`实际为code419、title key=`word_deprecated`，仍有静态执行路径 | [Identity reconciliation](evidence/tasker-6.7.9-identity-reconciliation.json) `absentIdentityResolution.perIdentity` | `rename`为明确的Battery Saver身份，保留419/title/help provenance；title marker不等于无实现，也不证明所有设备可用 |
| crypto常量仍在，但7个numeric行及7个key行无静态实现注册；`a1` exclusion set明确排除428/429/434/435/436/437，423只证registry缺失 | [Identity reconciliation](evidence/tasker-6.7.9-identity-reconciliation.json) `absentIdentityResolution` | `diverge`：不把14个`removed-no-implementation`研究行生成为可执行能力；这是有界静态推断，不是全程序无实现证明，也不能推广到AI等15个unknown |
| Notify code523的LED Colour在index7；另一个Notify LED code525的Colour在index4 | [Defaults/enums](evidence/tasker-6.7.9-defaults-and-enums.json) `anchors.notifyLedColour/separatelyNamedNotifyLed` | `rename`：明确区分Notify与Notify LED，保留各自code/nativeIndex；共享`led_colours`不构成身份合并，MIN_VALUE不当有效选项 |

M全部76条rename hint code清单（精确reason以source为准，避免复制另一份逐field registry）：

`314, 820, 313, 316, 317, 318, 312, 321, 323, 322, 806, 326, 324, 325, 327, 248, 337, 338, 335, 339, 351, 360, 363, 364, 365, 366, 370, 375, 903, 433, 377, 378, 126, 352, 379, 391, 383, 384, 487, 389, 390, 392, 393, 394, 488, 396, 399, 548, 414, 465, 419, 421, 431, 102, 432, 438, 441, 448, 446, 460, 461, 426, 469, 470, 473, 113, 474, 479, 481, 482, 483, 485, 246, 244, 219, 249`。

## 8. 冻结后的变更原则

冻结对象必须是有实际字段、defaults、enum、binding、visibility、outputs、validation、requirements与fixtures的spec版本，不是本文的table counts。局部spec可按P的construction slice单独冻结，但不能用其通过宣称完整A2通过。

字段语义、默认、enum native mapping、scope或interpolation变化必须提升specVersion并给出显式migration；纯译名/help URL改变不改变ID。删除字段前必须证明所有旧值可迁移，否则拒绝升级并保留旧snapshot；不把unsupported配置转换成成功no-op。规范数据迁移、禁用导入和恢复运行是三个事务，后两者不以重新解释旧值代替迁移。

## 9. Freeze checklist：当前全部阻塞项

以下每项均未完全关闭。新增证据只按下表明确范围部分结项；其余关闭条件仍有效，fixtures 尚不存在的部分以建议路径代码字体标出，不创建虚假相对链接。

**Status 2026-12-03：12/12 blockers 有部分证据进展（B11/B12仅限下述切片），0 fully closed；A2 is NOT frozen（未冻结）。部分进展不等于满足整项关闭条件。**

| ID | 关闭条件（未满足则不能freeze） | 能关闭它的证据/验收artifact |
| --- | --- | --- |
| B01 | **partially closed — remaining:** 26个lifecycle unknown（15 action、6 event、5 state），以及A0的category、release additions、help冲突/缺页与身份合并审查。35个distinct registry-absent研究行（不是62）已裁决为5 aliases、1 existing active（`an_test`/115）、14 bounded-static removed-no-implementation、15 still-unknown；lifecycle unknown由38降为26，不证明runtime可用 | [Identity reconciliation](evidence/tasker-6.7.9-identity-reconciliation.json) `absentIdentityResolution/remainingForA0`：`an_do_not_disturb`→312/`an_interrupt_mode`、`an_vibrate_mode`→310/`an_silent_mode`、`an_work_profile`→441、`an_dialog_text`→377、`an_battery_saver_mode`→419/`word_deprecated`；AI、Notify V2、Mock Location等无静态注册，相关DTO存在不等于能力存在；M `coverage.uncovered`快照仍须按口径对照；P A0 |
| B02 | **partially advanced — remaining:** A1所有必需配置字段的完整schema，含431 action、91/52 context之外的Variable Value、task/profile/project、settings、variables/outputs、legacy scenes、V2 components/modifiers/events、plugins/shared config与交换。已整理10类配置family、431/1382 action与143/273 context inventory、6类Profile context及Wait/Notify/Shake局部字段；完整native form schema仍为0，计数/bridge类型不能结项 | [B02 config families](evidence/tasker-6.7.9-b02-config-families.json) `inventory/freezeAssessment/sourceFiles`逐类区分已证字段和unknown；L/M/C/E与[P catalog](TASKER_PARITY_CATALOG.json)继续补逐字段source/type/requiredness，不以inventory代替完整表单 |
| B03 | **partially closed — remaining:** 151个untouched-persistence值未知（负值/sentinel spinner初始化、条件selector与device-derived选项）、action/provider特有system/device seeds、bool descriptor及异常bounds裁决、全部字段native save/reopen证据。380个int的descriptor default已分类：literal174 / sentinel-min3 / none203；none不证明无UI默认 | [Defaults/enums](evidence/tasker-6.7.9-defaults-and-enums.json) `integerFields/stringFields/counts/unknowns`、`evidence.descriptor/contextBinding/contextSave`：缺第三token回退minimum，Wait五项是literal0；显式`?`→MIN_VALUE；event8 field1空白/−1对state154的`"0"`/0是legacy debt，按§7显式unset提案裁决；S commonFieldFacts/E作为其余consumer输入 |
| B04 | **partially closed — remaining:** device-derived CPU选项成员、conditional/platform/provider选项变更规则与完整能力组合、未定spinner/default映射及action first-field exceptions审查。已解码217个enum字段：172 action（含29个toggle-backed selectors）、45 context usages绑定35 lists；计数不等于所有动态resolver闭合 | [Defaults/enums](evidence/tasker-6.7.9-defaults-and-enums.json) `enums/counts/unknowns/anchors`：Notify523 LED Colour=index7，独立Notify LED525=index4；Shake Axis三项、default0；E `enums/fields`、S enumBinding及M provider specs继续补动态证据 |
| B05 | **partially advanced — remaining:** 每字段conditional visibility、disabled行为、hidden-value edit/save/reopen、helper post-bind mutations；Wait实际mask、逐控件enablement、实际helper/异步callback及common-field影响仍未知。已追踪generic visibility/enablement链，Q4遍历全部schema indices且所见保存循环不检查visibility mask；这是隐藏bound值可能保留的静态推断，不是round-trip实测。N4仅对130直接处理，不证明Wait无helper mutation | [B05 visibility/helper](evidence/tasker-6.7.9-b05-visibility-helper.json) `waitCode30.visibilityPipeline/enablement/hiddenValueSave/helperPostBinding/statusDetails`及S `waitCode30BoundaryFacts`；generic初始true数组不能当Wait五项全visible；仍需编辑→保存→重开fixtures |
| B06 | **partially closed — remaining:** 165个unknown字段、106个conditional字段的provider条件，逐能力runtime expansion/绑定语义；scope/type/lifetime/escaping/indirection、arrays/structured/prefix/builtins/scene/plugin outputs、unresolved text vs maths、lazy guard、errors与cancel下输出有效性。1,655字段的editor input分类为yes964 / no420 / conditional106 / unknown165；editor接受并保存变量文本不等于已证runtime展开 | [Variable input support](evidence/tasker-6.7.9-variable-input-support.json) `decisionProcedure/fields/counts/perFieldUnknowns/validationAnchors`：按rawType与option-array presence判定，不用O0/P/N作variable bit；Wait×5与Notify Title/Text均yes。S `declaredOutputs`、P §D/§8及catalog继续补输出合同；拟`docs/evidence/canonical-schema-fixtures/variable-output-contracts.json` |
| B07 | **partially advanced — remaining:** Tasker逐能力permission/API/helper/role/hardware/root/ADB/Shizuku/plugin/background requirements、Takt未实现家族与完整API26/35 conditional matrix，以及granted/denied/revoked/unsupported runtime/device验收。已记录Takt当前六action、Wi-Fi准入、exact/inexact/expedited调度、boot/time恢复和charging monitor的源码guard/permission与失败边界；Tasker APK minSdk27不证明单能力需求或API26行为，Takt floor仍26 | [B07 capability requirements](evidence/tasker-6.7.9-b07-capability-requirements.json) `apiFloorDistinction/capabilities/remainingForB07/sourceAnchors`；P §I与catalog继续补逐能力records，不把manifest全局项或现有Takt实现当Tasker全量matrix；后续runtime/device证据与A2设计状态分开 |
| B08 | **partially advanced — remaining:** 完整structural/cross-field/resolved/capability validation、Wait helper/完整save grammar、error/output/cancel有效性、Tasker Continue运行语义、regex complexity/cancellation安全与native error fixtures。已追踪M4→D5→Q4、五项literal全0且text-mode全false的拒绝gate及helper.f4尾门、Continue反向存储、regex Matcher.find/语法异常路径与Takt当前失败/取消行为；越过zero gate不代表接受，静态regex路径不证明可安全执行 | [B08 validation/errors](evidence/tasker-6.7.9-b08-validation-errors.json) `taskerWait/taskerContinueAfterError/taskerRegex/taktCurrentBehavior/remainingForB08`，S Wait boundary/common fields及P §3/§8；完整validation不能只靠zero rule或timeout结项 |
| B09 | **partially advanced — remaining:** 每条quirk最终`taktDecision`/命名override审查、版本化source contradictions裁决、locale/regex边界。已审计12条existing decisions、76条modern rename hints及15个context rename fields；hints的`decision:null`仍是候选，不是semantic alias。task/Test priority、operator prose计数、global-array/release notes、%errmsg、cn_dialog、Label兼容裁决等仍unresolved；35行unsupported不能缩减scope | [B09 decision audit](evidence/tasker-6.7.9-b09-decision-audit.json) `decisionDiscipline/modernRenameHints/contextRenameFields/auditedExistingDecisions/unresolvedContradictions/remainingForB09`；P §5/§8、I、M、E与§7 ledger保留逐项source；仅pinned-English literal glob已有限裁决，不外推locale |
| B10 | **partially closed — remaining:** v3 DTO/codec、显式presence语义（v2不能区分absent-default与显式空串、absent guard与显式null）、Workspace2→3可逆迁移、旧调度/准入/六action/guard semantic traces、settings/history/order保持与atomic storage recovery。v3迁移验收必须让每个v2 golden→v3→v2恢复相同golden bytes，不得改golden掩盖损失 | [v2 fixtures](../core/src/test/resources/canonical-fixtures/v2/)已有14 valid、6 invalid及expected、14 goldens；[CanonicalRoundTripTest](../core/src/test/kotlin/dev/neo/takt/core/CanonicalRoundTripTest.kt)提供20个v2参数用例；[Fixture说明](evidence/canonical-schema-fixtures/README.md)明确既有值往返及presence局限，不是v3验收。拟`docs/evidence/canonical-schema-fixtures/workspace-v2-v3.json`；Models/Validation与worker/engine/schedule/store合同继续作为迁移依据 |
| B11 | **limited slice closed; blocker only partially advanced — remaining:** 完整v3 graph/typed-unset、StateStore事务导入/持久化失败atomic recovery、JSON Schema与Kotlin DTO全字段一致及完整失败fixtures。现有`autoflow.canonical.workspace` envelope v1仅包装当前Workspace v2：显式false/0/empty/null、严格unknown/missing presence rejection、secret-bearing与redacted区分且redacted不可导入、`disabled-copy`保留requested activation并由导入接入创建禁用副本、legacy Workspace v1/v2读取；不是Workspace v3，也未建立typed unset | [CanonicalWorkspaceExchange](../core/src/main/kotlin/dev/neo/takt/core/CanonicalWorkspaceExchange.kt)、[import接入](../app/src/main/kotlin/dev/neo/takt/runtime/AutoFlowGraph.kt)、[CanonicalWorkspaceExchangeTest](../core/src/test/kotlin/dev/neo/takt/core/CanonicalExchangeTest.kt)、[fixture说明/已验证命令](evidence/canonical-schema-fixtures/README.md)：7 exchange/XML + 20 round-trip tests通过；此结果不验收StateStore事务/atomic recovery。拟`docs/evidence/canonical-schema-fixtures/canonical-roundtrip.json`与完整版本化schema仍未提供 |
| B12 | **limited Wait slice only; blocker partially advanced — remaining:** 真实完整样本成功导入、其他action/Task/Profile/Scene、If operators/label/se/provider/plugin映射与更广loss fixtures。现有pinned 6.7.9 parser仅映射Wait literal arg0..4（MS=0、合计1–300秒）；真实XML仅作partial config inspect/blocking validation：可识别Wait，但`se=false`不可表示，加上4个unsupported actions，整份拒绝导入。成功的minimal Wait XML明确为synthetic，绝非authentic导出。secure parser禁DTD/external entities并限制大小/深度/nodes/text；结构化loss report含path/code/blocking与来源hash，unsupported action/Task字段/Profile/Scene拒绝，不静默删项 | [TaskerXmlImport](../core/src/main/kotlin/dev/neo/takt/core/TaskerXmlImport.kt)、[exchange/XML tests](../core/src/test/kotlin/dev/neo/takt/core/CanonicalExchangeTest.kt)、[真实partial XML](evidence/tasker-6.7.9-api30/130-ParityFormEvidence.tsk.xml)、[fixture说明](evidence/canonical-schema-fixtures/README.md)，S `commonFieldFacts.xml_codec`及[Native provenance](evidence/tasker-6.7.9-api30/provenance.json)；拟`docs/evidence/canonical-schema-fixtures/tasker-xml-import.json`仍未提供。未知完整Tasker XML schema继续阻塞兼容冻结，不声称XML无损或Android parser已实机验收 |

B01–B09封闭A0/A1与语义输入，B10–B12封闭迁移/交换验收，才可提交A2正式freeze review。UI/runtime/device各自仍需后续门禁，不能把doc检查或schema生成当设备通过。本文可交给实现者作为模型提案，不能交给用户当“完整Tasker配置已经支持”的承诺。
