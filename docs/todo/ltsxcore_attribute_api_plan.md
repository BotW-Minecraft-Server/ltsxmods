# ltsxcore Attribute API 实施方案（AT0–AT6）

状态：设计方案，2026-11-27 定稿（含"属性系统为 core 自有子系统、不注册为 ICoreModule"的决定）。未开工，AT0 待方案确认后启动。工期为工程估算，不是运行验证结果。

## 1. 定位与结论

- Attribute API 是 core 的平台能力，**不注册为 ICoreModule**，按 Fizzy／CoreData／CoreNetwork 同级的 core 自有子系统实现，在 `LtsxCoreMod` 构造函数中、`ModuleManager.discoverAndLoad` 之前 bootstrap。理由：
  1. `ICoreModule`／ServiceLoader 是外部 jar 的接入缝；ltsxcore 自身的 `META-INF/services` 文件是空模板，core 子系统全部直接 bootstrap（Fizzy 同例）。
  2. 注册中心必须在所有模块 `onRegister` 之前就绪；若 attribute 自身也是模块，只能靠 `loadOrder` 抢先，未来任何更小 order 的模块都会静默破坏注册时序。
  3. `ModuleManager` 对每个模块 try/catch 后继续加载；平台 API 失败应 fail-fast，而不是带着残缺服务运行到下游 `CoreServices.get` 才炸。
  4. `ICoreModule` 只有 `onRegister`／`registerLtsxCommands`，没有事件挂载点，无法承载 Clone／tick 监听。
  - 代价：`/ltsx attribute` 调试命令直接挂 `CoreCommands`，不走 `registerLtsxCommands`（与 Fizzy 无命令注册的先例一致）。
- 两种属性类型：
  - **原版类型**：API 是门面（facade），直接委托原版状态（生命、护甲、移速、饥饿、经验、空气等），**不镜像**进 playerData，避免双数据源。
  - **LTSX 类型**：core 全权管理，持久化在 playerData；值的具体变化（施法消耗、装备修正等）由模块驱动，core 只提供统一 CRUD。
- 范围：core 只做注册、存储、解锁、CRUD、修正、上限重算、恢复（regen）、同步与事件；不做 UI，不校验技能逻辑，第一阶段不做 datapack 定义。
- AT0–AT6 约 6–10 个工作日；logica 迁移（mana／energy／mastery／rune 修正、Fizzy HUD 接入）为独立后续任务 AT7，另行计划。

## 2. 代码基线与复用边界

| 既有设施 | 复用方式 |
|---|---|
| `CoreData.getPlayerTag／putPlayerTag` | LTSX 属性持久化落在 playerData 根键 `ltsxcore` 下的子键 `attributes` |
| `CoreServices` | `register(IAttributeService.class, ...)` 公开服务，供不经静态门面的依赖注入 |
| `CoreNetwork` + NEB | 属性同步载荷走 core 统一传输，自动获得聚合／压缩 |
| `MasteryFeature` 的生命周期接线 | login／logout／**Clone**／respawn／changedDimension／tick 模式照搬 |
| `PlayerMasteryData` 的 NBT 风格 | `schema_version` + 保留未知字段，防未来 schema 升级丢数据 |
| `MasteryNetworking` 的反射客户端 handler | 客户端缓存类仅物理客户端加载，服务端不引用 client 类 |
| `CoreCommands` | `/ltsx attribute` 调试菜单（core 内直接挂载） |
| `CoreConfig.enableDebug()` | 门控调试属性注册，避免生产环境带调试数据 |

版本事实：

1. 1.21 原版 `AttributeInstance` 的修改器以 `ResourceLocation` 为键，但 `addPermanentModifier` 对同 id 的行为不作为依赖依据；幂等 apply 统一"先 `removeModifier(sourceId)` 再 add"，原版与 LTSX 两类一致。
2. `MasteryFeature` 已验证 `PlayerEvent.Clone` 复制 `CoreData` 子键是死亡保数据的可行路径，attribute 沿用同一写法。
3. `CoreNetwork.registerInternal` 在 `RegisterPayloadHandlersEvent` 前调用均有效（注册表缓存 + NEB 命名空间重建），attribute payload 在构造函数阶段注册即可。

## 3. 设计决策

- **D1 单一数据源**：原版类型只委托不落盘；LTSX 类型只落盘不碰原版。API 层按 id 的 namespace 分流（`minecraft:*` → 原版绑定，其余 → LTSX 容器）。
- **D2 原版绑定分两类**：
  - 通用绑定：凡有 `AttributeInstance` 的（`Attributes` 注册表全部：max_health、armor、armor_toughness、movement_speed、attack_damage 等）→ 委托 `AttributeInstance`；modifier 映射为原版 `AttributeModifier(sourceId, amount, op)`，幂等 helper 先 remove 后 add。
  - 特例绑定：饥饿（`FoodData`）、`xp_level`、`xp_points`、air 无 `AttributeInstance` → 专门的 `VanillaBinding` 实现 CRUD 映射；第一阶段不支持 modifier（原版无对应上限概念，硬造会与原版逻辑冲突）。
  - id 统一使用 `minecraft` namespace，如 `minecraft:hunger`。
- **D3 修正（modifier）：持久化 + sourceId 幂等替换**：modifier 列表持久化在 playerData；`addModifier` 按 sourceId **替换**而非追加 → 反复穿脱装备、重登、换维度天然不叠加。上限永远是 `baseMax + Σmodifier` 的即时计算值（MULTIPLIED_BASE／MULTIPLIED_TOTAL 采用与原版 `AttributeInstance.calculate` 相同的公式与顺序），不写回基础数据；remove 后上限自动回落，当前值 clamp 到新上限。
- **D4 注册窗口与冻结**：registry 从 bootstrap 起接受 `register(...)`，首次 `ServerStartingEvent` 冻结；冻结后注册抛 `IllegalStateException` 并记 error。重复 id 直接报错。强制校验 id 的 namespace 等于注册模块的 moduleId（防第三方抢注 `ltsx:mana`），见默认值表。
- **D5 tryConsume 语义**：core 只查资源级前置（已解锁 + 余量足够）；技能是否可施放、目标是否有效由调用方（通常是注册属性的模块）自行判断。基础方法之外提供事务式重载：action 返回 false 或抛异常时自动退还 amount，实现"失败不吃资源"。
- **D6 未注册与未解锁是两种状态**（沿用 mastery API 约定）：未注册 → 抛 `IllegalArgumentException`（调用方 bug）；已注册未解锁 → `isUnlocked=false`、`getCurrent=0`、`getMax` 返回定义值；`hiddenUntilUnlocked(true)` 的属性在解锁前不同步到客户端。
- **D7 core 子系统定位**：见 §1；bootstrap 顺序确定，不依赖 loadOrder。

## 4. 建议默认值（可调，不阻塞开工）

以下为使方案可实施而提出的默认规则，实现前可调整：

| 问题 | 建议默认值 |
|---|---|
| regeneration 单位 | 每秒（double）；tick 内按 dt 累加。示例中 energy `2.0/60`、mana `1.0/5` 按每秒解释 |
| 死亡策略 | 定义级 `resetOnDeath`，默认 KEEP（保留当前值），可配 RESET_FULL；Clone 整体复制后于 respawn 应用策略 |
| 重登策略 | 保留当前值 |
| modifier 持久化 | 持久化 + sourceId 幂等替换（D3） |
| namespace 校验 | 强制 id namespace == 注册模块 moduleId |
| 未解锁时 getCurrent | 0 |
| 值类型 | 统一 double；特例绑定内部转换（饥饿／经验取整） |
| 死亡期间 regen | 不恢复，定义级可配 |
| minValue | 默认 0，作为 clamp 下限 |
| 同步默认 | `synced=true`；threshold 1e-3；tick 末按玩家合并增量；登录／重生／换维度全量 |
| hiddenUntilUnlocked 默认 | false |

## 5. 包结构与文件清单

```text
ltsxcore-1.21.1/src/main/java/link/botwmcs/core
├─ api/attribute/                        # 公开 API（目录已存在）
│  ├─ LTSXAttributes.java                # 静态门面：register() + 全部查询/修改方法
│  ├─ AttributeConfig.java               # DSL：baseMax/minValue/regeneration/hiddenUntilUnlocked/
│  │                                     #   resetOnDeath/regenWhileDead/synced/syncThreshold/
│  │                                     #   displayName/displayColor
│  ├─ AttributeDefinition.java           # 不可变定义（record）
│  ├─ AttributeOperation.java            # ADD_VALUE / MULTIPLIED_BASE / MULTIPLIED_TOTAL（对齐原版）
│  ├─ AttributeModifier.java             # record(sourceId, amount, operation)
│  ├─ AttributeSnapshot.java             # 不可变读视图（id, unlocked, current, max）
│  ├─ IAttributeRegistry.java            # definition(id) / definitions() / revision()
│  ├─ IAttributeService.java             # CRUD（javadoc 注明 server-thread-only，同 mastery 风格）
│  ├─ VanillaAttributes.java             # 原版绑定目录：通用绑定工厂 + hunger/xp/air 特例绑定
│  └─ event/
│     ├─ AttributeUnlockEvent.java
│     ├─ AttributeValueChangedEvent.java # 带 cause: CONSUME/RESTORE/REGEN/SET/DEATH_RESET/CLAMP
│     └─ AttributeModifierChangedEvent.java
├─ service/attribute/
│  ├─ AttributeRegistryImpl.java         # 注册、namespace 校验、冻结、revision
│  ├─ AttributeServiceImpl.java          # 编排：校验→变更→clamp→事件→标记 dirty
│  ├─ PlayerAttributeContainer.java      # NBT 模型（schema_version，保留未知字段）
│  ├─ AttributeBootstrap.java             # 生命周期接线 + regen tick + dirty 队列 + 冻结监听（同 FizzyBootstrap 模式）
│  ├─ AttributeNetworking.java           # CoreNetwork.registerPlayToClient
│  ├─ AttributeSyncPayload.java          # 二进制 StreamCodec，服务端→客户端
│  └─ client/AttributeClientAccess.java  # 反射加载的客户端缓存，供 HUD/UI 读取
```

接线修改（各 1–2 行）：

- `LtsxCoreMod`：构造函数插入 `AttributeBootstrap.bootstrap(LOGGER, modBus);`（同 `FizzyBootstrap.bootstrap(LOGGER, modBus)` 签名），位置在 `CoreNetwork.register(modBus)` 之后、`ModuleManager.discoverAndLoad(...)` 之前。
- `CoreCommands`：新增 attribute 菜单挂载。

模块侧使用示例（logica 等，AT7）：

```java
// ICoreModule.onRegister 期间
LTSXAttributes.register(ResourceLocation.parse("ltsx:energy"), config -> {
    config.baseMax(100);
    config.regeneration(2.0 / 60);            // 每秒
    config.hiddenUntilUnlocked(true);
});
LTSXAttributes.register(ResourceLocation.parse("ltsx:mana"), config -> {
    config.baseMax(40);
    config.regeneration(1.0 / 5);
    config.hiddenUntilUnlocked(true);
});

// 运行期（服务端线程）
if (!attributes.tryConsume(player, MANA, 20)) return;   // 解锁与余量不足时失败
// 或事务式：施法失败自动退还
boolean ok = attributes.tryConsume(player, MANA, 20, () -> castFireball(player));
attributes.addModifier(player, MANA, "magic_mastery", 20);
```

## 6. 公开 API 契约

```java
// 注册（bootstrap 起开放，首次 ServerStartingEvent 冻结；模块 onRegister 为主要消费场景）
LTSXAttributes.register(ResourceLocation id, Consumer<AttributeConfig> config);
LTSXAttributes.registerVanilla(Holder<Attribute> vanilla);   // 原版通用绑定批量接入

// 查询
boolean isUnlocked(ServerPlayer p, ResourceLocation id);
double getCurrent(ServerPlayer p, ResourceLocation id);
double getMax(ServerPlayer p, ResourceLocation id);
AttributeSnapshot snapshot(ServerPlayer p, ResourceLocation id);

// 修改（全部服务端线程）
boolean unlock(ServerPlayer p, ResourceLocation id);
boolean tryConsume(ServerPlayer p, ResourceLocation id, double amount);
boolean tryConsume(ServerPlayer p, ResourceLocation id, double amount, BooleanSupplier action);
double restore(ServerPlayer p, ResourceLocation id, double amount);   // 返回实际恢复量（受上限截断）
void setCurrent(ServerPlayer p, ResourceLocation id, double value);   // 管理员/调试，cause=SET
void addModifier(ServerPlayer p, ResourceLocation id, String sourceId, double amount); // 默认 ADD_VALUE
void addModifier(ServerPlayer p, ResourceLocation id, String sourceId, double amount, AttributeOperation op);
boolean removeModifier(ServerPlayer p, ResourceLocation id, String sourceId);
```

`IAttributeService` 与 `IAttributeRegistry` 另经 `CoreServices` 注册。客户端侧只有 `AttributeClientAccess.get(id)` 读缓存，无写入通道。

## 7. 数据模型（playerData NBT）

```text
player.getPersistentData()
└─ ltsxcore                      # PLAYER_PERSISTENT_ROOT（既有，CoreKeys.PLAYER_PERSISTENT_ROOT）
   └─ attributes
      ├─ schema_version: 1
      └─ "<ns>:<path>"           # 每属性一个 compound，键为完整 id 字符串
         ├─ unlocked: byte
         ├─ value: double        # 当前值
         └─ modifiers: List<CompoundTag{source: String, amount: Double, op: String}>
```

规则：读取时 `original.copy()` 保留未知字段与未来字段（照 `PlayerMasteryData` 风格）；`schema_version` 超出支持范围 → 拒绝写入并告警；原版类型完全不落盘（D1）。

## 8. 生命周期与运行时行为

### 8.1 Bootstrap 顺序（LtsxCoreMod 构造函数）

```java
CoreServices.bootstrap();
FizzyBootstrap.bootstrap(LOGGER, modBus);
CoreConfig.init(modBus);
CoreNetwork.register(modBus);
CoreData.bootstrap();
AttributeBootstrap.bootstrap(LOGGER, modBus);            // 新增：必须在 ModuleManager 之前
CoreEvents.init(NeoForge.EVENT_BUS);
CoreCommands.init(NeoForge.EVENT_BUS);
ModuleManager.discoverAndLoad(...);                       // 模块在此期间 register(...)
```

### 8.2 玩家生命周期事件

| 事件 | 行为 |
|---|---|
| `PlayerLoggedInEvent` | 容器加载、应用 regen 索引、全量同步 |
| `PlayerLoggedOutEvent` | flush dirty、丢弃该玩家内存态 |
| `PlayerEvent.Clone` | 整体复制 `ltsxcore:attributes` compound（照 MasteryFeature 写法） |
| `PlayerRespawnEvent` | 按各属性 `resetOnDeath` 应用死亡策略 + 全量同步 |
| `PlayerChangedDimensionEvent` | 全量同步（避免陈旧缓存） |
| `ServerTickEvent.Post` | regen 累加 + dirty 队列 flush |
| `ServerStartingEvent` | registry 冻结 |

### 8.3 恢复（regeneration）

`ServerTickEvent.Post` 上只遍历"已解锁且 `regeneration != 0`"的属性（注册时建好索引，O(玩家×regen属性)）；每秒速率 × dt 累加，clamp 到 `[minValue, max]`；死亡玩家默认跳过（定义级可配）。变化量小于 `syncThreshold` 不触发同步。

### 8.4 上限重算与 clamp

`max = (baseMax + ΣADD_VALUE) ×(1 + ΣMULTIPLIED_BASE) ×Π(1 + MULTIPLIED_TOTAL)`（顺序对齐原版 `AttributeInstance.calculate`）。任一 modifier 变更即重算；当前值 > 新 max 时 clamp（cause=CLAMP），< minValue 时 clamp 上抬。

## 9. 事件通知

发 NeoForge 事件到 `NeoForge.EVENT_BUS`（模块经 `ctx.neoForgeBus()` 监听），服务端主线程同步触发：

- `AttributeUnlockEvent(player, id)`
- `AttributeValueChangedEvent(player, id, oldValue, newValue, cause)`，cause ∈ CONSUME／RESTORE／REGEN／SET／DEATH_RESET／CLAMP
- `AttributeModifierChangedEvent(player, id, sourceId, operation, kind)`，kind ∈ ADDED／REPLACED／REMOVED

监听方不得在事件内重入变更 API（同一属性同一 tick 内重入会被 dirty 队列自然合并，但禁止在事件里无限触发自身）。

## 10. 同步设计

- 载荷：`AttributeSyncPayload(mode: FULL|DELTA, count: varint, entries[count]{ id: utf, flags: byte(unlocked), current: double, max: double })`，二进制 StreamCodec，单包上限 64 条，超出拆成多个顺序载荷；走 `CoreNetwork.sendToPlayer`，由 NEB 自动聚合压缩，无需 mastery 式 JSON 分块。
- 时机：登录／重生／换维度 → FULL（仅 `synced=true` 的属性）；运行期变更 → tick 末按玩家合并为单个 DELTA；`hiddenUntilUnlocked` 且未解锁 → 不下发。
- 客户端：`AttributeClientAccess` 静态缓存 `Map<ResourceLocation, ClientState>`，payload handler 反射加载（MasteryNetworking 模式）；`get(id)` 返回 Optional，供后续 Fizzy HUD／占位符读取。本期不含任何 UI。

## 11. 调试命令

`/ltsx attribute` 菜单（挂 `CoreCommands`，权限 2）：`list`、`get`、`set`、`unlock`、`lock`、`consume`、`restore`、`addmod`、`removemod`、`clearmods`。全部经 `IAttributeService` 执行，行为与 API 一致（`set`／`clearmods` cause=SET，事件照发）。

## 12. 分阶段实施

| 阶段 | 内容 | 交付／验证点 |
|---|---|---|
| AT0 | API 契约：api/attribute 全部类型 + 事件类（纯契约，无实现） | 编译通过 |
| AT1 | AttributeRegistryImpl + namespace 校验 + 冻结策略 + 原版门面（通用绑定 + hunger/xp_level/xp_points/air 特例绑定） | `/ltsx attribute` 对原版属性／饥饿／经验完成查改；修改器反复穿脱不叠加 |
| AT2 | PlayerAttributeContainer 持久化 + AttributeBootstrap 生命周期（Clone/登录/登出/重生/换维度） | 死亡重生、重登、换维度后 LTSX 属性不丢不叠加 |
| AT3 | AttributeServiceImpl 全 API + 上限重算 + clamp + 事件 | 解锁／消耗／恢复／修正即时生效；事务式 tryConsume 失败退还 |
| AT4 | regen tick + dirty 跟踪 | 挂机回蓝；阈值外不发包 |
| AT5 | AttributeNetworking + payload + 客户端缓存 | 客户端缓存与服务端一致；hiddenUntilUnlocked 未解锁不下发 |
| AT6 | CoreCommands 挂 `/ltsx attribute` + `CoreConfig.enableDebug()` 门控注册调试属性 `ltsxcore:debug_energy`，跑全链路自测 | 命令演示全功能 |

工时估算：AT0–AT6 约 6–10 个工作日（单人，熟悉本代码库）。

## 13. 明确不做的事

- core 不镜像原版属性状态、不替模块判断技能有效性、不做任何 UI（只同步显示元数据）、第一阶段不做 datapack 驱动的属性定义、不做属性间依赖／派生计算（如"魔力上限受生命上限加成"留给模块用 modifier 表达）。

## 14. 后续任务（AT7，另行计划）

- logica 注册 `ltsx:energy`／`ltsx:mana`（按 §5 示例），值变化逻辑由 logica 自驱。
- mastery／rune 的修正改为向 attribute API 挂 modifier（如 `magic_mastery` +20 max mana），装备与祝福在装卸／过期路径调用 remove。
- Fizzy HUD／占位符经 `AttributeClientAccess` 读缓存渲染。
- 是否提供 datapack 定义与跨属性派生规则，届时另行评估。
