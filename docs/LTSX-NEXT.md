# LTSX NEXT 总体方案

**封闭生态 · 开发线 `26.1.x` · 默认 Minecraft Java 版 `26.1` · Fabric · Java 25 · 分支 `next`**

LTSX NEXT 只服务于 LTSX 自主管理的专用服务器和配套客户端。团队统一维护业务模块、运行环境、第三方构建及发行清单，整套产品一起编译、验证和部署。本文是设计方案，仓库尚无实现。所有验收项均待实测。

**开发原则。** 每个模块都是完整的 Fabric 模组，按玩法组织代码。可以直接使用 Minecraft、其他模块的实现和选定的第三方模组。需要共享本次开服的实例时使用 Service，有状态变化需要通知订阅者时发布 Event。`ltsxcore` 提供共同能力，业务调用无须逐次经过核心转发。

| 决策 | 位置 |
|---|---|
| 在哪里运行，升级到哪个版本 | [封闭生态与版本基线](#封闭生态与版本基线) · [Fabric 平台与工程结构](#fabric-平台与工程结构) |
| 谁定义接口，谁能操作游戏 | [ltsxcore 与模块职责](#ltsxcore-与模块职责) · [模块开发规范](#模块开发规范) · [原版机制与 Mixin](#原版机制与-mixin) |
| 如何声明依赖、选择调用方式 | [模块 API 的管理与调用](#模块-api-的管理与调用) · [模块发现与生命周期](#模块发现与生命周期) · [直接调用、Service 与 Event](#模块间通信) |
| 第一个版本如何开发和验收 | [第一阶段 API 清单](#第一阶段-api-清单) · [权限与广播](#权限与广播) · [命令与基础服务](#命令与基础服务) · [实施路线与验收](#实施路线与验收) · [第一阶段验收标准](#第一阶段验收标准) |
| 如何扩展业务 | [机械动力与 Create-Fly](#机械动力与-create-fly) · [第三方模组集成](#第三方模组集成) · [游戏数据与执行规则](#游戏数据与执行规则) · [网络与分端](#网络与分端) |

## 封闭生态与版本基线

| 范围 | 决策 | 执行规则 |
|---|---|---|
| 开发与验收 | `26.1.x` 为开发线，当前精确目标是 **`26.1`** | 默认开发环境、依赖解析、持续集成、专服与联机测试使用 `26.1`。不使用浮动版本，不自动升级补丁 |
| 正式运行 | 只在 LTSX 管理的专用服务器启用正式业务 | 发行清单固定服务器与配套客户端的各自内容。正式客户端不自行开启本地玩法，未完成发行校验的连接不能进入业务会话 |
| 内部开发 | 本地专服、测试客户端和 Probe 测试模组 | 单人内置服务器仅供明确启用的开发测试，遵守相同权限规则，不作为发行模式 |
| 依赖范围 | 每次发布只认一套游戏、加载器、API、模组与配置 | 清单之外的模组、版本不符、必需服务缺失或必要注入失败时，阻止该组合上线并指出原因。只验证团队选定的组合 |
| 接口演进 | 允许破坏性变更，提供方与消费方同步修改 | 不保留旧接口别名、双协议或跨加载器分支。新项目从新世界开始，正式数据升级须先备份并验证恢复 |

**封闭范围。** 正式服务端文件和部署配置只分发到团队管理的主机。部署端核对发行清单与实际文件，ltsxcore 核对运行中的模块和服务，客户端连接时核对发行标识。固定版本和握手只能校验组合是否符合要求，无法单独防止他人复制并运行服务端。若未来要求在复制后也拒绝运行，需另行设计受控的服务器身份验证。本方案不假定已有该能力。

**补丁升级。** 切换到其他 `26.1.x` 补丁时，新建候选清单，在同一变更中更新构建工具、第三方模组、Mixin 目标和双方协议。通过专服启动、客户端连接、权限与玩法回归后整体切换。回退时使用配套的完整发行物与数据备份。

## ltsxcore 与模块职责

`ltsxcore` 提供基础开发库与运行时管理。模块拥有自己的游戏内容、业务规则和原生接入，可以独立注册方块、物品、配方、事件、渲染器和 Mixin。是否能脱离其他模组单独运行，由实际的依赖关系决定。

| 所有者 | 负责 | 具体边界 |
|---|---|---|
| `ltsxcore` | 生命周期、服务、事件、权限、命令、消息、玩家、服务器、配置和日志 | 提供纯 Java API 和 Fabric 实现，维护 LuckPerms 接入。不反向依赖业务模块、业务契约包或 Create-Fly |
| Assistant | 广播、聊天、外观、音乐、界面 | 自行实现广播授权与发送，发布 `BroadcastSent`，自行维护客户端接管逻辑 |
| Logica | 热力、专精、符文 | 可直接访问区块、物品和玩家，维护专精服务、机器产热和奖励归属规则 |
| LogicB | 自有机械设备和多方块结构 | 直接依赖 Create-Fly，自己注册机器、方块实体、配方和渲染器，按需使用 Logica 的专精服务 |
| LogicC 与 LogicD | 自研内容之间的扩展 | LogicC 提供基础机器，LogicD 可继承、组合或调用其可访问实现，维护派生机器与独立注册项 |
| LTSX Create | 跨模块复用的机械查询、上游加工通知和共用修复 | 只在这些需求出现时引入。其他模块接入转轴、开发设备或访问上游类无需经过它 |
| Distribution | 统一构建、契约汇总、分端装配及验证 | 按实际使用关系生成发行清单，检查缺失依赖、重复类型和实现依赖环 |

共享能力进入核心前，先确认它能脱离具体玩法独立定义。例如玩家会话管理属于 `ltsxcore`，热力区段采样属于 Logica，粉碎机进度属于 LogicB。复用某台机器的基础实现时，可以直接依赖拥有它的模块。

## Fabric 平台与工程结构

### 运行环境

- **游戏和工具链。** 目标为 Minecraft `26.1`、JDK 25、Gradle、Fabric Loader、Fabric API 和面向未混淆游戏的 `net.fabricmc.fabric-loom`。按 [Fabric 的 26.1 说明](https://fabricmc.net/2026/03/14/261.html) 使用官方名称。工程验证后固定 Gradle Wrapper、Loom、Loader 和 Fabric API 的精确版本，不把第三方项目的快照插件版本直接当成发行锁定值。
- **权限。** LuckPerms（LP）是服务器必需依赖。由发行清单安装独立模组，`ltsxcore` 内置适配器。玩家授权统一使用 `LtsxPerm`。已有 [Fabric 26.1 发行记录](https://modrinth.com/plugin/luckperms/version/v5.5.42-fabric)，实际采用的构建须通过启动与授权测试。远程客户端无需 LP。
- **机械动力。** 唯一目标为 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly/tree/26.1)。纳入正式发行后固定提交和两端制品，不为其他移植版、加载器或未知模组维护兼容代码。首阶段 ltsxcore 可独立验收。

### 按功能组织源码

取消 `mod/` 和 `minecraft/` 的强制分层。原生方块、方块实体和加工规则可以放在同一功能包内。纯算法需要独立测试时再提取。以下目录是示例，只创建实际使用的部分。

```text
ltsxcore/
  src/main/java/…/ltsxcore/
    api/                         纯 Java 基础 API
    module/  service/  event/    模块入口、实例管理和事件分发
    permission/  command/        LuckPerms 与命令接入
    mixin/                       共用原版注入
modules/
  logica/
    src/main/java/…/logica/
      Logica.java
      api/                       专精、热力等公开契约
      heat/                      区块采样、传播计算、世界写回
      mastery/                   专精管理器、进度和升级事件的发布
      rune/                      符文物品、组件和绑定规则
      registry/  mixin/  util/
    src/main/resources/          模组元数据、公共资源和数据包
    src/client/java/…/logica/client/
      LogicaClient.java
      screen/  renderer/  mixin/
  logicb/
    src/main/java/…/logicb/
      content/crusher/           方块、方块实体、加工配方与菜单
      content/turbine/           涡轮与多方块控制器
      registry/  mixin/
    src/client/java/…/logicb/client/
      renderer/  screen/  mixin/
  assistant/
  ltsx-create/                   有共用联动需求时加入
tests/probe/                     测试发行组合
distribution/                    统一构建、契约汇总与分端装配
```

核心工程名、目录名和 Fabric 模组 ID 统一为 `ltsxcore`，发行文件名为 `ltsxcore.jar`。所有模块采用相同的功能包组织原则，`util/` 仅存放确实被多个功能复用的工具。

| 源码位置 | 可以使用 | 需要检查 |
|---|---|---|
| `api/` | JDK、ltsxcore 的纯 Java API、显式依赖的其他纯 Java 契约 | 单独编译，参数、返回值、注解、泛型和父类均不得引用游戏、第三方模组或实现类。无公开契约的模块可省略 |
| 公共功能包 | MC、Fabric、模块自身代码、已声明的其他模块 API 或实现、第三方模组 | 可直接处理原生数据与玩法。不得在公共类的签名、初始化或注入中加载客户端专属类型 |
| `mixin/` | 目标游戏或已声明依赖中的原生类 | 所属模块维护目标与注入点。公共和客户端配置分开，限定物理端 |
| `src/client/` | 界面、模型、渲染、音频、客户端 Mixin，以及已声明的客户端实现 | 独立客户端源码集与入口。专服运行路径不能引用这些类 |

### 一次构建，按端装配

`distribution` 从同一源码修订生成发行标识和两端清单，记录版本、模组 ID、文件摘要、配置、物理端、实现依赖和必需服务。Gradle 声明编译所需项目或制品，Fabric 元数据表达加载依赖，发行清单锁定实际版本。三者必须一致。

| 制品 | 内容 |
|---|---|
| `ltsxcore.jar` | 核心 API 和基础实现，不携带业务实现或第三方模组本体 |
| `ltsx-contracts.jar` | 汇总本次需要的模块 `api/`，作为独立契约包加载。仅包含公开的纯 Java 类型和加载元数据，不复制 ltsxcore 的 API |
| 各业务模组 JAR | 自己的实现、注册、资源和适用端的入口。排除已汇总的契约类，不复制被依赖模块的实现 |
| Create-Fly 与其他第三方 JAR | 保持各自模组身份。每个直接使用其原生实现的模块分别声明对应依赖 |

发行包中每个类型只允许一个定义。使用契约包的模块声明对该包的依赖。只依赖实现、无需对外公开类型的功能可以直接随所属模组交付，无需补建公共 API 或 Service。

## 模块 API 的管理与调用

### 将依赖声明在实际使用方

| 使用方式 | 编译时需要 | 运行时需要 |
|---|---|---|
| 使用公开的纯 Java 值对象或事件类型 | 相应模块的 `api/` | 汇总后的契约包。使用这些类型无需加载提供方实现 |
| 通过接口获取 `MasteryService` | Logica 的纯 Java 契约 | 契约包必须存在。开服时用 `require` 绑定必需服务，仅在发行清单允许缺少提供方时用 `find` |
| 直接继承 LogicC 的机器或调用其实现 | LogicC 的实现工程 | LogicD 在 `fabric.mod.json` 的 `depends` 中声明 LogicC 的实际模组 ID |
| 直接扩展 Create-Fly 方块 | 固定构建的 Create-Fly | LogicB 声明 `create` 为硬前置，发行构建装配相应制品 |

**允许模块成为其他模块的硬前置。** 直接引用其他模组的类时，不能用 `find`、反射或事件隐藏真实依赖。按 [Fabric 的依赖声明规则](https://docs.fabricmc.net/develop/loader/fabric-mod-json) 登记运行必需的模组。缺失时在部署或加载阶段失败。客户端专属依赖只在客户端装配和验证。

**依赖方向。** LogicD 可以直接继承 LogicC 的 `BaseMachineBlock` 和 `BaseMachineBlockEntity`，复用加工算法和注册对象，并为新方块注册自己的 ID 与适用的实体类型。跨模块访问遵循 Java 可见性。LogicC 若要获知派生机器完成加工，可订阅共享事件，避免反向依赖 LogicD 的实现。

模块间的实现依赖必须单向，构建时拒绝循环并报告完整路径。提供方变更构造器、注册对象、字段或注入点时，同步编译和测试所有直接受影响的模块。无需保留旧接口或另建模块依赖解析器。

### 服务的调用路径

以 LogicB 使用 Logica 的本服专精管理器为例，此处选择按接口绑定。LogicB 对 Create-Fly 的直接依赖可以与这条调用路径并存。

```mermaid
sequenceDiagram
    participant A as Logica
    participant C as ltsxcore 服务注册表
    participant B as LogicB
    A->>C: 注册 MasteryService 工厂
    C->>C: 校验唯一提供方并创建本服实例
    B->>C: 启动时 require MasteryService
    C-->>B: 返回与当前服务器绑定的服务引用
    B->>A: 使用已绑定接口查询专精等级
    A-->>B: 返回业务结果
```

1. **编译期。** Logica 在 `api/` 定义 `MasteryService`，在 `mastery/` 实现专精规则。LogicB 查询专精只需引用契约。若改为直接引用具体的 `MasteryManager` 类，则需声明对 Logica 实现的依赖。
2. **启动期。** Logica 声明服务工厂。ltsxcore 根据类型和来源检查唯一性，创建实例。LogicB 在 `onStart` 调用 `require(MasteryService.class)` 并保存本服引用。缺少必需提供方时整套启动失败。
3. **运行期。** LogicB 直接调用已绑定接口。无需查找 Logica、每 tick 查注册表、序列化请求或让 ltsxcore 为每项业务增加转发方法。玩家发起的受保护操作仍随调用传递本次身份并在执行点复核。
4. **停服期。** 销毁服务和调用方的本服状态，撤销监听。上一次开服的旧引用必须失效。下一次开服重新绑定。

## 第一阶段 API 清单

P0 先完成跨模块广播所需的功能，P1 补全配置与诊断。**两批均为第一阶段交付条件。** 下表为拟议接口，最后一列对应[第一阶段验收标准](#第一阶段验收标准)。

| 优先级 | API | 模块可用的最小操作 | 约束 | 验收 |
|---|---|---|---|---|
| P0 | Module | `LtsxModule.register(registration)`、读取模块 ID 和版本 | ltsxcore 管理声明来源，与原生注册分开 | M1、M2、M5–M7 |
| P0 | Lifecycle | `onStart(runtime)`、`onStop()` | 每次开服创建新实例，停服后旧引用失效 | M3、M4 |
| P0 | Service | `register(type, factory)`、`require(type)`、`find(type)`，诊断用 `has`、`providerOf`、`list` | 每个类型一个本服实例，允许按具体类注册 | S1–S4 |
| P0 | Event | `subscribe(type, listener)`、`publish(event)` | 在当前逻辑服务器内按事件类型同步广播 | E1–E3 |
| P0 | Permission | `LtsxPerm.register(node, description)`、`check(actor, node)`、`has(actor, node)` | 元数据登记与授权分离，运行时查询 LP | A1–A8 |
| P0 | Command | `command(path, policy, handler)`、读取 `CommandContext` | 固定路径、末尾文本、来源与权限声明 | C1–C3 |
| P0 | Message | `success(text)`、`failure(text)`、`player.sendMessage(text)` | 区分命令反馈和玩家消息 | C1、C3、S1 |
| P0 | Player | `id()`、`name()`、`position()`、`isOnline()` | `LtsxPlayer` 绑定当前会话，位置为只读快照 | G1、G2 |
| P0 | Server | `onlinePlayerCount()`、`onlinePlayers()`、`findPlayer(uuid)` | 限当前服务器，列表只读，查询允许返回空结果 | C1、G1 |
| P1 | Config | `load(defaults)`、`save(value)` | 按模块隔离，错误保留原文件 | F1、F2 |
| P1 | Logger | `info`、`warn`、`error` | 复用平台日志，自动附带模块身份 | F3 |

模块开发者按使用时机取得接口。

- **注册时**使用 `ModuleRegistration` 声明服务工厂、事件订阅、节点信息与命令。ltsxcore 根据注册器确定所有者，模块不能代其他模块登记。
- **运行时**通过 `ModuleRuntime` 取得 `services()`、`events()`、`permissions()`、`server()`、`config()` 和 `logger()`。运行期不能再注册或覆盖服务。
- **处理命令时**从 `CommandContext` 取得本次 `action()`、参数与回执。向下游服务传递同一个 `ActionContext`，不传入整份命令上下文或调用方的运行时。

## 模块发现与生命周期

### 原生注册与核心声明

**加载模组时**，模块通过 Fabric 或目标模组提供的入口，在规定阶段注册方块、物品、方块实体、数据组件和客户端渲染器。原生注册不等待 `onStart`，也不能依赖本服 Service 已存在。需要使用 ltsxcore 的声明与生命周期机制时，另用 `ltsx:module` 入口。

**收集 ltsxcore 声明时**，只处理 ltsxcore 管理的内容。

1. **发现模块。** ltsxcore 通过 Fabric 的 `main` 入口安装平台回调，使用 Loader 的 `getEntrypointContainers` 读取 `ltsx:module` 及来源模组，与该端发行清单标明的核心入口比对。只注册原生内容的模组仍由发行清单和 Fabric 校验，允许没有该入口。模块 ID、名称和版本取自 `fabric.mod.json`。入口顺序不作为业务依赖顺序。
2. **收集声明。** 使用核心生命周期的模组各声明一个 `ltsx:module` 公共入口。`ModuleRegistration` 接收服务工厂、事件监听声明、权限节点描述、命令和生命周期回调。入口构造器无副作用，提交声明期间不访问在线玩家或调用其他服务。
3. **校验后发布。** 检查模块身份、节点归属、命令路径和服务契约冲突。引用已由提供方声明的节点无需重复登记。失败时报告来源与冲突项，丢弃整批声明。已完成的原生注册不能靠清空服务表回滚，发生不可恢复的注册错误时终止启动。成功后关闭注册器并冻结声明。命令树重建只读取冻结结果。

### 每个逻辑服务器独立运行

| 时机 | ltsxcore 的动作 | 模块约束 |
|---|---|---|
| 准备开服 | 建立实例作用域，检查 LuckPerms 的安装与版本，准备配置、日志和监听 | 不捕获上一个世界的对象 |
| 服务初始化 | 在约定的启动检查点确认 LP API 可用，再由工厂构造全部服务实例 | 工厂不能在构造期间解析其他服务 |
| 服务绑定 | 允许模块在 `onStart` 解析依赖，全部成功后开放业务命令并发布 `ServerStarted` | 可获取同服服务，等全部就绪后再发起业务调用 |
| 正常运行 | `ModuleRuntime` 提供当前服务器的服务、事件、权限、玩家查询、配置和日志 | 首阶段业务回调在所属逻辑服务器线程同步执行 |
| 关闭 | 停止接收新操作，发布 `ServerStopping`，逆序执行清理，撤销服务、订阅和会话 | `onStop` 只清理本实例资源，重复关闭安全 |

服务器启动和停止接入 Fabric 生命周期回调。按 [LuckPermsProvider 的就绪要求](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/LuckPermsProvider.java)，不能在静态初始化或发现模块时取得 LP 实例。用目标构建实测回调顺序，在 LP 有机会完成初始化且业务入口尚未开放时校验。缺失、错版、仍未就绪或服务绑定失败都中止开服，逆序清理并报告原因。禁止阻塞游戏线程等待。

正式客户端不装 LP。`ltsxcore.jar` 在服务器启动路径核对 LP，远程客户端不能解析 LP 类型。开发时若启用内置服务器，同样要通过检查。

## 模块间通信

### 如何选择

| 需求 | 机制 | 谁决定接收方 | 例子 |
|---|---|---|---|
| 已知目标，复用算法、注册对象、方块或基类 | 直接调用、组合或继承 | 使用方在编译时选定 | LogicD 继承 LogicC 的机器，LogicB 扩展 Create-Fly |
| 需要当前服务器持有的实例，查询状态或执行操作 | Service | 消费方按类型获取，ltsxcore 绑定本服提供方 | LogicB 查询玩家专精，Assistant 提供广播 |
| 通知一项已完成的变化 | Event | 接收方自行订阅，发布者不指定模块 | 专精升级后，任务、成就和聊天模块各自响应 |

**直接调用。** 已经持有对象、调用无状态 API 或需要复用具体实现时，直接使用 Java 方法和类型。无需为每个方法增加接口、服务或事件。如果要让指定模块执行一项操作并确认结果，直接调用目标对象或已绑定服务的方法。第一阶段不提供定向事件。

**Service。** Java 的 `implements` 表明某个类实现了接口。哪个实例属于当前服务器、何时可用、何时失效，由 ltsxcore 的服务注册表和生命周期管理。服务既可按公开接口注册，也可按具体类注册。直接引用具体类的消费方要声明实现依赖。

| 公开操作 | 使用时机 | 语义 |
|---|---|---|
| `register(type, factory)` | 声明期 | 收集工厂，按逻辑服务器创建实例。重复提供同一类型时报出双方并拒绝覆盖 |
| `require(type)` | 启动绑定 | 获取必需实例。缺失时报告调用方和类型，终止本次开服 |
| `find(type)` | 启动绑定 | 契约类型存在、实现允许缺席时返回可选实例。不能补救缺失的基类或契约类 |
| `has(type)` | 诊断 | 表示是否已注册，不能代替权限检查 |
| `providerOf(type)` | 诊断 | 返回提供模块的 ID 和状态，供运维定位问题 |
| `list()` | 诊断 | 返回当前服务与提供方的只读清单，供 `/ltsx core services` 使用 |

业务只需注册、绑定和复用服务引用。后三项只用于诊断，业务方无需先问提供方的名字，再去另一个模块取实例。ltsxcore 在绑定时记录调用方与提供方，运行期间不热替换实例。服务方法自行检查作用域，停服后拒绝旧引用。直接调用不自动经过注册表，不能假定核心会拦截、记录或授权每次方法调用。

**三种机制可以用在同一台机器上。** 例如 LogicB 的粉碎机直接调用 Create-Fly 的方块实体方法获取转速。玩家操作前，LogicB 通过开服时绑定的 `MasteryService` 查询专精等级，依据结果决定能否操作。加工成功且产物已提交后，LogicB 再发布一次完成事件。没有订阅者也不影响机器工作。

### Event 按订阅关系广播

`publish` 把不可变事件交给当前逻辑服务器内订阅该类型的全部监听器。订阅者可以有零个、一个或多个。未订阅的模块不会收到通知。事件总线不会自动向玩家发送聊天消息，也不会把服务端事件转发到客户端。若需要在原版行为发生前取消或改写结果，使用对应的 Fabric 回调、上游扩展点或 Mixin。

例如 Logica 保存专精升级后发布 `MasteryLevelUpEvent`。Assistant 订阅后决定是否展示提示，任务模块订阅后推进进度。若要给远程玩家展示界面，仍由相应模块发起网络消息。

- `subscribe` 在声明期登记，开服时建立本服监听，停服时清理。`publish` 在状态提交后同步分发，不汇总返回值。
- 同一事件按订阅模块 ID、模块内声明顺序分发。监听器异常按订阅者单独记录，后续订阅者继续执行，已经完成的操作不会回滚或重试。
- 首批平台事件为 `ServerStarted`、`ServerStopping`、`PlayerJoin`、`PlayerQuit`。加入时会话已可用，退出时只传只读身份信息并使旧会话失效。
- 首个业务事件为 `BroadcastSent`，包含事件 ID、来源模块、发起者标识和投递人数。由 Assistant 在一次广播提交后发布一次。事件不携带可重用的授权、玩家操作句柄或正文。监听器不再负责发送同一条广播。
- 不承诺跨进程持久投递。事件不用于授权、取消、交易确认或请求返回值。首阶段不做通用优先级、异步总线或事件重放。

## 权限与广播

### 同一玩家执行同一动作，使用同一节点

**玩家直接使用 Assistant 广播，或通过 Logica 使用同样的自由文本广播，都检查 `ltsx.assistant.broadcast`。** Logica 仅仅多提供一个入口，不产生额外权限。测试期由 Probe 代替 Logica，无需提前实现 Logica。

| 要回答的问题 | 负责方 | 广播示例 |
|---|---|---|
| 谁在发起操作 | ltsxcore 根据真实命令来源与会话构造只读 `ActionContext` | 玩家甲 |
| 通过谁调用、由谁执行 | 命令上下文携带原始来源，Assistant 负责最终执行 | Logica → Assistant |
| 玩家能否执行该动作 | Assistant 在发送前用 `LtsxPerm` 检查当前发起者 | 查询玩家甲的 `ltsx.assistant.broadcast` |
| 谁能获得这个权限 | 服主在 LuckPerms 中管理玩家、组、继承和上下文 | 管理员组可以广播，普通成员默认拒绝 |

LuckPerms 的[权限持有者](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/model/PermissionHolder.java)包括用户和组。节点描述动作，服主可授给用户或组，游戏内按当前玩家的有效权限判定。模块名用于归属和诊断。查询服务不需要额外的玩家权限，也不授予执行权限。

### 入口与业务动作的区别

| 场景 | 授权规则 |
|---|---|
| 玩家直接执行 `/ltsx assistant broadcast <文本>` | 检查 `ltsx.assistant.broadcast` |
| 玩家使用 Logica 的广播别名，或通过 Probe 转调 | 原样传递发起者，检查同一节点。无需 `ltsx.logica.broadcast` 或模块调用节点 |
| Logica 增加“管理公告排期”功能 | 这是独立的业务动作，可单独定义 `ltsx.logica.announcement.schedule`。若同时允许玩家发布任意文本，还须满足广播授权。第一阶段不实现排期 |
| 玩家专精升级后自动发布固定格式公告 | 未来由已确认的升级事件触发，使用独立的受限模板。玩家无需自由广播权。模板只接受校验过的结构化字段，不提供任意正文入口 |
| 本机控制台、RCON、命令方块或来源未知 | 按命令逐项声明。首阶段自由广播仅接受有效玩家。本机控制台可用状态与诊断命令，其他来源默认拒绝 |

禁止将玩家输入包成“系统公告”来绕过授权。模块不能传入布尔授权标志、自选玩家 UUID 或自行创建系统发起者。玩家触发的操作必须沿用本次调用上下文，不能在丢失上下文时自动提升身份。

**直接引用实现也遵守同一规则。** 继承方块、调用具体管理器或使用原生入口时，把玩家操作交给同一个业务执行点。发起者身份来自本次可信上下文，不能用模块身份代替。记录模块来源便于诊断，不增加模块调用权限。

### LtsxPerm 的判定规则

`register` 在注册期登记节点名、功能说明与所有者，供诊断和文档使用，不修改用户、组或授权。广播节点由 Assistant 登记，Probe 引用契约中的同一个常量。登记目录不参与授权，移除提供方也不改变 LP 中的授权记录。

`check` 从当前 `ActionContext` 取得真实玩家，查询该玩家有效上下文下的[缓存权限结果](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/cacheddata/CachedPermissionData.java)。`has` 仅在 `ALLOW` 时返回真。

| ltsxcore 结果 | 来源 | 受保护的操作 |
|---|---|---|
| `ALLOW` | LP 有效结果为 `TRUE`，包括通过组继承的允许 | 放行 |
| `DENY` | LP 有效结果为 `FALSE` | 拒绝 |
| `UNDEFINED` | LP 返回 `UNDEFINED` | 默认拒绝 |
| `UNAVAILABLE` | ltsxcore 发现后端、用户数据、上下文或会话不可用，或查询失败 | 拒绝并给出可诊断原因 |

前三项对应 [LuckPerms 三态](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/util/Tristate.java)，最后一项由 ltsxcore 定义。组继承、通配符和上下文匹配由 LP 计算。ltsxcore 不自行合并规则，不叠加 OP、原版权限等级或单人游戏豁免，不长期缓存判定。游戏线程不等待外部数据加载。

### 广播服务的执行边界

Assistant 选用 `BroadcastService.broadcast(action, text)` 统一执行自由文本广播。Assistant 命令直接调用本服实例，Probe 用启动时取得的服务引用调用。两条路径最终执行同一方法。命令预检控制帮助和可见性，发送前仍需按当前会话复核同一节点。

```mermaid
sequenceDiagram
    participant P as 玩家
    participant C as Assistant 命令或 Probe 命令
    participant B as Assistant 广播服务
    participant L as ltsxcore LtsxPerm
    participant E as ltsxcore Events
    P->>C: 请求发送自由文本
    C->>B: 传递 ltsxcore 签发的原始发起者与正文
    B->>L: 检查当前玩家的广播权限
    alt 会话有效且允许
        L-->>B: ALLOW
        B->>B: 校验文本并向在线玩家投递
        B->>E: 发布一次 BroadcastSent
        B-->>C: 返回投递结果
    else 拒绝或不可用
        L-->>B: 拒绝原因
        B-->>C: 返回失败，不发送也不发事件
    end
```

- 空白或非法文本直接返回失败。每次请求向在线快照中每个仍有效的会话发送一条消息。投递人数按服务端成功提交给有效会话的次数统计，不保证客户端已显示。个别玩家离线不触发整批重发。投递数为零时返回未投递，不发布成功事件。
- 区分服务缺失、发起者失效、权限不足、权限不可用、无效文本和投递失败。调用方只返回命令回执，不重复广播。订阅失败不会改变广播结果。
- `LtsxServer` 不向业务模块公开可绕过该服务的任意全服广播快捷方法。业务模块不得循环私聊来绕开广播规则。同一 JVM 内运行的模组需要可信，注册约束与测试无法沙箱化恶意模组。

## 命令与基础服务

### 命令、来源和消息

ltsxcore 在 Fabric 命令注册回调中管理 `/ltsx` 根节点。第一阶段只提供固定子路径与一个末尾文本参数。`CommandContext` 提供只读来源、当前操作上下文、参数和回执。RCON、命令方块或实体均不能自动取得本机控制台身份。

| 路径 | 来源与策略 | 预期结果 |
|---|---|---|
| `/ltsx assistant status` | 玩家与本机控制台公开 | 返回 Assistant 状态和当前在线人数 |
| `/ltsx assistant broadcast <文本>` | 仅玩家，`ltsx.assistant.broadcast` | 调用 Assistant 自己的广播服务 |
| `/ltsx probe broadcast <文本>` | 仅测试，玩家使用同一广播节点 | 通过启动时绑定的服务调用，缺失测试中明确提示不可用 |
| `/ltsx core modules` | 本机控制台，或拥有 `ltsx.core.inspect` 的玩家 | 显示模块 ID、版本、状态及失败原因 |
| `/ltsx core services` | 同上一行 | 显示服务契约、当前提供方和可用状态 |

- 每条命令显式声明允许的来源及公开或受保护策略。`/ltsx core` 是 `ltsxcore` 保留的管理命令路径，其他模块不得占用。路径冲突在构树前失败。帮助与补全遵循同一策略，执行时始终重新判断。
- `success` 与 `failure` 将纯文本和执行结果返回当前命令来源。`sendMessage` 只给单个会话发送普通文本。命令回执、欢迎消息和广播正文分别计数。首阶段不设计富文本组件或通用参数框架。

### 玩家与服务器

`LtsxPlayer` 提供稳定 UUID、当前名称、带维度的坐标快照和在线状态。ltsxcore 根据服务器与连接签发短期引用。同一 UUID 重新连接后，旧引用不能发送消息，读取位置须报告失效。长期数据只记录稳定 ID。

`LtsxServer` 提供当前在线人数、不可修改的玩家列表快照与按 UUID 查询。找不到玩家返回空结果。开发环境中的内置服务器遵循相同的逻辑端规则，数据不能跨世界共享。

### 配置与日志

- ltsxcore 为每个模块分配 `config/ltsx/<modId>/`。首次启动缺少配置时生成默认值，已有数据先解析并校验再交付。保存先写临时文件，成功后替换。解析或写入失败保留原文件，报告模块与原因。
- Assistant 的首个配置包括欢迎消息开关和文本。玩家加入时读取本次启动的有效配置。已有配置损坏时停用欢迎功能并记录错误，广播仍受原权限策略保护。首阶段不要求热重载。
- 日志复用平台设施。跨模块失败由执行点记录操作、可确认的调用来源、提供模块、节点和结果。禁止输出凭据、完整玩家数据、私聊内容或广播正文。日志不得让普通玩家看到内部异常堆栈。

## 模块开发规范

1. **按功能归属代码。** 新增方块、实体、加工算法和专属 Mixin 由玩法模块维护。只为确实需要独立复用的部分提取公共 API。
2. **声明真实依赖。** 可以直接使用其他模块与第三方模组的实现。同步更新 Gradle、`fabric.mod.json` 和发行清单。不得通过反射隐藏硬前置，不建立循环实现依赖。
3. **保持两个边界。** 模块的 `api/` 保持纯 Java，客户端专属代码与公共源码分开。原生类型、实现继承和 Mixin 可在对应端的功能包内使用。
4. **选用最简单的协作方式。** 有现成实例就直接调用，需按服务器管理共享实例就用 Service，提交后通知外部订阅者就发布 Event。每个受保护的操作由实际执行方统一核验。
5. **验证真实运行路径。** 高频逻辑使用直接方法或已绑定引用。先测量固定负载下的耗时与分配，再决定是否批处理。依赖升级时覆盖派生类型、注入点、物理端和存档重启。

## 实施路线与验收

| 批次 | 交付 | 通过条件 |
|---|---|---|
| 第一阶段 P0 | 26.1 工程、模块、服务、事件、LP、命令与玩家 | 在专服与配套客户端验证直接调用、服务绑定、事件订阅和授权拒绝 |
| 第一阶段 P1 | 配置、诊断、欢迎消息、契约汇总与分端装配 | 下节全部通过，正式清单不含测试模组，缺失硬前置或必需服务时在相应阶段失败 |
| 第二阶段 | Logica、物品组件、背包与原生接入 | 授权后可领取符文，满包、掉落与断线不重复发放 |
| 第三阶段 | 专精、统计与持久化 | 保存重启后状态正确，其他模块通过服务查询专精，通过事件获知升级 |
| 第四阶段 | 网络、界面、资源与原版钩子 | 验证专精展示和符文绑定，覆盖换物、重放、断线和满包解绑 |
| 第五阶段 | LogicB 原生机械、Logica 热力及按需接入的共用联动 | 按[机械动力验收表](#机械动力与-create-fly)分别验证原生入网与共享数据、事件 |

机械动力可提前用负载测试方块验证，不作为第一阶段的硬前置。LogicB 可以只依赖 Create-Fly 完成自有设备。某项玩法需要共享机械服务时，再把 LTSX Create 和对应服务列入该次发行的必需项。

## 第一阶段验收标准

### 环境与观测方法

准备运行 Minecraft `26.1`、Java 25 和真实 LP 的受控专用服务器，以及对应客户端，记录发行清单、版本、文件摘要和配置。正式组合含 ltsxcore、契约包、Assistant 与规定的第三方组件。测试组合增加 Probe，按场景加入测试方块和渲染器，另设故障测试清单。所有未获批准的手动拆包都不能作为正常发行模式。可用开发内置服务器补充验证，不替代专服联机测试。

准备两名在线玩家甲、乙与本机控制台。甲为操作人，乙为独立收件人。清理测试节点上的额外组继承与通配符，按用例单独授权。Probe 记录收到的事件 ID、来源与投递人数，不代发消息。每次操作前重置计数，区分命令回执与广播正文。

**广播通过判据**　两个有效会话在线时，一次成功请求应使甲乙各收到一条正文，服务返回投递数 2，Probe 观察到一次 `BroadcastSent`。失败请求不得产生广播正文或成功事件。授权表中的每个玩家用例均走 Assistant 直调与 Probe 转调两条路径。另用测试入口跳过命令预检直接调用服务，验证服务自身执行相同规则。

### 模块、生命周期与构建

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| M1 | 单独编译纯 Java API，编译可引用 MC 和实现类的功能包，检查分端与正式制品 | API 引入原生或实现类型时失败。功能包中已声明的引用正常编译。专服不加载客户端类，契约只有一份，正式包无测试模组 |
| M2 | 重复声明模块入口、冲突路径，或在注册服务后主动抛异常 | 定位来源与冲突项，启动失败。无半棵命令树、残留监听或可调用的部分服务 |
| M3 | 在同一测试进程依次建立和关闭两个服务器作用域，再实测专服停启 | 每个实例启动和停止各一次，新实例无旧服务、监听或会话，旧引用失效 |
| M4 | 用不含 LP 的配套客户端连接，再让发行标识不匹配，另测服务端增删未批准组件 | 匹配时正常联机，客户端不加载 LP 类型。标识错误不进入业务会话。服务端清单不符时部署或启动失败 |
| M5 | 用两个小型测试模组模拟 LogicD 继承 LogicC 的方块并调用其方法，不注册该方法为服务 | 两者同时安装时派生方块能注册和运行，方法返回正确结果，不依赖 Service 或 Event |
| M6 | 分别移除编译依赖、遗漏 `depends`、删除运行必需的提供方，另构造相互依赖 | 编译、发行检查或加载阶段分别定位问题。构建报告完整实现依赖环，避免等到玩家使用时才报错 |
| M7 | 让测试模块直接引用另一个模块的客户端渲染器，再把同一引用误放入公共入口 | 正确分端时客户端能渲染且专服可启动，错误引用在构建或专服验证时被发现 |

### 服务与事件

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| S1 | 在测试组合中用 `require` 绑定广播服务，分别从 Assistant 和 Probe 发起广播。另测按已声明依赖的具体管理器类注册 | 每种服务类型在本服只创建一个实例，命令调用不重复查表，`has` 为真，`providerOf` 与 `list` 均指向正确提供方。两条广播路径都符合通过判据 |
| S2 | 故障测试清单保留广播契约，省略提供方，Probe 在启动时用 `find` | 契约可以加载，`find` 返回空，转调提示服务缺失。正式清单不接受该组合 |
| S3 | 在测试中将缺失服务标记为必需并执行 `require`，再测缺失契约包 | 前者在绑定阶段报告调用方与契约并清理实例。后者在发行或加载检查阶段失败，不能混为可选服务 |
| S4 | 两个测试提供方注册相同契约，另测服务工厂提前查询其他服务 | 分别报告双方身份或阶段错误，不覆盖既有声明，不开放业务入口 |
| E1 | 玩家加入、退出、重连，验证开服与停服事件 | 每次实际变化各触发一次。加入可使用新会话，退出不能继续用旧会话 |
| E2 | 依次注册零个、一个和多个监听器，保留未订阅模块并令其中一个订阅者抛异常 | 仅当前实例的订阅者按序各接收一次。异常不阻断后续监听，不重发广播，不自动发网络包 |
| E3 | 模拟部分接收者离线，再模拟全部失效 | 部分成功只发布一次并报告实际人数。全部失败没有成功事件。已收到的玩家不重复收取 |

### 权限与调用路径

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| A1 | 在专服移除 LP、换为不支持的构建或模拟初始化失败 | 阻止部署或本次开服，报告具体原因，不启用 OP 后端。正确安装后可正常启动 |
| A2 | 只给甲 `ltsx.assistant.broadcast`，再改由其所在组授予同一节点 | 两种授权均为 `ALLOW`，直调和转调均成功，无需给 Probe、Logica 或甲增加转调节点 |
| A3 | 分别配置有效拒绝、未定义、只授予假设的 `ltsx.logica.broadcast` | 有效拒绝返回 `DENY`，其余为 `UNDEFINED`。两条路径均拒绝，即使甲是 OP 也没有 ltsxcore 额外放行 |
| A4 | 用替身模拟预检允许、发送前已撤权。另在真实 LP 撤权生效后重试，再恢复授权 | 服务复核拒绝。恢复有效授权后无需重启即可成功。旧命令树或服务引用不能保留旧授权 |
| A5 | 设置只在特定上下文生效的组授权，切换至不匹配的上下文 | 结果跟随当前 LP 有效上下文变化，两条路径保持一致 |
| A6 | 运行期模拟用户数据未就绪、查询失败或后端失效 | `UNAVAILABLE` 且 `has` 为假。无阻塞等待，无广播，正常公开状态命令仍可用 |
| A7 | 乙有权而甲无权。尝试传入乙的 UUID、伪造来源、丢失上下文或沿用重连前的上下文 | 无法替换发起者。伪造或过期上下文在授权前被拒绝。实际玩家无权限时不可借其他模块身份执行 |
| A8 | 用本机控制台、命令方块、RCON 与未知来源尝试广播 | 全部拒绝。只有声明允许本机控制台的命令可由其执行 |

### 命令、游戏对象与运维

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| C1 | 在专用服务器分别用在线玩家与本机控制台查询 `status` | 正确显示模块状态和实时人数，反馈只给发起者，不依赖管理权限 |
| C2 | 用本机控制台、有检查权限和无权限的玩家分别查询 `modules` 与 `services` | 前两者看到准确身份、状态和提供方。无权限者看不到受限帮助，直接执行也失败 |
| C3 | 重建命令树、检查补全，再提交空白广播和有效文本 | 每个路径仅一份，补全与权限一致。空白输入无副作用，有效输入保留空格且仅发送一次 |
| G1 | 按 UUID 查询在线、离线玩家，读取列表、名称与位置后移动玩家 | 在线结果正确，离线为空，列表不可修改，旧位置快照不随移动变化 |
| G2 | 保存旧玩家引用，退出后以同一 UUID 重连 | 旧引用报告离线，无法发送或读取当前位置，新引用只指向新会话 |
| F1 | 首次启动、修改欢迎文本后重启、关闭欢迎功能再重连 | 自动生成默认配置，修改持久化，开启时每次加入一条欢迎消息，关闭时零条 |
| F2 | 两个模块使用同名配置文件，分别测试损坏配置与写入失败 | 不跨模块覆盖，原始文件保留。损坏时欢迎功能停用，广播权限不变 |
| F3 | 触发权限拒绝、服务冲突、监听失败与配置错误，检查日志与命令回执 | 有足够的模块、节点或操作信息定位原因，无凭据、消息正文或面向普通玩家的堆栈 |

**通过条件**　每项记录环境、输入、预期、实测、结论和证据。可用纯 Java 替身复现异常，真实权限、加载、命令、分端和跨世界行为必须在目标游戏环境验证。缺少证据的项目标为未验证。以上均为待实施的验收标准。

## 机械动力与 Create-Fly

### 机器由所属模块直接实现

**采用方案 A。** LogicB 可以直接继承 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly) 的动力方块和方块实体，拥有自己的注册 ID、加工逻辑、结构、模型、渲染器和 Mixin。`ltsxcore` 不依赖 Create-Fly。LTSX Create（拟用 ID `ltsxcreate`）只承担确实需要复用的部分，开发设备无需先实现通用机器框架。

| 需求 | 实际依赖与所有者 |
|---|---|
| 粉碎机接入转轴、消耗应力、参与过载 | LogicB 直接依赖 `create`，由自己的原生方块实体加入上游网络 |
| LogicD 复用 LogicC 的机械基类 | LogicD 声明 LogicC 为前置。若还直接使用上游类型，也显式声明 `create` |
| 单台设备内部读转速、判断能否工作 | 机器所属模块直接调用原生对象，无需每 tick 请求 `MechanicalService` |
| 多个模块读取同一网络状态，或需要上游加工通知 | 提取到 LTSX Create，复用 `MechanicalService` 或类型化事件。使用这些共用能力的发行组合再装配相应提供方 |
| 动力传播、转速更新、应力汇总和网络过载 | Create-Fly 维护原生动力网络。LTSX 不复制动力模拟 |

### 目标构建

| 核对对象 | 源码证据 | 采用规则 |
|---|---|---|
| 默认目标 `26.1` | [`0c30ffe` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/gradle.properties) 指定 `minecraft_version = 26.1`，[构建脚本](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/build.gradle) 使用 Java 25 | 优先验证该提交或维护者提供的同目标构建，记录提交、版本、制品摘要和实际测试组合 |
| 同分支后续修订 | [`797422d` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/797422db248e873af58e860dbbfd8e05d4d35ab9/gradle.properties) 指定 `26.1.2` | 仅用于说明分支会移动。不能按分支名或下载页的最新文件自动选择构建 |
| 加载身份 | [模组元数据](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/resources/fabric.mod.json) 中 ID 为 `create`，入口的 Java 包名为 `com.zurrtum.create`，Minecraft 范围为 `>=26.1- <26.2-` | 元数据允许的范围不能证明所有补丁都通过联机测试。清单同时核对来源、精确构建和文件摘要 |

以下源码核对基于 [Create-Fly `0c30ffe`](https://github.com/ZurrTum/Create-Fly/commit/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e)。目前仅核对源码，尚未编译、启动或联机验证。若候选制品在 `26.1` 不通过，保留 NEXT 的默认版本，先协调同目标修订，再重新验收。

### LogicB 如何开发原生机器

1. **声明依赖。** LogicB 在 Gradle 引用锁定的 Create-Fly 构建，在 `fabric.mod.json` 的 `depends` 声明 `create`，两端发行清单装配对应制品。LTSX Create 若启用也自行声明同一项依赖。只使用机械服务接口的模块编译时仅需其纯 Java 契约，运行时按声明绑定服务。
2. **注册内容。** 使用本模块命名空间，例如 `logicb:crusher`。需要上游的早期注册回调时由 LogicB 直接声明 `create_plugin`。[CreateRegisterPlugin](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/registry/CreateRegisterPlugin.java) 提供方块、流体、数据加载器与实体属性回调。方块物品、方块实体类型、配方及客户端渲染器各自按适用的原生阶段注册，不能等到 `onStart` 再注册游戏内容。
3. **定义接轴面。** 在 `content/crusher/` 选择合适的动力方块基类，根据 `IRotate` 的约定实现 `getRotationAxis()` 与 `hasShaftTowards()`。例如水平贯通轴只接受轴线两端，单面输入只接受指定朝向。参考 [MechanicalPressBlock](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/press/MechanicalPressBlock.java#L52-L60)。
4. **实际入网。** 消耗动力的方块实体继承 `KineticBlockEntity`，绑定正确的方块实体类型，保留父类更新与拆除逻辑。[RotationPropagator](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L49-L86) 校验两端的轴向连接，[邻居筛选](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L428-L442) 还检查旋转方块和动力方块实体。仅读取旁边转轴的速度不会把本机加入网络。
5. **消耗应力并加工。** 通过上游的基础应力注册或设备的 `calculateStressApplied()` 定义基础负载，避免重复计入。[KineticNetwork](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L165-L175) 按理论转速绝对值计算负载。服务端根据实际转速、最低工作要求和输入输出条件推进加工。停转或过载时不得继续消耗原料。
6. **按机器类型扩展。** 动力源可继承 [GeneratingKineticBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/GeneratingKineticBlockEntity.java)，定义生成转速、容量和变化时的网络更新。特殊齿轮箱或多轴传动按对应原生机制实现。模型、材质、动画和界面归设备所属模块，渲染代码放入客户端源码集。

**多方块必须单独验证。** 继承基类只能复用实现。部分结构在 [ConnectivityHandler.partAt](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/connectivity/ConnectivityHandler.java#L409-L419) 中比较 `BlockEntityType` 身份，[ItemVaultBlock.isVault](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/logistics/vault/ItemVaultBlock.java#L119-L121) 还比较具体注册方块。先确定目标是同种自组还是允许与上游方块混组，再验证控制器选择、合并、拆分和存档恢复。需要混组而上游检查过严时，优先与维护者约定扩展点，必要时由负责该联动的模块维护精确注入。

**附属模组实现参考。** Crafts & Additions 的 [轧机方块](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlock.java#L118-L128) 定义接轴面，[轧机实体](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlockEntity.java#L37-L82) 在原生更新中推进加工。New Age 的 [电动机实体](https://github.com/FmStudios-MC/create-new-age-fly/blob/e480fcbf4dc5813ac92171f567b1385973e2af26/src/main/java/org/antarcticgardens/cna/content/motor/MotorBlockEntity.java#L117-L145) 提供动力源示例。两个附属模组的参考修订均面向 `26.1.2`，只借鉴做法，仍按 `26.1` 验证本项目。

### LTSX Create 的共用能力

只有多个玩法需要统一读数、共用加工事件或维护同一修复时才提取该能力。LTSX Create 在自己的 `api/` 中定义查询接口和事件类型，通过 `ltsx:module` 声明服务工厂，在上游加工提交后发布事件。LogicB 只接入原生动力网络时，无需安装 LTSX Create，也无需预先定义 `MachineDefinition`、通用机器注册器或动态设备工厂。

- **读取。** 在服务器线程确认区块已加载并校验目标类型，使用原生方法读取，向公共 API 返回不可变快照。只读请求不得加载区块、修改网络或长期保存方块实体引用。
- **数据缺口。** 优先与维护者约定只读 Getter、快照或提交回调。共用钩子由 LTSX Create 维护，专属钩子由机器所属模块维护。禁止反射猜字段名、解析提示文本或用存档标签充当实时接口。
- **事件归属。** LogicB 在自有设备完成加工提交时发布事实。LTSX Create 只为选定的上游加工路径补充通知。同一加工动作指定一个发布方，避免双重计数。共享事件类型可以由契约包提供，不要求每台机器经过共用服务。

### 可直接读取的数据与缺口

| 数据 | 已核对的入口 | 约束 |
|---|---|---|
| 实际与理论转速 | [KineticBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L335-L352) 的 `getSpeed()`、`getTheoreticalSpeed()` | 保留转速正负号。过载或世界冻结时实际值可能为零，不能通过零转速推断断网或过载 |
| 连接和过载 | [`hasNetwork()`](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L390-L396)、[`isOverStressed()`](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L439-L441) | 分别读取标志。`hasNetwork` 只表示有网络标识，不保证网络数据已经就绪 |
| 方块基础应力 | [BlockStressValues](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/stress/BlockStressValues.java#L9-L31) 的 `getImpact`、`getCapacity` | 对应 1 RPM 下的基础值，按方块配置键查询。不能替代整网读数。缺少配置时方法也可能返回零 |
| 应力表所在网络 | [StressGaugeBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/gauge/StressGaugeBlockEntity.java#L77-L83) 的 `getNetworkStress()`、`getNetworkCapacity()` | 首版只读应力表上最近同步的整网负载和容量。读数来自该表所连网络，不能套用到任意机器 |
| 任意机器所在网络 | [普通动力方块的网络同步](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L185-L215) 保存容量、负载和规模，[KineticNetwork](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L103-L179) 维护网络汇总 | 如业务必须从任意位置读取，先向上游补充只读网络快照。未提供时报告不支持，不自行重算 |

**避免查询产生副作用。** [TorquePropagator](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/TorquePropagator.java#L26-L41) 的 `getOrCreateNetworkFor` 可能创建网络。[KineticNetwork 的计算方法](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L139-L163) 会遍历并移除失效成员，动力方块上的应力计算也会更新缓存。监控查询不能调用这些方法。仅汇总已加载成员还会漏掉上游保留的未加载部分。

### 可复用的机械契约

| 拟议契约 | 返回或发布的内容 | 第一个用途 |
|---|---|---|
| `queryKinetics(world, pos)` | `KineticSnapshot`，含位置、采样 tick、实际及理论 RPM、连接和过载状态 | Logica 选取运行中的设备，独立决定产热公式 |
| `queryNetwork(world, pos)` | `NetworkSnapshot`，含采样位置、tick、负载与容量（SU）。首版支持应力表，规模有可靠接口后再加 | Assistant 展示负载，容量为零时不计算百分比 |
| `sampleBatch(world, positions)` | 对请求位置返回对应的结果，同一 tick 内仅复用同一网络的汇总值，保留每台设备独立的转速 | 热力计算按活动区段采样，避免每 tick 全世界扫描 |
| `MechanicalProcessingCompleted` | 加工成功后的事件 ID、维度、机器位置、类型、实际处理量与可确认的配方信息 | Logica 依据自己的归属和奖励规则记录专精进度 |

查询分别返回成功、区块未加载、非动力方块、未接网、数据未就绪或不支持。设备未接网时，仍可返回标有断开状态的单个设备转速快照。网络查询没有有效读数时不得用零伪装成功。缓存限定在当前服务器、维度和采样时段内，区块卸载或网络变化后作废。

**先验证磨粉机。** [MillstoneBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/millstone/MillstoneBlockEntity.java#L58-L153) 的计时器归零后会尝试加工，`process()` 内找不到配方时可以提前返回。因此只在服务端确认投入已扣除、产出处理已提交后发布一次。不要把计时器归零、方法入口或所有返回点当成成功。优先由上游增加提交回调，暂缺时由 LTSX Create 限定成功分支。

**再验证压机。** [MechanicalPressBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/press/MechanicalPressBlockEntity.java#L81-L196) 涉及工作盆、世界物品与传送带等路径。分别确认模拟与实际提交，避免一次加工产生多次奖励。无人操作的机器不推断最近玩家为所有者。没有可靠归属时只记录机器生产，不给玩家发经验。

### 机械动力验收表

K1、K2、K6、K7 验证直接接入。其余用例在相应的共用联动或多方块玩法加入发行时执行。所有用例以默认 `26.1` 的实际构建为准。

| 编号 | 验证场景 | 通过条件 |
|---|---|---|
| K1 | 测试发行只加入 LogicB 与 Create-Fly 的原生机械路径，不装 LTSX Create。另测移除 `create` | 前者能在客户端和专服注册、连接、放置设备并运行，后者因硬前置缺失在部署或加载期失败 |
| K2 | 放置水平贯通的负载测试方块，分别从轴端和侧面接入转轴，正转、反转、断轴、冻结 | 只有允许的面接轴并向另一端传动。实际与理论转速、方向、连接和过载状态与上游一致 |
| K3 | 同一网络增减负载，在应力表与普通机器上查询 | 应力表读数与上游一致。普通机器缺接口时返回不支持。查询不创建或重算网络 |
| K4 | 批量查询跨区块设备，卸载区块后再加载或拆分网络 | 不触发区块加载，无跨维度和过期数据。记录相同输入下每 tick 采样耗时、调用次数和内存分配 |
| K5 | 磨粉机无配方、停转、输出堵塞、成功加工，压机模拟和实际提交 | 无提交则零次，成功一次只发一次事件。无归属不发玩家奖励 |
| K6 | 启用应力计算，设置测试块基础负载 4 SU/RPM，在容量充足的网络以 64 RPM 运行，再增加负载使其过载 | 单块使整网负载增加 256 SU。过载后停机且不扣料，拆除超额负载后恢复，拆除测试块后对应负载消失 |
| K7 | 检查护目镜信息与旋转渲染，卸载区块、重连并重启世界 | 客户端显示与服务端一致。重新加载后设备只计入网络一次，存档与加工进度正确，专服不加载渲染器 |
| K8 | 分别测试自组和混组，替换控制器、拆分、重组并重启 | 仅接受设计允许的组合，实体类型、容量与归属正确，无重复内容或数据丢失 |
| K9 | 加入 LTSX Create，验证通用查询、加工事件及消费方的必需绑定 | 不重复注册或接管 LogicB 机器，同一动作只通知一次。缺少必需服务时报告调用方和类型，不能静默切回不完整组合 |

## 第三方模组集成

模块可以直接依赖选定的第三方模组，使用其公开 API、可访问的内部类、原生注册入口或扩展基类。只需要配方、标签或方块状态时可直接用数据定义。接入只服务于一项玩法时，由该玩法模块自行维护。多个模块需要完全相同的查询、通知或修复时，再集中维护这部分代码。

| 需求 | 负责方 | 接入规则 |
|---|---|---|
| 玩家授权 | `ltsxcore` | 统一接入 LuckPerms。业务使用 `LtsxPerm`，不另接权限后端，不增加 OP 回退 |
| 接入转轴与动力网络 | LogicB 等机器所属模块 | 直接依赖 Create-Fly，具体步骤见[机械动力接入方案](#机械动力与-create-fly) |
| 多模块共用的机械查询和上游加工事件 | LTSX Create | 需要时实现对应服务和事件，专属机器不必经它注册 |
| 皮肤、界面与音乐 | Assistant | 可直接依赖选定并验证的 CustomSkinLoader 等客户端模组，客户端专属类型不得进入专服加载路径 |
| 季节与热力 | Logica | 由 `heat/` 直接读取已声明的季节模组状态，换算和采样规则归 Logica |

**由使用方负责升级验证。** 发行清单记录精确构建、来源、制品摘要、模组 ID、使用端、维护者和必需前置。使用上游内部类的模块列出关键类、方法和注入点，升级时一起编译并回归。账号凭据不进入公共契约、事件或日志。

## 原版机制与 Mixin

负责玩法的模块可以直接修改 Minecraft 或已声明依赖的行为。先检查原生扩展点、Fabric 回调和上游 API 能否满足要求。需要精确修改目标方法时，在所属模块的 `mixin/` 中实现。注入可直接调用功能包里的游戏逻辑，回调参数和局部变量不进入公共契约。

| 行为 | 注入归属 | 验证要求 |
|---|---|---|
| 多个模块共同需要的基础原版钩子 | `ltsxcore` | 统一触发时机，确认哪些输入允许修改，已完成的事实可发布为 Event |
| 热力区段采样或熔炉步骤 | Logica | 可直接调用 `heat/`，检查线程和区块状态 |
| 音乐接管、界面与客户端资源 | Assistant 客户端 | 只在物理客户端加载，成功接管后才取消原版行为 |
| 自有机器的多方块识别 | LogicB | 仅在原生扩展不足时调整目标判定，验证自组、混组和不相关的上游设备 |
| 多个模块共用的上游加工提交通知 | LTSX Create | 核对指定修订、逻辑端和成功分支。一次提交只发一次事件 |

同一行为的接管、取消或替换由一个模块负责。其他模块需要事后通知时订阅事件，需要同步返回值时直接调用方法或服务。构建和联机回归覆盖固定发行组合内的注入冲突。必要注入失效时停止发布并报告目标。停服时只清理本服回调和实例资源，不尝试卸载字节码。

## 游戏数据与执行规则

按用例扩展 `ItemSpec`、背包、世界与存储操作。ltsxcore 负责复用的原版资源操作与线程规则，模块拥有自定义属性、专精、热力、技能资源及其原生实现。高频路径可以直接处理游戏对象。

### 线程与存储

- 游戏状态由所属逻辑服务器线程修改，渲染和音频操作由客户端负责。后台任务只接收不可变输入，写回之前复核服务器、会话、区块代次和状态版本。
- 任务按模块记录队列长度、运行时间和取消情况，设置容量和每 tick 预算。服务端停止后不允许此前的任务指向下一次开服实例。
- 玩家、维度和全局数据分别定义作用域，按模块命名空间隔离。业务模块定义数据含义，ltsxcore 实现持久化、快照、受控提交和失败报告。物品、组件、消息和配置格式从 NEXT 首次登记开始管理。
- 新世界保存后须能由同一发行构建重新读取。加载失败时保留原始文件并报告原因，禁止用空状态静默覆盖。配置或数据包重载应先校验完整候选快照，再统一替换。

### 发放和绑定符文

**发放。** `/ltsx logica rune` 是建议的管理员测试命令，要求有效玩家身份和 `ltsx.logica.rune.give` 权限。Logica 根据已加载定义创建带唯一实例 UUID 的符文，ltsxcore 复核会话并执行发放。满包只由背包服务按策略掉落未放入部分，调用者不重复掉落。

**绑定。** 选中槽位后，背包里的物品可能已经被替换，客户端必须标识自己选中的具体实例。

1. 服务端下发可绑定的物品实例 UUID、背包槽位、专精状态版本和定义版本。客户端提交选中时的实例 ID、槽位、版本和请求 ID。
2. ltsxcore 由连接确定发起者，按会话和请求 ID 去重。同一请求 ID 携带不同内容时拒绝。
3. 所属线程重新读取实物和专精状态。ltsxcore 验证物品、数量和实例身份，Logica 核对等级、系列、冲突和目标槽位。原槽位已换成同类型的另一枚符文也必须拒绝。
4. 预先准备数据与背包的变更，提交前复核版本并防止重入。成组提交失败时恢复原状态，成功后才同步和发布事件。通知失败只能补发结果。
5. 解绑必须返还同一实例。无空位则保留绑定。运行时成组提交与磁盘中断恢复分别测试。

### 热力与世界操作

Logica 在 `heat/` 中批量采集活动区段、邻接边界和方块状态，计算热量传递、相变与点燃。需要机器数据时，若已直接依赖 Create-Fly，可直接读取设备状态。多个玩法需要相同的批量采样时，可复用已绑定的 `MechanicalService`。两种路径均不得强制加载相邻区块。提交时复核区块代次和预期状态，拒绝写入已卸载、重载或被其他操作修改的目标。

先用固定输入验证同步执行的确定性和跨区块传播结果，再分别测量快照采集、计算、提交和内存分配。确认同步计算成为瓶颈后，再评估后台计算。

### 后续跨模块协作

商店只依赖经济服务契约。经济模块注册服务工厂，ltsxcore 为商店绑定本服的经济服务实例。调用时直接执行契约方法，无需序列化本地请求。经济服务负责核对金额、余额、操作 ID 和记账结果。拒绝、余额不足、服务不可用分别返回明确结果。

**跨模块写入要明确失败归属。** 购买涉及扣款和发货时，由商店保存操作 ID 和进度，向经济服务请求预留，在确认发货后结算。确认未发货时释放预留，结果未知时先按操作 ID 对账再重试。对不可重复的发货记录最终凭据。普通事件通知不能替代交易确认，ltsxcore 不承诺任意两个服务天然具有原子性。

Logica 成功保存专精升级后发布只读 `MasteryLevelUpEvent`，携带事件 ID、玩家标识、专精 ID、旧等级、新等级和状态版本。Assistant 可根据真实升级记录生成固定模板公告。奖励接收方按事件 ID 去重，需要可靠补发的业务自行持久化待处理记录。

## 网络与分端

第一阶段仅核对固定发行标识与必要连接条件。后续按实际业务增加消息。模块定义消息语义，可直接使用 Fabric 网络 API。跨模块复用的编解码、方向校验、路由与调度由 ltsxcore 提供。模块间直接调用、Service 和 Event 都不会自动跨越客户端与服务器边界。

- **注册。** 按 [Fabric 26.1 PayloadTypeRegistry](https://maven.fabricmc.net/docs/fabric-api-0.144.0%2B26.1/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) 区分配置和游戏阶段，以及发往服务端和客户端的方向。通信双方使用同一发行组合的必需消息定义，专用服务器不加载客户端处理器。
- **授权。** 服务器根据真实连接确定玩家，核验会话、大小、频率、当前状态与业务权限。客户端传来的身份、权限布尔值或物品描述不充当授权凭据。
- **一致性。** 发行标识或必要协议不符，在进入业务会话前拒绝并记录差异。不提供跨版本协商或旧消息转换。
- **性能。** 首先测量直发时的流量、延迟与处理成本。确需批量或分片时限制累计大小、数量和超时，按会话隔离。断线清理并拒绝过期消息。
