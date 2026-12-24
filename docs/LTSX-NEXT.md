# LTSX NEXT 总体方案

**封闭生态 · 开发线 `26.1.x` · 默认 Minecraft Java 版 `26.1` · Fabric · Java 25 · 分支 `next`**

LTSX NEXT 只服务于 LTSX 自主管理的专用服务器和配套客户端。团队统一维护业务模块、运行环境、第三方构建及发行清单，整套产品一起编译、验证和部署。当前已完成 [P0 步骤 1–8](LTSXCORE-P0.md#开发顺序)，详见[玩家权限验证](LTSXCORE-P0.md#权限验证记录)、[原生命令验证](LTSXCORE-P0.md#原生命令验证记录)和[广播与事件验证](LTSXCORE-P0.md#广播与事件验证记录)。清理后的正式组合已通过零业务模块联机及重启验证，见[32 项验收记录](LTSXCORE-P0-ACCEPTANCE.md)。

**开发原则。** 每个模块都是完整的 Fabric 模组，按玩法组织代码，公开 API 与实现随同一个 JAR 交付。模块直接使用 Minecraft、Fabric 和已声明依赖的实现，自行管理业务对象。共享实例登记到 Service Registry，完成通知使用 Fabric Event。`ltsxcore` 通过 Management 汇总本服状态与指标，为命令、游戏内开发人员 GUI 和外部监控提供同一份数据。

| 决策 | 位置 |
|---|---|
| 在哪里运行，升级到哪个版本 | [封闭生态与版本基线](#封闭生态与版本基线) · [Fabric 平台与工程结构](#fabric-平台与工程结构) |
| 谁定义接口，谁能操作游戏 | [ltsxcore 与模块职责](#ltsxcore-与模块职责) · [模块开发规范](#模块开发规范) · [原版机制与 Mixin](#原版机制与-mixin) |
| 如何声明依赖、选择调用方式 | [模块 API 的管理与调用](#模块-api-的管理与调用) · [模块发现与生命周期](#模块发现与生命周期) · [直接调用、Service Registry 与 Fabric Event](#模块间通信) |
| 如何统一查看模块与资源 | [Management 统一管理](#management-统一管理) · [公共基础设施的管理](#公共基础设施的管理) · [Grafana 与游戏内开发人员 GUI](#grafana-与游戏内开发人员-gui) |
| 第一个版本如何开发和验收 | [第一阶段 API 清单](#第一阶段-api-清单) · [权限与广播](#权限与广播) · [命令与基础服务](#命令与基础服务) · [原版存档与数据库的选择](#storage-与-database-的分工) · [Database API 与共享 SQLite](#database-api-与共享-sqlite) · [实施路线与验收](#实施路线与验收) · [第一阶段验收标准](#第一阶段验收标准) |
| 如何扩展业务 | [机械动力与 Create-Fly](#机械动力与-create-fly) · [第三方模组集成](#第三方模组集成) · [游戏数据与执行规则](#游戏数据与执行规则) · [网络与分端](#网络与分端) |
| 何时引入多线程，如何安全写回 | [多线程工作流程与 Scheduler](#多线程工作流程与-scheduler) |

## 封闭生态与版本基线

| 范围 | 决策 | 执行规则 |
|---|---|---|
| 开发与验收 | `26.1.x` 为开发线，当前精确目标是 **`26.1`** | 默认开发环境、依赖解析、持续集成、专服与联机测试使用 `26.1`。不使用浮动版本，不自动升级补丁 |
| 正式运行 | 只在 LTSX 管理的专用服务器启用正式业务 | 发行清单固定服务器与配套客户端的各自内容。正式客户端不自行开启本地玩法，未完成发行校验的连接不能进入业务会话 |
| 内部开发 | 本地专服、测试客户端和 Probe 测试模组 | 单人内置服务器仅供明确启用的开发测试，遵守相同权限规则，不作为发行模式 |
| 依赖范围 | 每次发布只认一套游戏、加载器、API、模组与配置 | 清单之外的模组、版本不符、必需服务缺失或必要注入失败时，阻止该组合上线并指出原因。只验证团队选定的组合 |
| 接口演进 | 允许破坏性变更，提供方与消费方同步修改 | 不保留旧接口别名、双协议或跨加载器分支。新项目从新世界开始，正式数据升级须先备份并验证恢复 |

**封闭范围。** 正式服务端文件和部署配置只分发到团队管理的主机。部署端核对发行清单与实际文件，ltsxcore 核对运行中的模块和服务，客户端连接时核对发行标识和协议摘要。固定版本和握手只能校验组合是否符合要求，无法单独防止他人复制并运行服务端。若未来要求在复制后也拒绝运行，需另行设计受控的服务器身份验证。本方案不假定已有该能力。

**补丁升级。** 切换到其他 `26.1.x` 补丁时，新建候选清单，在同一变更中更新构建工具、第三方模组、Mixin 目标和双方协议。通过专服启动、客户端连接、权限与玩法回归后整体切换。回退时使用配套的完整发行物与数据备份。

## ltsxcore 与模块职责

`ltsxcore` 提供基础开发库与运行时管理。模块拥有自己的游戏内容、业务规则和原生接入，可以独立注册方块、物品、配方、事件、渲染器和 Mixin。是否能脱离其他模组单独运行，由实际的依赖关系决定。

| 所有者 | 负责 | 具体边界 |
|---|---|---|
| `ltsxcore` | 模块与生命周期、Service Registry、Management、权限、命令、配置、数据库、聊天、网络、原版存档和饰品。P1 计划增加世界生成框架和维度管理 | 识别模块、协调启停、核验操作来源、接入 LuckPerms，统一资源归属和指标。Scheduler 后续单独接入 |
| [Hwei](HWEI-DESIGN.md)（规划） | LTSX 通用客户端表现框架，提供 GUI、HUD、二维绘制、模型、动画、材质和独立视口 | 同仓独立客户端工程，优先随 LTSX 集成交付。Core 保留饰品注册、可见性、挂点与基础显示，客户端适配层接入高级表现。Hwei 不依赖 Core 或 Trinkets，不计入 P1 的 13 组 Core API |
| Assistant | 广播、聊天业务、外观、音乐、界面 | 负责广播授权、实际投递与计数，通过 Fabric Event 发送 `BroadcastSent` 通知，通过 Core 聊天组件提供业务卡片 |
| Logica | 热力、专精、符文 | 可直接访问区块、物品和玩家，维护专精服务、机器产热和奖励归属规则 |
| LogicB | 自有机械设备和多方块结构 | 直接依赖 Create-Fly，自己注册机器、方块实体、配方和渲染器，按需使用 Logica 的专精服务 |
| LogicC 与 LogicD | 自研内容之间的扩展 | LogicC 提供基础机器，LogicD 可继承、组合或调用其可访问实现，维护派生机器与独立注册项 |
| LTSX Create | 跨模块复用的机械查询、上游加工通知和共用修复 | 只在这些需求出现时引入。其他模块接入转轴、开发设备或访问上游类无需经过它 |
| Distribution | 统一构建、分端装配及验证 | 收集各模组的完整 JAR，生成发行清单，检查缺失依赖、重复类型和模块依赖环 |

**模块管理自己的业务，核心统一管理资源归属。** 以热力为例，Logica 决定如何创建与释放 `HeatManager`、如何分区及计算温度。它可以将共享实例登记为 `HeatService`，独立上报活动区域数。核心能在同一模块详情中展示服务绑定关系、热力指标和任务积压，无需接管区块对象或代理每次方法调用。

**服务的管理视图统一归入 Management，实例绑定保留独立入口。** 模块开发者通过 `runtime.services()` 登记和绑定本服对象。运维人员通过 Management 查询服务清单、提供方和已绑定模块。服务只登记一次，管理快照只保留描述信息。没有共享服务的模块也能上报指标，服务的启动和调用无需等待管理快照。

## Fabric 平台与工程结构

### 运行环境

- **本机开发。** 根工程通过 `./gradlew runServer` 和 `./gradlew runClient` 启动全部模组，分别使用 `run/server/` 和 `run/client/`。开发存档和配置与 `distribution/build/` 下的发行产物分开保存。
- **P0 交付边界。** 核心可在零业务模块下独立运行。Assistant、Probe、Logica、LogicB 等名称表示示例角色或未来业务。为验证核心而写的提供方、调用方和故障代码只在隔离工程中使用，不提前建立业务工程。P0 最终仓库和制品均不保留测试代码。
- **游戏和工具链。** 目标为 Minecraft `26.1`、JDK 25、Gradle、Fabric Loader、Fabric API 和面向未混淆游戏的 `net.fabricmc.fabric-loom`。按 [Fabric 的 26.1 说明](https://fabricmc.net/2026/03/14/261.html) 使用官方名称。工程验证后固定 Gradle Wrapper、Loom、Loader 和 Fabric API 的精确版本，不把第三方项目的快照插件版本直接当成发行锁定值。
- **权限。** 专服固定使用 [LuckPerms 5.5.85](https://modrinth.com/plugin/luckperms/version/DzQPkkXY)，单独装配 `fabric-permission-api-v1`。远程客户端不安装这两项。所有面向玩家的 LTSX 命令都通过核心的 `ModulePermissions` 查询 LuckPerms（LP），只有明确允许才可执行。非玩家使用命令声明的控制台策略或 Minecraft 原生最低等级。
- **机械动力。** 唯一目标为 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly/tree/26.1)。纳入正式发行后固定提交和两端制品，不为其他移植版、加载器或未知模组维护兼容代码。首阶段 ltsxcore 可独立验收。

### 按功能组织源码

Java 根包和 Gradle `group` 统一使用服务器域名 `link.botwmcs`。核心包名为 `link.botwmcs.ltsxcore`，业务模块包名为 `link.botwmcs.<modId>`，例如 `link.botwmcs.logica`。Fabric 模组 ID、权限节点和命令命名空间保持不变。

取消 `mod/` 和 `minecraft/` 的强制分层。原生方块、方块实体和加工规则可以放在同一功能包内。纯算法需要独立测试时再提取。以下目录是示例，只创建实际使用的部分。

```text
ltsxcore/
  src/main/java/link/botwmcs/ltsxcore/
    api/                         核心公共接口，可使用 MC 与 Fabric 类型
    module/  service/            生命周期与本服 Service Registry
    management/                  模块目录、指标、状态快照和查询授权
    config/                      分模块配置
    permission/  command/        LuckPerms 与命令接入
    mixin/                       共用原版注入
  src/client/java/link/botwmcs/ltsxcore/client/
    api/chat/                    聊天消息、卡片、交互、补全注册与图标绘制
    gui/  mixin/                 聊天组件、消息布局、交互和客户端注入
modules/
  logica/
    src/main/java/link/botwmcs/logica/
      Logica.java
      api/                       专精、热力接口及 Fabric 事件回调类型
      heat/                      区块采样、传播计算、世界写回
      mastery/                   专精管理器、进度和升级事件的发布
      rune/                      符文物品、组件和绑定规则
      registry/  mixin/  util/
    src/main/resources/          模组元数据、公共资源和数据包
    src/client/java/link/botwmcs/logica/client/
      LogicaClient.java
      api/                       仅供客户端调用的公开类型，按需创建
      screen/  renderer/  mixin/
  logicb/
    src/main/java/link/botwmcs/logicb/
      content/crusher/           方块、方块实体、加工配方与菜单
      content/turbine/           涡轮与多方块控制器
      registry/  mixin/
    src/client/java/link/botwmcs/logicb/client/
      renderer/  screen/  mixin/
  assistant/
  ltsx-create/                   有共用联动需求时加入
templates/module/                Gradle 新建业务模组的模板
distribution/                    发行清单、分端装配与依赖校验
```

核心工程名、目录名和 Fabric 模组 ID 统一为 `ltsxcore`，发行文件名为 `ltsxcore.jar`。所有模块采用相同的功能包组织原则，`util/` 仅存放确实被多个功能复用的工具。

| 源码位置 | 可以使用 | 需要检查 |
|---|---|---|
| `api/` | JDK、MC、Fabric、已声明依赖的其他模组 API 和可访问的实现类型 | 公开类型在目标端可解析，标明调用线程、对象有效期和修改权限。无公开类型时可省略 |
| 公共功能包 | MC、Fabric、模块自身代码、已声明的其他模块 API 或实现、第三方模组 | 可直接处理原生数据与玩法。不得在公共类的签名、初始化或注入中加载客户端专属类型 |
| `mixin/` | 目标游戏或已声明依赖中的原生类 | 所属模块维护目标与注入点。公共和客户端配置分开，限定物理端 |
| `src/client/` | 界面、模型、渲染、音频、客户端 Mixin，以及已声明的客户端实现 | 客户端专用接口放在 `client/api/`，专服加载路径不得引用这些类 |

### 如何选择公开类型

**核心和业务模块的 API 都可以直接使用原生类型。** 只在需要表达额外业务含义或保存独立状态时定义新类型。

| 场景 | 推荐签名或数据 | 使用约定 |
|---|---|---|
| Logica 查询热力 | `HeatResult queryTemperature(ServerLevel level, BlockPos pos)` | 在所属服务器线程读取，区分正常读数、区块未加载和数据未就绪。读数为零是有效结果，查询不得触发加载 |
| Logica 修改热量 | `addHeat(ServerLevel level, BlockPos pos, double amount)` | 写入前验证世界、区块和输入值，失败时不修改状态。只有 Logica 定义热量单位和玩法规则 |
| 在线专精与离线记录 | 在线操作接收 `ServerPlayer`，持久化按 UUID 索引 | 玩家对象仅供本次操作使用，稳定标识不能代替授权凭据 |
| 原生物品与机械设备 | `ItemStack`、`BlockState`，必要时可用 `KineticBlockEntity` | 明确是否允许原地修改。只需读数时返回快照，避免把持有方块实体的责任转给调用者 |
| 纯计算、配置及跨线程任务 | 值对象、基本类型、不可变快照 | 按实际需要选择纯 Java 类型。后台不访问实时世界、玩家或背包 |

同步调用可直接传游戏对象。需要保留位置时，保存维度标识和不可变的 `BlockPos`，不能保留调用方反复移动的可变坐标。时间跨度超过一次回调时，要重新确认服务器、连接和区块状态。网络与存档按各自的数据格式传递稳定值。

### 每个模组交付自己的 API

`api/` 存放推荐给其他模块使用的接口、值对象、事件和权限节点常量。这些类型与所属模组一起编译、打包和升级。每个模组只交付一个运行时 JAR，构建过程不合并各模块的 API。

| 运行时制品 | 随包交付的内容 | 依赖示例 |
|---|---|---|
| `ltsxcore.jar` | 第一阶段计划的 13 组基础 API、服务注册表、管理查询与平台实现 | 第一阶段不含通用事件总线、业务实现、外部监控服务或开发人员 GUI |
| `assistant.jar` | `BroadcastService`、`BroadcastSentCallback`、`BroadcastSent`、广播权限常量及 Assistant 的实现与资源 | 使用 `ltsxcore` |
| `probe.jar` | 仅供测试的命令和监听器 | 使用 `ltsxcore` 与 Assistant，不复制广播接口或事件类 |
| `logica.jar` | `MasteryService`、`MasteryLevelUpEvent`、专精实现及自有内容 | 后续阶段加入，使用广播功能时声明 Assistant |
| `logicb.jar` | LogicB 自己的机器、资源及按需公开的 API | 直接接入 Create-Fly，使用专精接口时声明 Logica |

P1 数据库联验中，Assistant 将共享的 `Channel` 行类型随自己的 `api/` 打包，Probe 直接依赖该类型。表构造类和迁移留在各自模块。专服 SQLite 运行库按目标平台、版本和摘要列入发行清单，独立于模组清单核验。运行时生成的主库与日志不随包交付。

### 构建与分端装配

1. **编译。** 使用方在 Gradle 中直接声明所引用的模组工程或固定版本制品。公共源码和客户端源码分开编译。检查公开签名的参数、返回值、泛型、注解和父类能否在目标端解析。公共 API 不得引入客户端专属类型。
2. **打包。** 每个模块将自己的类、入口、`fabric.mod.json` 和资源打进自己的 JAR。依赖的模组独立交付，不得将其他模组的类或整个 JAR 嵌入本模块。同一发行组合中每个 LTSX 类型只允许一个定义。
3. **装配。** `distribution` 从同一源码修订收集各端需要的完整制品和已锁定的第三方模组，生成发行标识与清单。记录模组 ID、版本、摘要、配置和物理端，从 Fabric 元数据汇总前置。只在测试清单中装配 Probe。
4. **校验。** 按端核对 Gradle 依赖、Fabric 元数据和实际文件，对照各模块的编译输出检查 JAR 中的 API 类。漏报前置、缺少制品或 API 类、重复类型、循环依赖均阻止发布。接口或实现变更后，在同一次构建中重新编译并回归受影响的模块。

## 模块 API 的管理与调用

核心和业务模组新建或调整公共接口时，遵循[公共 API 设计规范](LTSX-API-DESIGN.md)。先确定提供方、物理端、调用阶段和有效期，再按[变更与验收清单](LTSX-API-DESIGN.md#变更与验收清单)核对授权、失败处理和使用方迁移。

### 引用类型就声明所属模组

**只使用一个公开接口或事件类型，也要声明它所在的模组为前置。** 使用方在 Gradle 中引用该工程或制品，按 [Fabric 的依赖声明规则](https://docs.fabricmc.net/develop/loader/fabric-mod-json) 将实际模组 ID 写入 `fabric.mod.json` 的 `depends`，并在对应端的发行清单中装配它。只在客户端使用的类型与依赖留在客户端。直接引用的模组都要显式声明，不能依靠其他模块间接带入。

**公开签名会影响使用方的依赖。** 例如 LTSX Create 提供接收 `ServerLevel`、`BlockPos` 并返回读数快照的接口，调用方只需声明 LTSX Create 这项业务前置。若改为接收 Create-Fly 的 `KineticBlockEntity`，使用该签名的模块也要声明 `create`。仅在方法体内使用的上游类型由实现方负责。核心的权限接口同样不暴露 LuckPerms 类型。

| 使用方式 | 使用方声明的直接前置 | 启动和运行时行为 |
|---|---|---|
| Probe 监听广播完成或引用广播权限常量 | Assistant | 常量随 `assistant.jar` 交付。Probe 在开服时取得本服 `BroadcastService`，直接订阅它持有的 Fabric Event |
| LogicB 通过 `MasteryService` 查询专精 | Logica | 加载 `logica.jar` 后，在 `onReady` 绑定服务实例 |
| LogicD 继承 LogicC 的机器或调用其实现 | LogicC | 直接使用可访问的类和方法，派生方块独立注册 |
| LogicB 扩展 Create-Fly 方块 | `create` | 使用锁定的 Create-Fly 构建，在原生注册阶段接入 |

表中只列出对应业务依赖。使用 `ltsxcore` 基础 API 的模块也直接声明 `ltsxcore`。`fabric.mod.json` 声明加载前置，发行清单锁定两端实际交付的制品，消费方在 `onReady` 调用 `require` 表达对本服实例的依赖。清单无需再手填服务依赖表。缺少模组在部署或加载阶段失败，类型存在但缺少实例在绑定阶段失败。

### 依赖方向与事件归属

**发布者和订阅者都要看事件类型由哪个模组定义。** 两者可以互相传递消息，同时保持单向的模组依赖。构建检查所有依赖，包括只引用接口、值对象或事件的依赖。发现循环时报告完整路径。

例如 LogicD 继承 LogicC 的 `BaseMachineBlock` 和 `BaseMachineBlockEntity`。LogicC 在 `api/` 中定义加工完成回调和一个全局 Fabric Event。LogicD 在提交产物后触发一次回调，传入当前服务器和包含机器 ID、维度、不可变 `BlockPos`、产量的记录。LogicC 按服务器找到当前统计实例，全程无需导入 LogicD 的类。依赖方向始终为 `LogicD → LogicC`。

只有实际出现无法由现有模块合理持有的共用类型时，才单独评估是否为该项业务拆出独立模组。

### 服务的调用路径

以 LogicB 使用 Logica 的本服专精管理器为例。Logica 可以直接将已有管理器按接口或具体类登记。Service Registry 按服务器和服务类型保存实例引用、提供方与绑定关系。Management 在绑定完成后读取描述信息，业务调用始终走已绑定的引用。

```mermaid
sequenceDiagram
    participant A as Logica
    participant C as ltsxcore 服务注册表
    participant B as LogicB
    participant M as Management
    A->>A: onStart 创建本服专精管理器
    A->>C: 按 MasteryService 登记现有实例
    C->>C: 所有模块启动完成后冻结注册表
    B->>C: onReady 绑定 MasteryService
    C-->>B: 返回 Logica 登记的本服实例
    Note over A,B: 所有模块就绪后开放业务
    B->>A: 使用已绑定接口查询专精等级
    A-->>B: 返回业务结果
    opt P1 汇总管理快照
        M->>C: 读取本服登记和绑定记录
        C-->>M: MasteryService、Logica、已绑定的 LogicB
    end
```

1. **编译与加载。** Logica 在 `api/` 定义 `MasteryService`，在 `mastery/` 实现专精规则。两者都打进 `logica.jar`。LogicB 无论引用接口还是具体的 `MasteryManager`，都声明 Logica 为前置。选择接口可以减少对实现细节的依赖。
2. **启动期。** Logica 在 `onStart` 创建管理器并执行 `register(MasteryService.class, manager)`。核心根据登记入口核对来源与类型。全部模块完成创建后，LogicB 在 `onReady` 调用 `require(MasteryService.class)`。缺少必需服务时中止本次开服。
3. **运行期。** LogicB 直接调用已绑定接口。无需查找 Logica、每 tick 查注册表、序列化请求或让 ltsxcore 为每项业务增加转发方法。玩家发起的受保护操作仍随调用传递本次身份并在执行点复核。
4. **停服期。** 核心先关闭新请求，作废对本服的访问。LogicB 释放持有的引用，Logica 关闭自己创建的管理器和本服事件。注册表清除绑定记录，不再次销毁同一实例。旧服务拒绝继续操作。

## 第一阶段 API 清单

**第一阶段计划交付 13 组公共 API。** P0 提供模块与生命周期、Service Registry、权限和命令。P1 截至步骤 6.2 已增加 Config、Database、Management、Chat、Networking、[Storage](LTSXCORE-P1.md#步骤-61-storage-与跨模块服务) 和 [Accessory](LTSXCORE-P1.md#步骤-62-accessory-封装-trinkets)。后续两组为 [WorldGen](LTSXCORE-P1.md#步骤-63-worldgen-生成框架) 和 [Dimension](LTSXCORE-P1.md#步骤-64-dimension-多世界管理器)。业务事件使用 Fabric Event。通用 Scheduler、监控导出、管理 GUI 与通用管理写入口另行规划。

### 原 11 组 API 逐项评估

下表说明原有能力的去留。另增的 [Database API](#database-api-与共享-sqlite) 统一管理模块的表与数据访问。新增的 Management 将以往分散在各模块的运行状态、指标和查询授权合并到一个入口，详见 [Management 统一管理](#management-统一管理)。

| 原分组 | 决定 | 理由与替代方式 |
|---|---|---|
| Module | 保留 | `ltsx:module` 收集声明并核对来源。ID、版本取自 Fabric 元数据，无需再维护模块描述文件 |
| Lifecycle | 合入 Module | 核心统一调用启动、就绪、停止和清理回调。模块拥有业务实例的完整生命周期 |
| Service | 保留 Service Registry | 模块登记本服实例，核心校验唯一性和必需绑定。服务的诊断信息由 Management 统一查询 |
| Event | 直接使用 Fabric Event | 由模块定义回调、持有事件并决定触发时机。公共工具只复用重复逻辑，核心不管理监听器 |
| Permission | 保留 | `PermissionRegistration` 登记节点，`ModulePermissions` 根据当前会话、LP 上下文和来源策略复核 |
| Command | 缩小范围 | 核心管理 `/ltsx`、路径归属和可信操作来源。模块使用 Brigadier 构建命令树、解析参数和处理补全，通过命令来源返回回执 |
| Message | 取消独立 API | 使用 `Component`、命令来源的反馈方法和玩家原生消息方法。广播权限与投递语义归 Assistant |
| Player | 取消对象包装 | 直接使用 `ServerPlayer`。受保护操作仍须在执行点复核发起者和会话 |
| Server | 取消对象包装 | 使用本次开服的 `MinecraftServer` 和 `PlayerList` 做查询。需要固定收件人集合的模块自行取快照 |
| Config | 声明式配置 | 模块用配置类声明字段、分类、范围、默认值及业务校验。核心解析元数据，按请求管理实例、校验内容、生成文件和持久化 |
| Logger | 取消独立 API | 模块直接使用 SLF4J，按模组标识命名。核心记录自己经手的注册、绑定、授权和配置故障 |

### 第一阶段实际交付

实施 P0 时参阅 [ltsxcore P0 开发方案](LTSXCORE-P0.md)，其中列出[开发顺序](LTSXCORE-P0.md#开发顺序)、[工程结构](LTSXCORE-P0.md#工程结构与交付)、四组接口的调用约定和 [32 项验收对照](LTSXCORE-P0.md#p0-用例对照)。

P0 独立完成模块启动、服务绑定与端到端广播。P1 截至步骤 6.2 在同一套运行时上增加配置、共享 SQLite 数据库、Management、客户端聊天与服务端投递、Networking、Storage、Accessory 和四条管理查询命令。两批都必须通过。下表对应[第一阶段验收标准](#第一阶段验收标准)。原生 Fabric Event 的集成用例 E1–E5 随 P0 验证。M8 在 P1 核对全部 13 组 API 的归属。表中步骤 6.3–6.4 的入口是设计草案，尚未实现。

| 优先级 | API | 最小操作 | 约束 | 验收 |
|---|---|---|---|---|
| P0 | Module 与 Lifecycle | `LtsxModule.register(registration)`、`onStart(server, runtime)`、`onReady()`、`onStopping()`、`onStop()` | 核心协调阶段，模块创建和清理本服实例 | M1–M7、M9–M10、G1–G3、S5 |
| P0 | Service Registry | `services().register(type, instance)`、`services().require(type)` | 同一服务器每种服务类型只有一个提供方。先登记，后绑定，独立于管理查询 | S1–S5 |
| P0 | Permission | `registration.permissions().register(node, description)`，运行时用 `runtime.permissions()` 的 `check` 和 `checkPolicy` | 玩家查询使用 LP。受保护的跨模块操作按原始发起者复核业务策略 | A1–A8、G2 |
| P0 | Command | `command(path, policy, build)` 挂载原生子树，执行时取得 `ActionContext` | 直接使用原生参数和反馈。授权、帮助和补全执行同一策略 | C1、C3、A7–A8、S1 |
| P1 | Config | `request(key, type, defaults)`、`value()`、`update(next)` | 每个根配置对应一个文件，可含多个字段和嵌套分类。核心按模块隔离，整份校验后提交 | [F1–F3](LTSXCORE-P1.md#config-专项验收) |
| P1 | Database API | `database()`、`request`、`requireRead`、`requireReadWrite`、`query`、`execute`、`transaction` | 模块声明表和初始行，核心管理同一 SQLite 库。支持类型化操作、参数化 SQL 和按表授权的跨模块访问 | [DB1–DB12](LTSXCORE-P1.md#database-api-专项验收) |
| P1 | Management | 模块通过 `management()` 使用 `health`、`counter`、`gauge`。查询入口使用 `snapshot` | 模块只上报自身健康与指标。核心按来源授权，返回只读视图 | D1–D11、C2 |
| P1 | Chat | 服务端通过 `runtime.chat()` 定向投递和更新。客户端用 `LtsxClient.chat()` [添加消息和卡片](../modules/README.md#添加与修改消息)，用 `registration.chat().registerSuggestion` [注册补全](../modules/README.md#注册聊天补全) | 消息可用原版 `ChatType.Bound` 装饰，模块负责业务操作。普通聊天支持 `&` 补全和富文本预览，`/` 命令沿用原版补全 | [CH1–CH18](LTSXCORE-P1.md#聊天专项验收) |
| P1 | Networking | [声明通道](../modules/README.md#网络通信)，通过 `runtime.networking()` 收发 | 管理连接、方向、限额、分发与按模块统计 | [N1–N8](LTSXCORE-P1.md#networking-专项验收) |
| P1 · 6.1 | Storage | `registration.storage()` 声明，`onStart` 用 [`runtime.storage().bind(key)`](../modules/README.md#原版对象存档) 绑定 | 绑定原版存档，跨模块调用复用 Service Registry，无表也能保存 | [ST1–ST8](LTSXCORE-P1.md#storage-专项验收) |
| P1 · 6.2 | [Accessory](LTSXCORE-P1.md#步骤-62-验证记录) | `registration.accessories()`、`runtime.accessories()`，客户端通过 `registration.accessories()` 和 `LtsxClient.current()` 接入 | 面向 `LivingEntity` 提供共享标准槽位、模块自定义槽位和按来源调整的容量。Trinkets 保存和同步实际装备 | [TR1–TR6](LTSXCORE-P1.md#accessory-专项验收) |
| P1 · 6.3 | WorldGen | `registration.worldgen()` | 可选预设、内容与生成器扩展，支持各维度和模块自定义实现 | [WG1–WG8](LTSXCORE-P1.md#worldgen-专项验收) |
| P1 · 6.4 | Dimension | `registration.dimensions()`、`runtime.dimensions()` | 多世界目录、动态装卸、传送和受保护的存档操作 | [DIM1–DIM8](LTSXCORE-P1.md#dimension-专项验收) |

客户端在 Fabric `onInitializeClient()` 内调用一次 [LtsxClient.register](../modules/README.md#客户端接入)，按模块登记扩展。运行时通过 `LtsxClient.current()` 获取当前 Play 会话的 `ClientRuntime`，断线或重新配置后旧上下文失效。服务端命令、网络与卡片回调传递同一来源的 `ActionContext`，由最终业务提供方复核。

- **声明时**使用 `ModuleRegistration` 声明生命周期回调、权限节点、网络通道、存档类型、饰品和命令。核心从 Fabric 入口取得模块身份。步骤 6.3–6.4 的类型与定义也在此阶段收集。生成器注册早于世界创建，不能延迟到 `onStart`。
- **开服时**模块通过 `ModuleRuntime` 取得绑定自身身份的 `services()` 和 `permissions()`，P1 增加 `config()`、`database()`、`management()`、`chat()` 和 `networking()`。`onStart` 创建对象，登记服务、表、指标和网络接收器。`onReady` 绑定服务与授权表，注册本服 Fabric 监听器。
- **执行命令时**模块直接读取 Brigadier 的 `CommandContext<CommandSourceStack>`。需要跨模块授权时传递本次 `ActionContext`。它只证明操作来源和作用域，不包装玩家、命令参数或消息回执。

## 模块发现与生命周期

### 原生注册与核心声明

**加载模组时**，模块通过 Fabric 或目标模组提供的入口，在规定阶段注册方块、物品、方块实体、数据组件和客户端渲染器。原生注册不等待 `onStart`，也不能依赖本服 Service 已存在。需要使用 ltsxcore 的声明与生命周期机制时，另用 `ltsx:module` 入口。

**收集 ltsxcore 声明时**，只处理 ltsxcore 管理的内容。

1. **发现模块。** ltsxcore 通过 Fabric 的 `main` 入口安装平台回调，使用 Loader 的 `getEntrypointContainers` 读取 `ltsx:module` 及来源模组，与该端发行清单标明的核心入口比对。只注册原生内容的模组仍由发行清单和 Fabric 校验，允许没有该入口。模块 ID、名称和版本取自 `fabric.mod.json`。入口顺序不作为业务依赖顺序。
2. **收集声明。** 使用核心生命周期的模组各声明一个 `ltsx:module` 公共入口。入口构造器无副作用，声明阶段不创建本服管理器，不访问在线玩家。
3. **冻结声明。** 核对模块身份、节点归属和命令路径。收齐全部声明后核对每条玩家命令引用的节点，允许引用其他模块已登记的节点。失败时报告冲突并丢弃整批声明。原生注册无法通过清空服务表回滚，发生不可恢复的注册错误时终止启动。命令树重建只读取冻结结果。服务与指标按每次开服重新登记。

### 每个逻辑服务器独立运行

| 时机 | ltsxcore 的动作 | 模块约束 |
|---|---|---|
| 准备开服 | 为当前 `MinecraftServer` 分配唯一开服标识，创建空的服务注册表，检查 LP 及清单。P1 初始化管理目录与配置 | 不捕获上一次开服的对象 |
| `onStart` | 确认 LP 就绪，P1 先读取核心配置，再给模块发放各自的入口，记录启动耗时 | 创建本模块的实例，登记共享服务。P1 可请求配置、声明自己的表和初始行、上报健康和声明指标。此时不能绑定别人的服务或表 |
| `onReady` | 所有模块启动后冻结服务登记、表声明和指标定义，校验并记录绑定关系 | 绑定服务，取得其他模块授权的表，注册本服监听器。此时不能读写数据库或发起业务调用 |
| 正常运行 | 绑定完成后按需执行建表与迁移事务。成功后开放业务入口，交付数据库结果并发布管理快照。快照失败不阻断业务 | 异步提交数据库请求，在所属线程操作游戏状态、更新指标和触发 Fabric Event |
| `onStopping` | 停止普通业务和管理写入，拒绝新数据库请求，仅给当前收尾模块保留最终写入，限时处理已受理操作 | 停止发布事件，解除跨模块引用，按约定提交最后一次保存 |
| `onStop` | 回滚未提交事务，释放连接和数据库线程，撤销所有句柄，逆序调用清理回调，清除本服记录和快照 | 模块只关闭自己创建的实例，释放监听器和资源。重复清理安全 |

**启动失败。** 在任何模块创建、绑定或必需的数据库初始化失败时，不开放业务。先阻止继续绑定和发布，再对所有已进入 `onStart` 的模块逆序调用 `onStop`，包括部分初始化的失败模块。启动失败时不要求模块保存尚未就绪的业务状态。清理异常单独记录并继续清理其余模块。保留脱敏的失败阶段、模块和原因供启动日志诊断，禁止将上次状态带到下一次开服。

服务器启动和停止接入 [Fabric 26.1 的服务器生命周期回调](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-lifecycle-events-v1/src/main/java/net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents.java)。按 [LuckPermsProvider 的就绪要求](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/LuckPermsProvider.java)，不能在静态初始化或发现模块时取得 LP 实例。用目标构建实测回调顺序，在 LP 有机会完成初始化且业务入口尚未开放时校验。缺失、错版、仍未就绪或模块启动、服务绑定失败都中止开服，逆序清理并报告原因。不在游戏线程阻塞等待 LP 就绪。

正式客户端不装 LP。`ltsxcore.jar` 在服务器启动路径核对 LP，远程客户端不能解析 LP 类型。开发时若启用内置服务器，同样要通过检查。

## 模块间通信

### 如何选择

| 需求 | 机制 | 谁决定接收方 | 例子 |
|---|---|---|---|
| 已知目标，复用算法、注册对象、方块或基类 | 直接调用、组合或继承 | 使用方在编译时选定 | LogicD 继承 LogicC 的机器，LogicB 扩展 Create-Fly |
| 需要当前服务器持有的实例，查询状态或执行操作 | Service | 消费方按类型获取，ltsxcore 绑定本服提供方 | LogicB 查询玩家专精，Assistant 提供广播 |
| 通知一项已完成的变化 | Fabric Event | 接收方自行订阅，发布者不指定模块 | 专精升级后，任务、成就和聊天模块各自响应 |

**直接调用。** 已经持有对象、调用无状态 API 或需要复用具体实现时，直接使用 Java 方法和类型。无需为每个方法增加接口、服务或事件。如果要让指定模块执行一项操作并确认结果，直接调用目标对象或已绑定服务的方法。第一阶段不提供定向事件。

**Service Registry。** 模块选择哪些对象需要对外共享。注册表按本服与类型定位对象，既接受公开接口也接受具体类。模块内部的管理器可以通过所属模块上报指标，无需注册为服务。模块没有共享实例时，管理目录仍保留它的基础信息。服务消费者直接依赖类型所在模组。

| 公开操作 | 使用时机 | 语义 |
|---|---|---|
| `register(type, instance)` | `onStart` | 提供方登记已创建的本服对象。检查实例类型和归属，同一类型重复登记时报告双方并中止启动 |
| `require(type)` | `onReady` | 返回本服已登记的对象。缺失时报告调用方与类型，终止本次开服 |

第一阶段按固定发行组合提供必需服务。等到实际出现“类型所在模组必装，但本服允许不创建该实例”的玩法时，再评估 `find(type)`。创建或绑定失败必须报告并中止开服。

[P0 步骤 4](LTSXCORE-P0.md#服务注册表) 已实现按开服隔离的注册表。只有当前模块能在自己的启动回调内使用相应操作，禁止在后台线程使用或借用其他模块的入口。全部就绪后，业务代码直接调用已绑定对象，不再查表或热替换服务。停服和回滚时清除引用与绑定记录。提供方负责创建、销毁和调用时的服务器、生命周期及业务校验。P1 的 Management 只读取[服务描述](#服务与管理的边界)，不持有业务实例，也不参与绑定或逐次调用。

**三种机制可以用在同一台机器上。** 例如 LogicB 的粉碎机直接调用 Create-Fly 的方块实体方法获取转速。玩家操作前，LogicB 通过开服时绑定的 `MasteryService` 查询专精等级，依据结果决定能否操作。加工成功且产物已提交后，LogicB 再触发一次加工完成的 Fabric Event。没有订阅者也不影响机器工作。

### 模块直接使用 Fabric Event

事件所属模块在 `api/` 中定义回调接口和事件数据，使用 [Fabric 26.1 EventFactory](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/api/event/EventFactory.java) 创建 `Event<T>`。订阅方直接调用 `register`，约定的发布方在提交成功后调用 `invoker()` 上的回调方法。事件对象本身确定了订阅范围，`ltsxcore` 无需按类型查表或转发。

**广播约定。** 业务完成通知在所属逻辑服务器线程同步遍历当前事件的全部监听器。无人订阅也算正常完成。监听器不返回业务结果，不否决已完成的提交，不自动跨网络投递。需要在行为发生前改变结果时使用目标模组的扩展点、对应的原生回调或 Mixin。

| 事件的有效期 | 注册方式 | 关闭或再次开服 |
|---|---|---|
| 进程级的原生回调或静态业务事件 | 模组初始化时注册一次。根据回调参数定位当前服务器，不能捕获某次开服的对象 | 保留同一监听器。服务器尚未就绪或已经关闭时，不处理该服业务 |
| 只服务于当前服务器的业务事件 | 由本服服务创建并持有 `Event<T>`，消费方在 `onReady` 取得实例并注册一次 | 先停止发布，再释放双方引用。下次开服创建新事件，禁止把旧事件、监听器或调用器存入静态字段 |

[Fabric 26.1 的 Event 接口](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/api/event/Event.java) 提供注册、阶段排序和调用器，没有通用的 `unregister` 操作。不要在每次开服时向同一个静态事件追加监听器。玩家加入和离开使用 [Fabric 26.1 的连接回调](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/main/java/net/fabricmc/fabric/api/networking/v1/ServerPlayConnectionEvents.java)。Assistant 用加入回调发送欢迎消息，核心负责会话失效。只有确实需要在多次开服之间隔离状态的业务才将事件放进本服服务。

**回调线程由触发方决定。** 本服广播服务在服务器线程提交后同步触发事件。原生 `ServerPlayConnectionEvents.DISCONNECT` 在 26.1 实测可由 Netty 线程触发。涉及本服状态时，先通过 `server.execute` 切回所属服务器，再核对开服状态和原连接身份。参见[断线清理实测](LTSXCORE-P0.md#广播与事件验证记录)。

### 公共工具与包装的取舍

**优先用原生接口。** 第一阶段由 Assistant 在本模块定义广播事件。多个模块需要相同的分发规则时，可以在 `ltsxcore` 提取无状态工具方法。模块仍然拥有事件，工具不持有服务器、监听器列表或任务队列。

| 需求 | 采用方式 |
|---|---|
| 普通订阅、触发或阶段顺序 | 直接使用 Fabric 的 `Event<T>`。按需声明阶段，不约定跨模块的 ID 排序。存在结果依赖时改用显式调用 |
| 多个模块都要隔离单个监听器的异常 | 在调用器内复用逐项执行和记录异常的方法。若回调形式相同，也可提取返回原生 `Event<T>` 的工厂。调用方仍使用 `register` 和 `invoker()` |
| 需要限制谁能触发某个敏感通知 | 由所属模块私有持有事件，必要时只公开该事件的注册方法。公开原生事件时，发布权靠项目约定和测试约束 |
| 长耗时计算、延后执行、失败重试 | 由业务模块制定策略，后续交给 [Scheduler](#多线程工作流程与-scheduler) 执行。监听器不自行创建线程池 |

只有多个模块都出现工具方法无法满足的具体需求，例如必须独立撤销动态订阅时，才评估局部包装。当前不引入统一事件基类、第二份监听器表、通用发布入口或自动切换线程的代理。

### 业务通知的执行规则

- **线程。** [数组事件实现](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/impl/base/event/ArrayBackedEvent.java) 由工厂生成调用器。LTSX 的同步调用器在触发线程执行，不会自动切回服务器线程。发布方在分发前核对线程和本服状态，错误线程的调用不能进入监听器。
- **异常。** 自定义完成通知使用 `createArrayBacked(Class, Function)`，逐个捕获监听器的普通运行时异常，记录事件、监听器和可识别的模块来源，再继续通知。已提交的业务不回滚、不重发。带 `emptyInvoker` 的三参数重载在只有一个监听器时会直接调用该监听器，可能绕过工厂中的保护逻辑。原生平台回调按各自约定处理。
- **数据。** 通知中优先使用不可变记录。`ServerLevel`、`ServerPlayer` 等实时参数仅供同步回调内读取。延迟、跨线程或持久化处理先复制必要数据，不传递实时对象、可变物品或 `ActionContext`。
- **可靠性。** 事件只通知当次已提交的事实。发奖、记账等需要确认或补发的业务自行保存操作 ID、进度和凭据，不能依赖监听器的执行顺序或自动重放。

### Assistant 广播示例

1. Assistant 在 `api/` 定义 `BroadcastSentCallback` 和只读数据 `BroadcastSent`。每个 `BroadcastService` 实例持有一个 `Event<BroadcastSentCallback>`。
2. Probe 在 `onReady` 通过 `require(BroadcastService.class)` 绑定本服服务，再通过 `broadcastSent().register(...)` 订阅。缺少该实例时中止开服。
3. Assistant 核验权限，向有效会话投递正文，确认至少一次投递成功后，通过该事件的 `invoker()` 通知一次。数据只含事件 ID、来源模块、发起者标识与投递人数。监听器不接收正文或授权凭据，也不重复发消息。
4. Probe 记录结果。监听器异常不改变投递结果。下一次开服时，Probe 绑定新实例并订阅新事件。

## 权限与广播

### 同一玩家执行同一动作，使用同一节点

**玩家直接使用 Assistant 广播，或通过 Logica 使用同样的自由文本广播，都检查 `ltsx.assistant.broadcast`。** Logica 声明 Assistant 为前置，提供另一个入口，不产生额外权限。测试期由 Probe 代替 Logica，无需提前实现 Logica。

| 要回答的问题 | 负责方 | 广播示例 |
|---|---|---|
| 谁在发起操作 | ltsxcore 根据真实命令来源与会话构造只读 `ActionContext` | 玩家甲 |
| 通过谁调用、由谁执行 | 命令上下文携带原始来源，Assistant 负责最终执行 | Logica → Assistant |
| 玩家能否执行该动作 | Assistant 在发送前用 `ModulePermissions` 检查当前发起者 | 查询玩家甲的 `ltsx.assistant.broadcast` |
| 谁能获得这个权限 | 服主在 LuckPerms 中管理玩家、组、继承和上下文 | 管理员组可以广播，普通成员默认拒绝 |

LuckPerms 的[权限持有者](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/model/PermissionHolder.java)包括用户和组。节点描述动作，服主可授给用户或组，游戏内按当前玩家的有效权限判定。模块名用于归属和诊断。模块绑定服务无需增加玩家权限节点。玩家查看服务清单需要管理查询权限，调用业务仍按动作授权。

### 入口与业务动作的区别

| 场景 | 授权规则 |
|---|---|
| 玩家直接执行 `/ltsx assistant broadcast <文本>` | 检查 `ltsx.assistant.broadcast` |
| 玩家使用 Logica 的广播别名，或通过 Probe 转调 | 原样传递发起者，检查同一节点。无需 `ltsx.logica.broadcast` 或模块调用节点 |
| Logica 增加“管理公告排期”功能 | 这是独立的业务动作，可单独定义 `ltsx.logica.announcement.schedule`。若同时允许玩家发布任意文本，还须满足广播授权。第一阶段不实现排期 |
| 玩家专精升级后自动发布固定格式公告 | 未来由已确认的升级事件触发，使用独立的受限模板。玩家无需自由广播权。模板只接受校验过的结构化字段，不提供任意正文入口 |
| 本机控制台、RCON、命令方块、矿车或自动函数 | 自由广播只允许玩家。上述来源可以按原生策略查询状态。来源未知时两种操作都拒绝 |

禁止将玩家输入包成“系统公告”来绕过授权。模块不能传入布尔授权标志、自选玩家 UUID 或自行创建系统发起者。玩家触发的操作必须沿用本次调用上下文，不能在丢失上下文时自动提升身份。

**直接引用实现也遵守同一规则。** 继承方块、调用具体管理器或使用原生入口时，把玩家操作交给同一个业务执行点。发起者身份来自本次可信上下文，不能用模块身份代替。记录模块来源便于诊断，不增加模块调用权限。

### ModulePermissions 的判定规则

`registration.permissions().register(node, description)` 只在声明期登记本模块的节点和说明。核心核对归属、唯一性和命令引用，不修改 LP 用户、组或授权。节点采用 `ltsx.<modId>.<action>`，动作可继续按层级细分。Assistant 登记状态查询与广播两个节点，Probe 引用 Assistant 的 `api/` 中公开的广播常量。运维可以将 `ltsx.assistant.status` 授给 LP 的 `default` 组，使普通玩家可查询状态。

模块在本服运行中使用 `runtime.permissions()` 查询。`check(ServerPlayer, node)` 核对在线玩家、连接和所属服务器后，查询该玩家有效上下文下的[缓存权限结果](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/cacheddata/CachedPermissionData.java)。命令预检和普通查询只在结果为 `ALLOW` 时放行。

`check(ActionContext, node)` 用于仅允许玩家发起的操作。先确认调用仍在本次执行范围内，服务器、原始来源和当前连接均匹配，再对实际玩家执行同一查询。非玩家调用返回 `UNAVAILABLE`，原因为 `INVALID_ACTOR`。预检结果、目标玩家对象和模块 ID 都不能代替本次授权。

允许多种来源的业务使用 `checkPolicy(action, policy)`。业务提供方定义策略，并在提交前用原始操作复核。只有满足策略的非玩家来源才会得到 `ALLOW`。玩家仍须使用已登记节点按下表判定。

| ltsxcore 结果 | 来源 | 受保护的操作 |
|---|---|---|
| `ALLOW` | LP 有效结果为 `TRUE`，包括通过组继承的允许 | 放行 |
| `DENY` | LP 有效结果为 `FALSE` | 拒绝 |
| `UNDEFINED` | LP 返回 `UNDEFINED` | 默认拒绝 |
| `UNAVAILABLE` | ltsxcore 发现后端、用户数据、上下文或会话不可用，或查询失败 | 拒绝并给出可诊断原因 |

前三项对应 [LuckPerms 三态](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/util/Tristate.java)。最后一项由 ltsxcore 区分操作身份失效和授权数据不可用，详见 [PermissionResult](LTSXCORE-P0.md#ltsxperm)。组继承、通配符和上下文匹配由 LP 计算。核心不缓存最终判定，不叠加 OP、原版权限等级或单人游戏豁免。游戏线程不等待外部数据加载。运行期 LP 失效时，所有玩家的 LTSX 命令都被拒绝。非玩家仍可使用自身策略明确允许的命令。

### 广播服务的执行边界

[P0 步骤 7](LTSXCORE-P0.md#广播与事件验证记录) 仅在隔离工程生成 Assistant 和 Probe。Assistant 选用 `BroadcastService.broadcast(action, text)` 统一执行自由文本广播。Assistant 命令直接调用本服实例，Probe 用启动时取得的服务引用调用。两条路径最终执行同一方法。命令预检控制帮助和可见性，发送前仍需按当前会话复核同一节点。

```mermaid
sequenceDiagram
    participant P as 玩家
    participant C as Assistant 命令或 Probe 命令
    participant B as Assistant 广播服务
    participant L as ltsxcore ModulePermissions
    participant E as Assistant 持有的 Fabric Event
    participant R as Probe 等订阅者
    P->>C: 请求发送自由文本
    C->>L: 核验原始玩家和当前广播节点
    break 拒绝或不可用
        C-->>P: 拒绝执行
    end
    C->>B: 传递 ltsxcore 签发的原始发起者与正文
    B->>L: 检查当前玩家的广播权限
    alt 会话有效且允许
        L-->>B: ALLOW
        B->>B: 校验文本并向在线玩家投递
        opt 有效投递数大于零
            B->>E: 触发一次 BroadcastSent
            E->>R: 同步通知各监听器
        end
        B-->>C: 返回投递结果
    else 拒绝或不可用
        L-->>B: 拒绝原因
        B-->>C: 返回失败，不发送也不发事件
    end
```

- 空白或非法文本直接返回失败。Assistant 从当前服务器的 `PlayerList` 取得在线玩家，记录本次收件人的 UUID 和连接身份。逐个复核后用原生消息方法投递 `Component`。同一 UUID 重连后，新连接不能接收旧批次的消息。按服务端完成提交的有效会话计数，投递数为零时不发布成功事件。
- 运行时区分发起者失效、权限不足、权限不可用、无效文本和投递失败。调用方只返回命令回执，不重复广播。监听器异常不会改变广播结果。
- 模块直接使用原生消息方法时仍须遵守广播规则，不得循环私聊绕过授权。同一 JVM 内运行的模组需要可信，注册约束与测试无法沙箱化恶意模组。

## 命令与基础服务

### 命令、来源和消息

**P0 步骤 6.5 已接入原生命令来源。** 模块从 `registration.lifecycle(...)` 取得 `ModuleCommands<M>`。P1 步骤 5 已接通内置查询，零业务模块时也注册命令。没有可用子路径的玩家看不到根。下列方法均来自 `CommandPolicy`。参见[模块示例](../modules/README.md#声明命令与权限)和[原生来源与函数](LTSXCORE-P0.md#原生来源与函数)。

- `player(node)` 只允许 LP 授权的玩家。
- `playerAndConsole(node)` 另允许本机专服控制台和 RCON。`console()` 只允许这两种控制台。
- `playerAndNative(node, level)` 对玩家查 LP，对控制台、命令方块、命令方块矿车及自动函数检查原生最低等级。`nativeOnly(level)` 只允许符合等级的非玩家来源。

ltsxcore 通过 [Fabric 26.1 的 `CommandRegistrationCallback`](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-command-api-v2/src/main/java/net/fabricmc/fabric/api/command/v2/CommandRegistrationCallback.java) 注册 `/ltsx` 根节点。模块声明自己负责的子路径及来源策略，`build` 在注册回调中使用 Brigadier 原生构建器定义参数、补全和执行逻辑。执行时从 `CommandContext<CommandSourceStack>` 读取输入，从受信任的命令入口取得本次 `ActionContext`。命令树每次重建都从声明生成新节点，不捕获某次开服的玩家或服务实例。

**操作来源。** 核心在命令执行入口核对原始来源，为本次同步执行签发 `ActionContext`。执行结束或玩家会话失效时操作身份失效。本机控制台与 RCON 在 `source()` 中分别标记。`blockPosition()` 仅提供固定命令方块的原始维度和坐标。切换执行实体、位置或维度不改变发起者。无法核实来源时拒绝。核心不记录放置者、方块历史或独立授权，本阶段不提供保护模块接入点。

**数据包函数。** 只有声明原生等级的命令可以编入函数。加载时检查 `function-permission-level`，调用时重新核验发起者。手动 `/function` 保留调用来源，玩家即使拥有 OP 也不能跳过 LP 或执行 `nativeOnly`。非玩家的入口和实际执行栈都要满足最低等级。26.1 中控制台直调为等级 4，进入 `/function` 后按等级 2 执行。自动和延时函数到期时使用 `FUNCTION` 来源及原生游戏循环权限，不继承提交者的身份。

| 路径 | 来源与策略 | 预期结果 |
|---|---|---|
| `/ltsx assistant status` | 玩家需要 `ltsx.assistant.status`，非玩家需要原生等级 2（`GAMEMASTERS`）或更高 | 返回 Assistant 状态和当前在线人数 |
| `/ltsx assistant broadcast <文本>` | 仅玩家，`ltsx.assistant.broadcast` | 调用 Assistant 自己的广播服务 |
| `/ltsx probe broadcast <文本>` | 仅测试，玩家使用同一广播节点 | 通过启动时绑定的服务调用 |
| `/ltsx core status` | 本机控制台、RCON，或拥有 `ltsx.core.inspect` 的玩家 | 当前发行、运行时长、在线数、模块与服务总数、健康摘要、快照时间 |
| `/ltsx core modules` | 同上 | 模组 ID、版本、依赖、启动耗时、生命周期和健康状态 |
| `/ltsx core services` | 同上 | 本服已登记的服务类型、提供模块和已绑定模块。尚无绑定方时显示空列表 |
| `/ltsx core metrics` | 同上 | 按模块列出指标名、含义、单位、数值与新鲜度 |

[四条核心查询](LTSXCORE-P1.md#四条管理查询)统一读取 Management 快照，返回开服标识和实际版本。列表接受 `[module <modId>] [page <n>]`，每页最多 20 项。每次翻页都复核授权。`ltsx.assistant.status` 只允许查询业务状态，不能通过它取得核心诊断数据。步骤 6.4 计划在 `/ltsx core world` 下提供维度操作，单独校验来源和操作权限，`ltsx.core.inspect` 不授予任何写权限。

- 每条命令显式声明来源策略，所有玩家路径必须指定节点。`/ltsx core` 是 `ltsxcore` 保留的管理命令路径，其他模块不得占用。路径冲突或引用未登记节点时在构树前失败。帮助与补全遵循同一策略，执行时始终重新判断。
- 命令回执直接使用 `CommandSourceStack` 的原生反馈方法。玩家消息直接使用 `ServerPlayer` 和 `Component`。自由文本广播按字面文本构造消息。回执、欢迎消息和广播正文分别计数，命令成功反馈不向其他管理员转发。

### 原生玩家与服务器

- **查询。** 模块使用当前 `MinecraftServer` 的 `PlayerList` 查询在线人数、按 UUID 查找玩家。读取名称、位置和维度时直接使用 `ServerPlayer`。需要稳定视图的调用方当场复制所需数据，不能假定原生列表或实体会保持不变。
- **有效期。** 断线、重连、玩家实体替换或停服后，原始 Java 引用可能仍可读取。执行方必须核对当前服务器、连接及有效玩家实例。旧操作不能凭相同 UUID 自动转给新会话。后台和长期记录只保留所需的稳定标识与快照。

### 配置与日志

**模块声明内容，核心管理实例与存储。** 模块在 `onStart` 通过 `runtime.config().request("main", AssistantConfig.class, AssistantConfig::new)` 请求一份配置。根 `record` 可以包含多个字段和嵌套分类，统一保存在 `config/ltsx/assistant/main.json`。相同开服、模组和逻辑名称下重复请求同一类型复用实例。模块仅提供类、默认构造器和业务校验，读取有效值或提交新内容。见 [P1 配置方案与示例](LTSXCORE-P1.md#模块接入示例)。

| 声明 | 核心处理 |
|---|---|
| `@ConfigEntry`、`@ConfigCategory` | 记录稳定字段路径、显示名称、说明、单位、类型和分类层级。嵌套对象与根对象同文件保存 |
| `@ConfigRange` | 约束单个整数或浮点数的合法范围，也可同时限制区间的两个端点。边界包含在内 |
| `IntRange`、`DoubleRange` | 持久化可配置的 `min` 和 `max`，要求端点有序。与单个受限数值分开处理 |
| 布尔值、文本、枚举、`List<T>`、`@ConfigColor` | 按声明校验类型、枚举候选、列表元素和 RGB 颜色。复杂错误可定位到分类和列表索引 |

- **加载与更新。** `ltsxcore` 在文件操作前检查声明，确认缺文件才调用默认工厂。已有文件按字段类型解析并从内向外调用模块构造器。整份通过后才交付不可变值。更新时先写临时文件，成功替换后才切换内存。失败保留原文件和上次有效值，报告模块、逻辑名称、字段路径及原因类别。模块不实现文件读写或编解码。
- **隔离验收。** Assistant 从有效配置读取欢迎开关和文案，加入时只向本人发送消息。主配置损坏时停用欢迎并上报降级，广播仍按原权限策略执行。其他示例字段用于验证多类型往返，不改变广播行为。详见 [Config 专项验收](LTSXCORE-P1.md#config-专项验收)。
- **分期交付。** P1 保留[字段元数据](LTSXCORE-P1.md#注解与字段元数据)，在专服完成校验，无需 Cloth Config。配置 GUI、客户端同步、热重载和管理写入留到后续。四条管理查询不返回配置结构或内容。
- 各模块直接使用以模组 ID 命名的 SLF4J 日志记录器。跨模块失败由执行点记录操作、可确认的调用来源、提供模块、节点和结果。禁止输出凭据、完整玩家数据、私聊内容或广播正文。日志不得让普通玩家看到内部异常堆栈。

### Storage 与 Database 的分工

**原版存档和数据库是平级能力。** 同一项业务事实只指定一个权威来源。配置项归 Config，跨模块操作通过提供方的服务，持久化由提供方按下表选择。

| 保存什么 | 归属与恢复方式 |
|---|---|
| 全服进度、单维度热力网络 | [Storage 6.1](LTSXCORE-P1.md#步骤-61-storage-与跨模块服务) 分别使用存档共享和维度独立的 `SavedData`，主世界也有自己的维度数据 |
| 专精、区块污染、实体等级、机器状态 | 通过持久化数据附加或所属对象的原版序列化随对象存读。玩家跨维度保留个人数据，死亡继承按声明执行 |
| 对外余额、海量玩家统计、方块变更历史和反作弊记录 | Database 管理业务表、索引和事务。保留期和业务键由模块决定，删除游戏维度不会隐式清表 |
| 排行榜或存档备份 | 模块可显式将有来源和版本的快照写入 Database。两条保存路径各自报告结果，副本不可自动覆盖原版数据 |

**维度与生成。** 预设组合维度，维度分别选用生成器。WorldGen 提供可选 LTSX 预设、矿物、结构、群系、自然特征和地形扩展，允许模块注册完整生成器。原版预设继续可用。Dimension 管理已定义和已加载的实例，卸载重载保留身份，重置或同名重建更换身份并隔离旧任务。维度组、独立背包、传送门、独立规则、克隆及副本系统另行规划。

### Database API 与共享 SQLite

**统一配置和文件。** 核心用自己的 Config 在 `config/ltsx/ltsxcore/main.json` 中声明 `database`，配置开关、引擎、文件名、超时、队列和查询上限。P1 仅支持 SQLite，同一专服的所有模块共用 `config/ltsx/ltsx.db`，文件名可在该目录内调整。没有表请求时不打开主库。专服所需运行库纳入发行校验，客户端无需安装，业务数据库不随包发布。

| 使用时机 | 模块和核心如何配合 |
|---|---|
| 声明自己的表 | 在 `onStart` 调用 `runtime.database().request(Channel.class, ChannelTable::new)`。行类声明表名、版本和字段，构造类提供索引、初始行、迁移与访问规则，也可自定义建表 SQL |
| 获取其他模块的表 | 默认仅所属模块可用。提供方按模块开放只读或读写。使用方声明直接依赖后，在 `onReady` 按所属模块和行类型绑定。共享不转移建表和升级权 |
| 建表与升级 | 核心按所有者和逻辑名隔离同名表。所有绑定通过后，按版本在事务中建表或迁移。首次建表才写初始记录，失败回滚，重启保留已提交数据 |
| 操作数据 | 支持类型化增删改查、参数化自定义 SQL、联表查询和混合事务。两条路径共用表授权、连接和有界队列。运行期由专用线程串行执行，服务器线程接收结果 |
| 查询与关闭 | Management 只读内存统计。收尾限时处理已受理的写入，关闭连接并撤销句柄。结果未知时按业务唯一键对账 |

详细接口、SQL 示例和适配器验证见 [P1 Database API 设计](LTSXCORE-P1.md#database-api-与共享-sqlite)，验收见 [DB1–DB12](#database-api-验收)。

## Management 统一管理

Management 统一提供查询（Inspection）和监控（Monitoring）。第一阶段用命令查看模块、服务、资源归属、健康和指标。后续增加控制（Control），由 Management 核验权限、分发操作并记录结果，由所属模块或基础设施决定能否执行。三个方向共用同一套身份和数据来源。

### 服务与管理的边界

**每项事实只由一处维护。** Management 将不同来源的记录组成只读视图，不要求提供方再次登记服务。服务绑定早于首份快照，管理查询只读取已发布的数据。因此，`runtime.services().require(...)` 直接访问注册表，无需调用 `snapshot(...)` 或取得 `ltsx.core.inspect`。

| 要确认的事实 | 权威来源 | Management 如何展示 |
|---|---|---|
| 模块是否完成启动 | Module 与 Lifecycle | 当前生命周期、启动耗时 |
| 本服登记了哪些服务、谁绑定过 | Service Registry | 服务类型、提供方和已成功执行 `require` 的模块集合。直接调用或持有引用不会自动产生新的绑定记录 |
| 某项业务是否在运行、哪些操作允许执行 | 业务模块 | 展示模块上报的运行指标和模块级健康。执行条件由业务入口实时检查 |
| 指标何时采样、读数是否仍可信 | 模块或公共设施提供样本，Management 记录采样时间和发布版本 | 展示值、单位、最后有效采样时间和新鲜度 |

例如 Logica 正常运行，LogicB 已绑定 `HeatService`。管理员按计划暂停热力模拟时，Logica 可保持健康，周期上报的 `heat.paused` 变为 1。`services` 仍显示 Logica 提供服务、LogicB 已绑定。Logica 可以继续接受温度查询并拒绝新的模拟任务。恢复模拟沿用同一实例，整个过程无需重新绑定。已绑定模块列表也不能用来推算实际调用次数。

### 模块目录与资源归属

每次开服建立一份目录。核心从发行清单和 Fabric 入口取得模组 ID、版本、依赖和实际加载情况。只注册原生内容的模组显示加载信息及“未接入管理”，不推测其业务健康状况。接入 `ltsx:module` 的模块自动拥有独立的登记范围。

| 查询对象 | 自动取得 | 所属模块提供 |
|---|---|---|
| 服务器概览 | 发行标识、开服标识、运行时长、在线数、模块和服务数量 | 后续按实际采样能力加入 TPS、MSPT 和 JVM 内存趋势 |
| 模块 | ID、版本、依赖、生命周期状态、启动耗时 | 健康状态、简短原因、业务指标、后续支持的操作 |
| 共享服务 | 从注册表取得服务类型、提供方和已绑定模块 | 无需额外登记。相关业务指标在所属模块下查看 |
| 公共资源 | Database 请求、Scheduler 任务、Storage 操作、Networking 通道的归属及各自统计 | 任务类别、存储用途、消息语义及业务限制 |

**资源归属。** 服务沿用本服注册表中的类型和提供方。指标按开服标识、模组 ID 和本地名称定位。核心从模块运行时取得所有者，不能由客户端或调用参数冒认。后续按模块查看的 `logica / heat / 待执行任务` 与按 Scheduler 查看的对应队列来自同一份记录。共享池的总容量按池展示，每个模块只统计自身使用量。

### 第一阶段的最小接口

四条管理命令分别请求 `overview`、`modules`、`services` 和 `metrics` 视图。请求范围只接受已定义的视图、模块筛选和分页参数。每份快照带当前开服标识、递增版本和生成时间，条目保留所属模块。其他入口以后复用相同的字段定义和过滤规则。

| 入口 | 约定 |
|---|---|
| `runtime.management()` | 取得本模块的上报入口。只允许更新自身范围，不能借此取得其他模块的实例或受限视图 |
| `health(state, reason)` | 只报告整个模块的健康状况。允许正常、降级、故障和未知。只接受简短、脱敏的原因 |
| `counter(name, unit)` | 在 `onStart` 声明累计计数并取得更新句柄。只允许非负增量，下一次开服重新计数 |
| `gauge(name, unit)` | 在 `onStart` 声明当前值并取得更新句柄。更新覆盖旧值。没有样本、采样失败和真实零值分别处理 |
| `snapshot(actor, scope)` | 核心的独立查询入口。每次核验身份和范围后，返回当前快照中允许查看的字段。不得返回服务实例、闭包、配置正文或任意方法入口 |

Lifecycle 维护 `STARTING → READY → RUNNING → STOPPING → STOPPED`，启动失败记录 `FAILED`。`READY` 只表示该模块已完成绑定，全部成功后才统一进入 `RUNNING`。启动失败从日志诊断。模块健康独立上报，例如 Assistant 欢迎配置错误时可以是“运行中，降级，原因是欢迎配置损坏”。内部功能用 `heat.active_regions`、`mastery.pending_updates` 等固定名称提供明细。第一阶段无需通用组件注册树。

**指标来源。** 核心自动统计自己经手的启动、绑定、授权结果与公共资源使用情况。直接 Java 调用、Fabric 回调、模块自建缓存和原生数据包的内部工作量需要模块显式上报。不得通过反射扫描、全局方法拦截或重复遍历世界补齐数据。指标名称、单位和类型在开服时固定，重复定义、跨模块写入和无限增长的标签集合都要拒绝。

### 快照与指标新鲜度

全部模块就绪后尝试发布首份不可变快照，初始建议每 20 个服务器 tick 汇总一次，按实测成本调整。采样限制每轮数量和耗时。查询只读取已发布数据，不能触发模块计算、数据库访问或加载区块。

| 记录 | 更新与过期规则 |
|---|---|
| 快照 | 成功发布才推进版本与生成时间。发布失败时保留上一份并标明异常。尚无本服快照时返回暂不可用，不阻塞绑定或业务调用 |
| 当前值（Gauge） | 模块在所属线程按预算采样。每项保留最后有效样本的时间，即使读数相同，成功采样也更新时间。仅复制旧值到新快照不延长有效期。超时或失败时保留旧值并标明过期，无有效样本时显示未知，真实零值照常显示 |
| 累计值（Counter） | 每次开服从零开始，在业务提交点递增。长时间无人广播时，累计值仍然有效。快照停止更新时提示整份快照过期，不能根据最后一次增长时间判定计数器失效 |

读取时按实际经过的时间与有效期判断新鲜度，即使服务器暂停 tick，旧数据也会过期。同一版本的值与时间戳保持不变，查询只计算当前年龄和过期标记。单项采样失败只影响该项，发布故障不得改变服务绑定、权限判定或业务结果。

### 第一条可验证的数据链路

1. Assistant 在 `onStart` 创建并登记 `BroadcastService`，同时声明 `broadcasts_total` 和 `broadcast_recipients_total` 两个计数器。Probe 只在 `onReady` 绑定已有服务。
2. 一次玩家请求成功向甲、乙投递后，Assistant 在同一提交点分别增加 1 和 2，再发出 `BroadcastSent`。Probe 转调与直接命令共用该提交点，监听器不重复计数。
3. 零投递、权限拒绝和无效文本不增加成功计数。部分成功只累计真实收件人数。管理命令在下一份快照中看到结果，重复查询不改变读数。
4. 后续 GUI 和外部监控复用这两个指标的名称、单位和归属。来源模块可记入受控诊断，玩家姓名、UUID、广播正文和每次请求 ID 不进入指标。

## 公共基础设施的管理

P1 已接入 Database API、Networking 和 Storage。Scheduler 以后按需接入。各自按模块记录操作和指标。尚未启用的能力显示“未启用”，不产生虚假的零值。

| 系统 | 所有者与核心职责 | 统一查询指标 | 后续可登记的操作 |
|---|---|---|---|
| Scheduler | 提交模块拥有任务。核心负责执行池、队列上限、取消及主线程写回预算 | 分模块与执行池的等待数、运行数、待提交数、排队与执行耗时、拒绝和过期数 | 取消指定任务、调整模块预算 |
| Database API | P1 由核心按模块和表管理共享 SQLite、授权、事务和串行执行 | 按请求模块统计队列、错误、超时和结果未知次数 | 四条命令只读内存统计，不执行 SQL |
| Storage | 封装原版存档和数据附加，按所属模块和目标对象校验、迁移并标脏 | 分作用域统计更新、读取和序列化故障，区分更新与实际保存 | 查看存档诊断，不公开对象内容 |
| Networking | 模块拥有消息语义，核心记录通道所属模块、阶段和方向，管理公共编解码、限流与分发 | 分模块与方向的消息数、字节数、解码失败、限流与拒绝数 | 查看通道、调整特定通道限额。保留必要的连接与管理回执能力 |

**执行与控制。** 仅在有表请求时启动 SQLite 专用执行线程。通用 Scheduler 若接管数据库执行，仍须保留单连接的串行顺序。数据库提交结果未知时由调用模块对账。Storage 随游戏对象保存，不经 SQL 队列。

**跨系统归属示例。** Logica 通过 Storage 更新玩家专精，可另行通过 Database 写排行榜副本，通过 Networking 同步客户端。三者各记本环节，专精升级只计一次。使用原生 Fabric 网络接口时，模块需显式接入统计。

**正常关闭顺序。** 先拒绝新的业务和维度操作，停收业务消息。模块在 `onStopping` 完成依赖在线对象的收尾，原版保存玩家、区块和维度。Database 独立限时处理已受理请求及最终事务。释放资源和服务，按开服、维度实例与加载周期隔离晚到结果。保存失败时不得继续删除或重置维度。

## 模块开发规范

1. **按功能归属代码。** 新增方块、实体、加工算法和专属 Mixin 由玩法模块维护。只为确实需要独立复用的部分提取公共 API。
2. **声明真实依赖。** 引用其他模组的 API、事件或实现时，更新 Gradle 和 `fabric.mod.json`，重新生成发行清单。需要的共享实例在 `onReady` 绑定。提供方与使用方不得形成循环依赖。
3. **公开 API 按用途选类型。** 游戏操作可直接使用原生类型，纯计算可使用普通 Java 数据。标明线程、有效期、可变性及调用所需的依赖。客户端专属 API 与公共源码分开。
4. **选用最简单的协作方式。** 有现成实例就直接调用，需要共享本服实例就登记到 Service Registry，提交后通知外部订阅者就触发 Fabric Event。每个受保护的操作由实际执行方统一核验。
5. **验证真实运行路径。** 高频逻辑使用直接方法或已绑定引用。先测量固定负载下的耗时与分配，再决定是否批处理。依赖升级时覆盖派生类型、注入点、物理端和存档重启。
6. **声明管理数据。** 模块只上报自己负责的数据。内部管理器可以只提供指标，不需要为了展示而开放服务。使用公共基础设施时通过自身运行时取得入口，确保资源可以按模块查询。
7. **统一授权。** 通过 `ModuleCommands` 为 LTSX 命令声明来源策略。面向玩家时必须指定 LP 节点，支持方块和函数时必须指定原生等级。禁止绕开核心直接挂接命令执行器。模块只使用 `ModulePermissions`，不直接依赖 LP。将原始 `ActionContext` 传给实际执行方，提交受保护操作前复核。

## 实施路线与验收

P1 的[步骤 5.1 Core API 统一与整理](LTSXCORE-P1.md#步骤-51-验证记录)已通过分步验收。公共侧按模块声明、逐服运行，客户端按模块注册、逐连接运行。[步骤 6 隔离集成](LTSXCORE-P1.md#步骤-6-验证记录)已通过双玩家广播、事件、欢迎配置、共享库与管理视图联验。[步骤 6.1 原版存档与跨模块服务](LTSXCORE-P1.md#步骤-61-验证记录)已通过 ST1–ST8。[步骤 6.2 饰品](LTSXCORE-P1.md#步骤-62-验证记录)已接入 Trinkets Updated 4.0.1+26.1，当前已提供 11 组 API。按[开发顺序](LTSXCORE-P1.md#开发顺序)完成 6.3–6.4 后再做故障与重开、发行回归。

| 批次 | 交付 | 通过条件 |
|---|---|---|
| 第一阶段 P0 | 26.1 工程、分端装配、模块与生命周期、Service Registry、Permission、命令接入 | 在隔离工程验证服务绑定、授权、会话、广播和 Fabric Event。移除测试代码后，正式工程仍能零业务模块构建、开服、联机与停服 |
| 第一阶段 P1 | Config、Database、Management、Chat、Networking、四条管理查询及步骤 6.1–6.4 的 Storage、Accessory、WorldGen 和 Dimension | 复验数据库、广播与只读快照，联验原版存档、饰品、生成器与维度隔离。通过全部 116 项验收，正式清单不含测试模组 |
| 第二阶段 | Logica、物品组件、背包与原生接入 | 授权后可领取符文，满包、掉落与断线不重复发放 |
| 第三阶段 | Logica 使用 Storage 保存专精，按需用 Database 维护统计和排行榜 | 重开后专精随玩家恢复，服务和事件可用。统计副本失败可诊断，不能覆盖原版存档 |
| 第四阶段 | 界面、资源与原版钩子 | 验证消息归属与网络指标，覆盖换物、重放、断线和满包解绑，接入只读开发人员 GUI |
| 第五阶段 | LogicB 原生机械、Logica 热力及按需接入的共用联动 | 按[机械动力验收表](#机械动力与-create-fly)验证原生入网与共享数据、事件，另测热力查询和写入边界 |
| 独立后续项目 | LTSX 正式世界生成算法 | 在 P1 框架上单独设计并验收大陆板块、气候、山脉、河流、地质层和矿床 |
| 按需建设 | Scheduler、监控导出与 Grafana、Management Actions | 各自按场景启用。导出依赖只读快照，操作功能依赖身份核验、权限与审计。按[接入方案](#grafana-与游戏内开发人员-gui)分批验收 |

第一阶段包含 SQLite 专用执行队列。通用 Scheduler、HTTP 服务、Prometheus、Grafana、游戏内 GUI 和通用管理写操作留到后续。通用 I/O 或热力计算调度按[多线程工作流程与 Scheduler](#多线程工作流程与-scheduler)单独立项和验收。

机械动力可提前用负载测试方块验证，第一阶段无需安装 Create-Fly。只接入原生动力网络的 LogicB 可以直接依赖 Create-Fly。引用 LTSX Create 的服务或事件类型时，必须同时声明并装配 LTSX Create。

## 第一阶段验收标准

### 环境与观测方法

**分批验收。** P0 已在接入 Config、Database API 与 Management 前完成[发行回归](LTSXCORE-P0-ACCEPTANCE.md)，通过 M1–M7、M9–M10、S1–S5、E1–E5、A1–A8、C1、C3 和 G1–G3。P1 在完整构建上回归 P0 的业务行为，增加 M8、C2、F1–F3、D1–D11、DB1–DB12、CH1–CH18 和 N1–N8，共 54 项。另按 [P1 新增用例](LTSXCORE-P1.md#p1-新增用例) 验收 ST1–ST8、TR1–TR6、WG1–WG8、DIM1–DIM8 共 30 项。第一阶段合计 [116 项](LTSXCORE-P1.md#证据与结论)，含 32 项回归、84 项新增。无需为 P0 保留单独的发行模式。P0 的实例身份、清理次数和回调顺序由测试模组直接记录，不能依赖管理命令。

准备运行 Minecraft `26.1`、Java 25 和真实 LP 的受控专用服务器，以及对应客户端，记录发行清单、版本、文件摘要和配置。P0 正式组合仅包含 `ltsxcore.jar` 与各端规定的第三方组件。涉及 Assistant 和 Probe 的用例在独立工程中按需生成临时模组，分别代表服务提供方和调用方。测试从打包后的目录启动，避免开发环境的类路径掩盖漏包。故障组合使用独立清单。P0 移交前检查工程、模板、依赖、入口及制品，清除测试源码、诊断命令、测试模组和故障开关。保留验收记录。

准备两名在线玩家甲、乙与本机控制台。甲为操作人，乙为独立收件人。清理测试节点上的额外组继承与通配符，按用例单独授权。非玩家用例在隔离世界准备命令方块、命令方块矿车与临时数据包，仅在本机启用测试 RCON。记录原始来源、方块坐标、命令返回值与业务执行次数。Probe 通过本服 Fabric Event 记录事件 ID、来源、投递人数和回调线程，不代发消息。每次操作前重置测试观察记录，区分命令回执与广播正文。管理用例另记录开服标识、快照版本、快照生成时间、当前值最后有效采样时间和计数基线。比较同一快照的数据，或在等待下一次采样后比较计数差值。

**广播通过判据**　两个有效会话在线时，一次成功请求应使甲乙各收到一条正文，服务返回投递数 2，Probe 的 Fabric 监听器观察到一次 `BroadcastSent`。失败请求不得产生广播正文或成功事件。授权表中的每个玩家用例均走 Assistant 直调与 Probe 转调两条路径。另用测试入口跳过命令预检直接调用服务，验证服务自身执行相同规则。

### 模块、生命周期与构建

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| M1 | 测试模组在公开接口中接收 `ServerLevel`、`BlockPos`、`ServerPlayer`，返回原生 `BlockState`。另一模组在专服中调用 | 两个模组直接编译和加载。操作落在传入的维度和坐标，结果与原生读取一致。无需转换世界、坐标或玩家对象 |
| M2 | 重复声明入口、命令路径或节点，越权登记节点，给玩家命令传空节点或引用未声明的节点。另测 `onStart` 登记服务后抛异常、`onReady` 中途失败 | 无效声明在构树前失败。报告所属模块和失败阶段。已进入启动的模块逆序清理，业务入口未开放，服务引用和绑定记录已清除 |
| M3 | 在同一测试进程依次建立和关闭两个服务器作用域，再实测专服停启 | 每个实例启动和停止各一次，新实例无旧服务、本服监听器或会话，旧服务和操作上下文不能继续使用 |
| M4 | 用不含 LP 的配套客户端连接，再让发行标识不匹配，另测服务端增删未批准组件 | 匹配时正常联机，客户端不加载 LP 类型。标识错误不进入业务会话。服务端清单不符时部署或启动失败 |
| M5 | 用两个小型测试模组模拟 LogicD 继承 LogicC 的方块并调用其方法，不注册该方法为服务 | 两者同时安装时派生方块能注册和运行，方法返回正确结果，不依赖 Service 或 Fabric Event |
| M6 | 让 Probe 只引用 Assistant 的公开 API。分别测试移除 Gradle 直接依赖、遗漏 `depends`、从发行目录移除 `assistant.jar` | 分别由编译或依赖检查、发行检查、部署或加载检查定位缺失的前置。缺少 Assistant 时不会进入服务绑定 |
| M7 | 从另一个模块的 `client/api/` 取得渲染类型，再分别将该类型误放入公共 API 返回值、泛型参数与公共入口 | 正确分端时客户端正常渲染，专服正常启动。错误引用在构建检查中被拒绝，即使专服没有执行相关方法 |
| M8 | 检查核心公开接口和各模组 JAR。在两个故障包中分别移除 `BroadcastService`、将 `BroadcastSent` 复制进 Probe | 核心提供 13 组 API，含新增的 Storage、Accessory、WorldGen 和 Dimension，无事件总线、Scheduler 或面板运行依赖。基础 API 只在 `ltsxcore.jar`，广播接口、回调和数据类型只在 `assistant.jar`，正式组合无 Probe 或额外 API 制品。遗漏或重复打包均阻止发布并报告类型与相关 JAR |
| M9 | 让测试模块 LogicD 继承 LogicC 的方块并触发 LogicC 定义的静态 Fabric Event。再让 LogicC 引用 LogicD 的事件类型 | 单向依赖时 LogicC 收到一次通知。引入反向引用后，构建报告 `LogicD → LogicC → LogicD` 依赖环，仅引用 API 也不能通过 |
| M10 | 测试 API 先在方法体中使用上游类型，再将其加入公开签名。分别测试调用方缺少和补齐上游直接依赖 | 前者调用方只需声明 API 所属模组。后者缺少声明时，编译或发行检查定位签名及所需前置。补齐后可直接传入上游对象 |

### 服务与 Fabric Event 集成

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| S1 | Assistant 创建已知的本服实例并登记，Probe 在 `onReady` 用 `require` 绑定，分别直调与转调。另测具体管理器类型 | 消费方取得提供方创建的同一对象。核心不再创建副本，命令不重复查表。通过测试记录核对登记次数与对象身份 |
| S2 | 在测试中交换 Assistant 和 Probe 的 `onStart` 回调顺序，Probe 在 `onReady` 两次绑定同一服务，再完成广播和停服 | 两种顺序均在所有模块完成创建后才绑定。两次取得同一引用，订阅一次，每个有效会话只收到一次正文，成功事件只触发一次。无需管理目录、快照或查询权限 |
| S3 | 测试版 `assistant.jar` 保留广播 API 和权限声明，省略服务登记。Probe 在 `onReady` 执行 `require` | 类型可加载。绑定阶段报告 Probe 和 `BroadcastService`，清理已建实例并中止开服。与 M6 的模组加载失败明确区分 |
| S4 | 两个模块登记同一服务类型，另测实例类型不符、`onStart` 提前查询和 `onReady` 后试图覆盖 | 冲突或错误阶段均报告具体模块和原因。启动时出错中止启动，运行中拒绝覆盖且原服务不变 |
| S5 | 同一模块创建一个共享实例和一个仅内部使用的管理器，模拟正常停服及部分初始化失败 | 只有前者进入注册表。各实例只由所属模块关闭一次，核心清除本服引用。重启后旧引用不能继续操作 |
| E1 | 在同一进程连续两次开服，每次加入、重连并成功广播。另测绑定途中失败后重开 | 全局连接回调只注册一次，每次加入只执行一次测试连接回调。新服务持有新事件，每次成功广播只通知本服各监听器一次，失败或已关闭实例不参与 |
| E2 | 用独立的事件实例分别注册零个、一个及多个监听器。让唯一监听器或多个监听器中的第一个抛异常 | 零监听正常。异常有日志，后续监听器仍各执行一次。广播结果不变，正文不重发，事件不自动发送网络包 |
| E3 | 模拟部分收件人离线、全部失效及权限拒绝 | 部分成功只触发一次 `BroadcastSent`，人数等于实际投递数。零投递或被拒绝时不触发 |
| E4 | 触发带维度和位置的 Fabric Event 后移动原可变坐标，下一 tick 检查订阅方保留的数据 | 只保留独立快照，原始维度和位置不变。没有保留实时世界、玩家、物品或操作上下文 |
| E5 | 记录正常发布、回调和返回的线程及次序。另从测试工作线程尝试触发同一业务通知 | 正常时先提交，再在同一服务器线程完成各回调，最后返回。错误线程在分发前被拒绝，无监听器执行。测试不需要 Scheduler |

### 权限与调用路径

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| A1 | 在专服移除 LP、换为不支持的构建或模拟初始化失败 | 阻止部署或本次开服，报告具体原因，不启用 OP 后端。正确安装后可正常启动 |
| A2 | 只给甲 `ltsx.assistant.broadcast`，再改由其所在组授予同一节点 | 两种授权均为 `ALLOW`，直调和转调均成功，无需给 Probe、Logica 或甲增加转调节点 |
| A3 | 分别配置有效拒绝、未定义、只授予假设的 `ltsx.logica.broadcast` | 有效拒绝返回 `DENY`，其余为 `UNDEFINED`。两条路径均拒绝，即使甲是 OP 也没有 ltsxcore 额外放行 |
| A4 | 分别模拟命令预检后、业务提交前撤权。另在真实 LP 撤权生效后重试，再恢复授权 | 命令执行器和服务分别复核，发现撤权即拒绝。恢复有效授权后无需重启即可成功。旧命令树或服务引用不能保留旧授权 |
| A5 | 设置只在特定上下文生效的组授权，切换至不匹配的上下文 | 结果跟随当前 LP 有效上下文变化，两条路径保持一致 |
| A6 | 运行期模拟用户数据未就绪、查询选项缺失、查询失败或后端失效 | 原生玩家查询与有效玩家操作上下文的查询均返回 `UNAVAILABLE`，原因为 `AUTH_UNAVAILABLE`。无阻塞等待。玩家查询状态和广播均被拒绝，符合策略的非玩家来源仍可查询状态 |
| A7 | 乙有权而甲无权。分别尝试传入乙的玩家对象、切换执行实体、伪造来源、跨线程或跨嵌套命令借用身份。另测正常和异常退出后复用旧身份 | 两条调用路径均不能借用乙的权限。过期或伪造的 `ActionContext` 复核返回 `UNAVAILABLE`，原因为 `INVALID_ACTOR`。内层命令结束后恢复仍有效的外层身份 |
| A8 | 用全部非玩家来源尝试自由广播、`console()`、原生等级 2 和 3 的命令。另让 OP 通过函数尝试 `nativeOnly`，验证策略复核 | 非玩家均无权广播。两种控制台可以执行控制台命令和符合等级的原生命令。方块、矿车和自动函数只能执行达到等级的原生命令。玩家不能借函数获得非玩家权限。来源未知时拒绝 |

**A8 原生等级复核。** 默认编译等级为 2。分别在普通函数中加入要求等级 3 的命令、`player`、`playerAndConsole`、`console` 命令，每种都应导致该函数解析失败。将编译等级调为 3 后，要求等级 3 的命令可编译。控制台直接执行该命令应成功。经 `/function`、命令方块或延迟调度运行该函数时，实际等级为 2，受限处理器不得执行，函数内前后的普通命令仍应执行。验证 `load`、`tick` 和重载。业务端用 `checkPolicy` 重查策略，过期、伪造或跨线程的操作均失败。

**A8 方块来源复核。** 用脉冲、循环和连锁命令方块执行查询，改变输出跟踪设置，切换执行实体、执行位置和维度。各次 `blockPosition()` 都应指向实际发命令的方块，链中每个方块单独判定。命令方块矿车应有独立来源，`blockPosition()` 为空。关闭命令方块游戏规则后，方块不能再触发查询。

### 命令、游戏对象与运维

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| C1 | 玩家、本机控制台、RCON、方块、矿车与函数分别查询 `/ltsx assistant status`。测试玩家节点未定义、默认组授予、显式拒绝与撤权 | LP 授权的玩家及原生等级至少 2 的非玩家来源可查。玩家经 `/function` 调用仍须 LP 授权。在线数与原生列表一致。回执遵循来源的反馈设置，不产生额外聊天消息 |
| C2 | 用本机控制台、RCON、有检查权限和无权限的玩家分别执行四条 `/ltsx core` 查询。撤销玩家权限后复试 | 两种控制台与已授权玩家可查询。无权限者看不到受限补全，直接执行也失败。撤权后旧命令树不能继续授权 |
| C3 | 在授权、撤权和重建 Brigadier 命令树后检查帮助与补全，再提交空白广播、带空格或样式标记的文本 | 每个路径只有一份。无可见命令时隐藏相应前缀。无权玩家即使手动输入完整命令也无法执行。空白请求无副作用，有效文本按字面发送一次。命令回执不计入广播 |
| G1 | 从本次开服的 `MinecraftServer` 按 UUID 查询在线和离线玩家。记录位置快照后移动玩家、切换维度 | 查询只命中当前服务器的在线玩家，离线查询无结果。原生对象反映当前状态，调用方保存的位置和维度不变 |
| G2 | 记录本次玩家和连接，投递前断开并以相同 UUID 重连。另测跨服引用和玩家实体替换 | 旧操作不能授权或投递给失效对象和替换后的会话。新请求重新解析当前玩家后按现有权限执行 |
| G3 | 用测试查询分别访问未加载区块、已关闭的服务器，再从错误线程发起查询，最后在本服主线程查询有效位置 | 错误线程和已停止的服务器在读取前被拒绝。区块未加载时返回明确状态，不触发加载。正常请求返回真实结果 |
| F1 | 核对字段描述、单文件多类型往返与边界。首次生成、重复请求、修改欢迎文案后重启，再关闭并重连 | 默认工厂只在缺文件时调用，分类、区间、列表和其他字段完整保留。开启时每次加入一条欢迎消息，关闭时零条 |
| F2 | 两模块请求同名配置，测试声明冲突、类型或范围错误、损坏文件、构造及替换失败，修复后重开 | 跨模块隔离。非法候选整份拒绝，保留原文件及有效内存值。坏文件不触发默认覆盖，欢迎停用，广播权限不变 |
| F3 | 触发权限拒绝、服务冲突、监听及配置失败。检查 SLF4J、回执、管理结果和无 GUI 的分端组合 | 按模块及操作定位错误，字段错误含结构路径。无凭据、配置正文、完整玩家数据或广播正文泄漏，玩家看不到堆栈。专服可独立处理配置 |

### Management 只读验收

| 编号 | 操作 | 必须观察到的结果 |
|---|---|---|
| D1 | 执行四条 `/ltsx core` 查询，另装只含原生内容的测试模组。Probe 重复绑定同一服务后多次调用 | 同一版本的模块与服务数量相符。`services` 只列一次 `BroadcastService`，提供方为 Assistant，已绑定模块中 Probe 只出现一次。查询不返回实例，调用次数不改变列表。原生模组显示加载状态和未接入管理 |
| D2 | Assistant 与 Probe 各登记同名指标，再尝试在同一模块重复定义、冒用其他模块身份或加入任意玩家标签 | 不同模块互不覆盖。冲突声明和越权更新被拒绝，能定位来源，无污染其他模块的样本 |
| D3 | 甲乙在线，分别通过 Assistant 和 Probe 成功广播一次，再测试拒绝、零投递与仅一人收到 | 前两次累计成功数增加 2、收件人数增加 4，均归 Assistant。拒绝与零投递不增加。仅一人收到时两个计数各增加 1 |
| D4 | 让一个 Gauge 经历无样本、有效零值、停止采样和恢复。期间持续发布新快照，保持广播计数不变，再暂停快照更新并推进测试时钟 | 新版本沿用旧读数时保留原采样时间。Gauge 超期后标明过期，恢复采样即使仍为零也恢复有效。闲置计数器不因无增长而过期。暂停发布后整份快照可过期，同一版本值与时间戳不变，重复读取不触发业务计算或世界扫描 |
| D5 | 让 Assistant 的欢迎配置损坏，再模拟单项指标更新失败 | 模块仍运行，模块健康显示降级并注明欢迎配置错误。异常指标标记不可用或过期，其他指标、权限与广播正常 |
| D6 | 使用无权限来源、伪造的 RCON 身份、命令方块、自动函数和失效会话直接请求管理快照，再让仅持有 `ltsx.assistant.status` 的玩家尝试读取指标 | 均无法取得受限数据。玩家的检查权限不能授权广播或写操作，结果与日志中不含凭据、正文或原始玩家数据 |
| D7 | 保存服务和指标更新句柄后停服，重新开服，再尝试通过旧句柄更新 | 开服标识变化，计数重置。旧句柄失效，旧快照不会被当作当前数据，服务与监听没有重复登记 |
| D8 | 不安装外部监控、数据库服务或 GUI，分别在无表请求和启用 SQLite 时运行四条管理查询及本服服务 | 命令和基础指标可独立工作，管理查询不执行 SQL，不依赖后台线程池，不开管理 HTTP 端口或写操作 |
| D9 | 用测试模组模拟 Logica 与 LogicB。绑定 `HeatService` 后在提供方暂停模拟、保持采样，再恢复。无需安装实际玩法或管理写入口 | 暂停时模块保持 `RUNNING` 和健康，`heat.paused` 为 1。仍可查温度，新模拟请求被业务入口拒绝。恢复后原引用可用，服务清单与绑定关系始终不变 |
| D10 | 让接入 `ltsx:module` 的测试模块只创建私有管理器，上报模块健康和 `heat.active_regions`，不登记任何服务 | `modules` 与 `metrics` 能查到该模块及其读数，`services` 没有该模块提供的服务。无需公开内部管理器 |
| D11 | 模拟首份快照发布失败，恢复后再中断发布。期间分别测试允许和拒绝广播，最后恢复发布 | 首次查询提示暂不可用，后续故障保留本服上次快照并标明异常。绑定和授权结果不变，成功投递只计一次，恢复后可读到累计值，无需重新登记服务 |

### Database API 验收

具体准备、数据和证据见 [P1 数据库专项验收](LTSXCORE-P1.md#database-api-专项验收)。使用同一份专服 SQLite 主库和两个隔离测试模块。

| 编号 | 验证内容 | 通过条件 |
|---|---|---|
| DB1 | 核对核心配置和路径 | 核心按配置生成或打开 `config/ltsx/` 下的指定库。没有表请求时不建库，禁用、越界和损坏都不能静默换库 |
| DB2 | 共用一个文件，隔离同名表 | 两模块同名表和同模块多表可同时存在。重启或调整登记顺序后，按原归属读取各自数据 |
| DB3 | 用构造类声明结构和初始行 | 表、字段、索引、初始行与版本一致。重开不重置，声明错误或初始化失败不留半成品 |
| DB4 | 验证类型化增删改查和约束 | 各类型和空值可往返，行数与查询结果正确，非法数据拒绝，分页上限生效 |
| DB5 | 获取其他模块的表 | 依赖与授权齐全才能绑定。只读与读写范围不同，其他模块不能迁移表。缺少必需绑定时撤销启动 |
| DB6 | 自定义建表、参数化写入及跨表联查 | 声明与自定义建表都可使用。更新一行后跨模块联查得到 `(global, 2, 7)`，参数只作为值处理 |
| DB7 | 检查手写 SQL 的授权范围 | 借用句柄、越权读写、附库、多语句和运行期改结构都被拒绝，不影响下一次合法查询 |
| DB8 | 混合事务、失败回滚和结果未知 | 同一事务中类型化操作和自定义 SQL 一起提交或回滚。确认丢失先按唯一键对账，不重复写入 |
| DB9 | 升级表并从副本恢复 | 显式迁移保留旧值，失败保留旧版。结构不符时停止。备份可独立恢复，卸载不自动删表 |
| DB10 | 限制排队和等待时间 | 排队有界，忙锁和长查询可超时，服务器 tick 不等库，回调只在当前服的服务器线程执行 |
| DB11 | 停服、回滚和同进程重开 | 限时收尾、关闭连接与执行线程，旧句柄和迟到回调失效。重开能读取已提交记录 |
| DB12 | 验证实机装配、分端和日志 | 专服装配可用，缺件和错版可定位，客户端无需数据库。管理查询不查库，日志不泄露 SQL、参数或业务内容 |

**通过条件**　每项记录环境、输入、预期、实测、结论和证据。可用测试替身复现异常，真实权限、加载、命令、分端和跨世界行为必须在目标游戏环境验证。缺少证据的项目标为未验证。

## 机械动力与 Create-Fly

### 机器由所属模块直接实现

**采用方案 A。** LogicB 可以直接继承 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly) 的动力方块和方块实体，拥有自己的注册 ID、加工逻辑、结构、模型、渲染器和 Mixin。`ltsxcore` 不依赖 Create-Fly。LTSX Create（拟用 ID `ltsxcreate`）只承担确实需要复用的部分，开发设备无需先实现通用机器框架。

| 需求 | 实际依赖与所有者 |
|---|---|
| 粉碎机接入转轴、消耗应力、参与过载 | LogicB 直接依赖 `create`，由自己的原生方块实体加入上游网络 |
| LogicD 复用 LogicC 的机械基类 | LogicD 声明 LogicC 为前置。若还直接使用上游类型，也显式声明 `create` |
| 单台设备内部读转速、判断能否工作 | 机器所属模块直接调用原生对象，无需每 tick 请求 `MechanicalService` |
| 多个模块读取同一网络状态，或需要上游加工通知 | 引用 `MechanicalService` 或加工完成的 Fabric 回调类型的模块声明 LTSX Create 为前置。LTSX Create 自己依赖 `create` |
| 动力传播、转速更新、应力汇总和网络过载 | Create-Fly 维护原生动力网络。LTSX 不复制动力模拟 |

### 目标构建

| 核对对象 | 源码证据 | 采用规则 |
|---|---|---|
| 默认目标 `26.1` | [`0c30ffe` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/gradle.properties) 指定 `minecraft_version = 26.1`，[构建脚本](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/build.gradle) 使用 Java 25 | 优先验证该提交或维护者提供的同目标构建，记录提交、版本、制品摘要和实际测试组合 |
| 同分支后续修订 | [`797422d` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/797422db248e873af58e860dbbfd8e05d4d35ab9/gradle.properties) 指定 `26.1.2` | 仅用于说明分支会移动。不能按分支名或下载页的最新文件自动选择构建 |
| 加载身份 | [模组元数据](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/resources/fabric.mod.json) 中 ID 为 `create`，入口的 Java 包名为 `com.zurrtum.create`，Minecraft 范围为 `>=26.1- <26.2-` | 元数据允许的范围不能证明所有补丁都通过联机测试。清单同时核对来源、精确构建和文件摘要 |

以下源码核对基于 [Create-Fly `0c30ffe`](https://github.com/ZurrTum/Create-Fly/commit/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e)。目前仅核对源码，尚未编译、启动或联机验证。若候选制品在 `26.1` 不通过，保留 NEXT 的默认版本，先协调同目标修订，再重新验收。

### LogicB 如何开发原生机器

1. **声明依赖。** LogicB 在 Gradle 引用锁定的 Create-Fly 构建，在 `fabric.mod.json` 的 `depends` 声明 `create`，两端发行清单装配对应制品。只使用 LTSX Create 的读数接口且签名不含上游类型时，调用方声明 `ltsxcreate` 即可。直接使用 Create-Fly 类或调用带有这些类型的接口时，另行声明 `create`。
2. **注册内容。** 使用本模块命名空间，例如 `logicb:crusher`。需要上游的早期注册回调时由 LogicB 直接声明 `create_plugin`。[CreateRegisterPlugin](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/registry/CreateRegisterPlugin.java) 提供方块、流体、数据加载器与实体属性回调。方块物品、方块实体类型、配方及客户端渲染器各自按适用的原生阶段注册，不能等到 `onStart` 再注册游戏内容。
3. **定义接轴面。** 在 `content/crusher/` 选择合适的动力方块基类，根据 `IRotate` 的约定实现 `getRotationAxis()` 与 `hasShaftTowards()`。例如水平贯通轴只接受轴线两端，单面输入只接受指定朝向。参考 [MechanicalPressBlock](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/press/MechanicalPressBlock.java#L52-L60)。
4. **实际入网。** 消耗动力的方块实体继承 `KineticBlockEntity`，绑定正确的方块实体类型，保留父类更新与拆除逻辑。[RotationPropagator](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L49-L86) 校验两端的轴向连接，[邻居筛选](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L428-L442) 还检查旋转方块和动力方块实体。仅读取旁边转轴的速度不会把本机加入网络。
5. **消耗应力并加工。** 通过上游的基础应力注册或设备的 `calculateStressApplied()` 定义基础负载，避免重复计入。[KineticNetwork](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L165-L175) 按理论转速绝对值计算负载。服务端根据实际转速、最低工作要求和输入输出条件推进加工。停转或过载时不得继续消耗原料。
6. **按机器类型扩展。** 动力源可继承 [GeneratingKineticBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/GeneratingKineticBlockEntity.java)，定义生成转速、容量和变化时的网络更新。特殊齿轮箱或多轴传动按对应原生机制实现。模型、材质、动画和界面归设备所属模块，渲染代码放入客户端源码集。

**多方块必须单独验证。** 继承基类只能复用实现。部分结构在 [ConnectivityHandler.partAt](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/connectivity/ConnectivityHandler.java#L409-L419) 中比较 `BlockEntityType` 身份，[ItemVaultBlock.isVault](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/logistics/vault/ItemVaultBlock.java#L119-L121) 还比较具体注册方块。先确定目标是同种自组还是允许与上游方块混组，再验证控制器选择、合并、拆分和存档恢复。需要混组而上游检查过严时，优先与维护者约定扩展点，必要时由负责该联动的模块维护精确注入。

**附属模组实现参考。** Crafts & Additions 的 [轧机方块](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlock.java#L118-L128) 定义接轴面，[轧机实体](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlockEntity.java#L37-L82) 在原生更新中推进加工。New Age 的 [电动机实体](https://github.com/FmStudios-MC/create-new-age-fly/blob/e480fcbf4dc5813ac92171f567b1385973e2af26/src/main/java/org/antarcticgardens/cna/content/motor/MotorBlockEntity.java#L117-L145) 提供动力源示例。两个附属模组的参考修订均面向 `26.1.2`，只借鉴做法，仍按 `26.1` 验证本项目。

### LTSX Create 的共用能力

只有多个玩法需要统一读数、共用加工事件或维护同一修复时才提取该能力。查询接口、快照和事件类型随 `ltsx-create.jar` 交付。LTSX Create 在 `onStart` 创建并登记本服机械服务，在上游加工提交后触发自己的 Fabric Event。LogicB 只接入原生动力网络时，无需安装 LTSX Create，也无需预先定义 `MachineDefinition`、通用机器注册器或动态设备工厂。

- **读取。** 在服务器线程确认区块已加载并校验目标类型，使用原生方法读取，向公共 API 返回不可变快照。只读请求不得加载区块、修改网络或长期保存方块实体引用。
- **数据缺口。** 优先与维护者约定只读 Getter、快照或提交回调。共用钩子由 LTSX Create 维护，专属钩子由机器所属模块维护。禁止反射猜字段名、解析提示文本或用存档标签充当实时接口。
- **事件归属。** LogicB 对外公开自有设备的加工事件时，默认在自己的 `api/` 定义 Fabric 回调类型和数据，提交成功后触发。LTSX Create 只为选定的上游加工路径补充通知。同一加工动作指定一个发布方。若 LogicB 已依赖 Logica，又要让 Logica 记录加工进度，可改用 Logica 在 `api/` 定义的进度事件，由 LogicB 发布一次，避免 Logica 反向引用 LogicB。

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
| `queryKinetics(ServerLevel level, BlockPos pos)` | `KineticSnapshot`，含位置、采样 tick、实际及理论 RPM、连接和过载状态 | Logica 选取运行中的设备，独立决定产热公式 |
| `queryNetwork(ServerLevel level, BlockPos pos)` | `NetworkSnapshot`，含采样位置、tick、负载与容量（SU）。首版支持应力表，规模有可靠接口后再加 | Assistant 展示负载，容量为零时不计算百分比 |
| `sampleBatch(ServerLevel level, List<BlockPos> positions)` | 对请求位置返回对应的结果，同一 tick 内仅复用同一网络的汇总值，保留每台设备独立的转速 | 热力计算按活动区段采样，避免每 tick 全世界扫描 |
| `MechanicalProcessingCompleted` 通知数据（Fabric Event） | 加工成功后的事件 ID、维度、机器位置、类型、实际处理量与可确认的配方信息 | Logica 依据自己的归属和奖励规则记录专精进度 |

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
| K9 | 让测试模块只引用 LTSX Create 的查询接口或事件类型。分别测试正常组合、移除 `ltsx-create.jar`、保留模组但省略必需服务注册 | 正常时查询和 Fabric 订阅有效，LogicB 的机器没有重复注册，同一动作只通知一次。缺少模组时，只订阅事件的模块同样在部署或加载阶段失败。缺少必需服务时，在绑定阶段报告调用方与服务类型 |

## 第三方模组集成

模块可以直接依赖选定的第三方模组，使用其公开 API、可访问的内部类、原生注册入口或扩展基类。只需要配方、标签或方块状态时可直接用数据定义。接入只服务于一项玩法时，由该玩法模块自行维护。多个模块需要完全相同的查询、通知或修复时，再集中维护这部分代码。

| 需求 | 负责方 | 接入规则 |
|---|---|---|
| 玩家授权 | `ltsxcore` | 统一接入 LuckPerms。业务使用 `ModulePermissions`，不另接权限后端，不增加 OP 回退 |
| 接入转轴与动力网络 | LogicB 等机器所属模块 | 直接依赖 Create-Fly，具体步骤见[机械动力接入方案](#机械动力与-create-fly) |
| 多模块共用的机械查询和上游加工事件 | LTSX Create | 需要时提供查询服务和 Fabric Event，专属机器不必经它注册 |
| 皮肤、界面与音乐 | Assistant | 可直接依赖选定并验证的 CustomSkinLoader 等客户端模组，客户端专属类型不得进入专服加载路径 |
| 季节与热力 | Logica | 由 `heat/` 直接读取已声明的季节模组状态，换算和采样规则归 Logica |

**由使用方负责升级验证。** 发行清单记录精确构建、来源、制品摘要、模组 ID、使用端、维护者和必需前置。使用上游内部类的模块列出关键类、方法和注入点，升级时一起编译并回归。账号凭据不进入公共契约、事件或日志。

## 原版机制与 Mixin

负责玩法的模块可以直接修改 Minecraft 或已声明依赖的行为。先检查原生扩展点、Fabric 回调和上游 API 能否满足要求。需要精确修改目标方法时，在所属模块的 `mixin/` 中实现。注入可直接调用功能包里的游戏逻辑，回调参数和局部变量不进入公共契约。

| 行为 | 注入归属 | 验证要求 |
|---|---|---|
| 多个模块共同需要的基础原版钩子 | `ltsxcore` | 统一触发时机，确认哪些输入允许修改，已完成的事实可通过特定的 Fabric Event 通知订阅者 |
| 热力区段采样或熔炉步骤 | Logica | 可直接调用 `heat/`，检查线程和区块状态 |
| 音乐接管、界面与客户端资源 | Assistant 客户端 | 只在物理客户端加载，成功接管后才取消原版行为 |
| 自有机器的多方块识别 | LogicB | 仅在原生扩展不足时调整目标判定，验证自组、混组和不相关的上游设备 |
| 多个模块共用的上游加工提交通知 | LTSX Create | 核对指定修订、逻辑端和成功分支。一次提交只发一次事件 |

同一行为的接管、取消或替换由一个模块负责。其他模块需要事后通知时订阅事件，需要同步返回值时直接调用方法或服务。构建和联机回归覆盖固定发行组合内的注入冲突。必要注入失效时停止发布并报告目标。停服时释放本服实例与回调引用，全局 Fabric 回调保留一次注册，不尝试卸载字节码。

## 游戏数据与执行规则

物品和世界操作直接使用 `ItemStack`、`ServerLevel` 与 `BlockPos`。背包发放、实例校验、成组提交等规则需要跨模块复用时，再提取相应操作。自定义属性、专精、热力和技能资源由模块维护。

### 线程与存储

- 游戏状态由所属逻辑服务器线程修改，渲染和音频操作由客户端负责。后台任务只接收不可变输入，写回之前复核服务器、会话、区块代次和状态版本。
- 修改原生物品时，接口说明是原地消耗、转移所有权还是仅作读取。需要保留提交前状态时保存独立副本，跨线程只传不可变数据。
- 后台任务的容量、取消与停服处理见[多线程工作流程与 Scheduler](#多线程工作流程与-scheduler)。首阶段在服务器线程完成短操作，SQLite 读写由核心专用线程执行。
- 原版对象状态按[数据归属](#storage-与-database-的分工)保存。数据库表由模块定义结构、初始数据与升级规则。可重试的业务写入保留操作 ID，结果未知时先对账。Management 只汇总统计和脱敏错误，不读取业务记录正文。
- 新世界保存后须能由同一发行构建重新读取。加载失败时保留原始文件并报告原因，禁止用空状态静默覆盖。配置或数据包重载应先校验完整候选快照，再统一替换。

### 发放和绑定符文

**发放。** `/ltsx logica rune` 是建议的管理员测试命令，要求有效玩家身份和 `ltsx.logica.rune.give` 权限。ltsxcore 核验会话，Logica 在执行点通过 `ModulePermissions` 复核权限，根据已加载定义创建带唯一实例 UUID 的符文并操作原生背包。满包时由 Logica 按策略只掉落未放入部分。出现跨模块复用需求后再提取公共背包操作。

**绑定。** 选中槽位后，背包里的物品可能已经被替换，客户端必须标识自己选中的具体实例。

1. 服务端下发可绑定的物品实例 UUID、背包槽位、专精状态版本和定义版本。客户端提交选中时的实例 ID、槽位、版本和请求 ID。
2. ltsxcore 由连接确定发起者，按会话和请求 ID 去重。同一请求 ID 携带不同内容时拒绝。
3. Logica 在所属线程重新读取实物和专精状态，核对物品、数量、实例身份、等级、系列、冲突和目标槽位。原槽位已换成同类型的另一枚符文也必须拒绝。
4. 预先准备数据与背包的变更，提交前复核版本并防止重入。成组提交失败时恢复原状态，成功后才同步并触发 Fabric Event。通知失败时只补发必要的结果，不重复提交。
5. 解绑必须返还同一实例。无空位则保留绑定。运行时成组提交与磁盘中断恢复分别测试。

### 热力与世界操作

Logica 的 `HeatService` 使用原生 `ServerLevel` 和 `BlockPos`。热力功能上线时，分别验证同坐标不同维度、真实零值、未初始化、区块未加载和卸载后重载。查询不得强制加载区块。输入无效或目标已变化时，写入不能改变温度或触发点燃。

Logica 在 `heat/` 中批量采集活动区段、邻接边界和方块状态，计算热量传递、相变与点燃。需要机器数据时，若已直接依赖 Create-Fly，可直接读取设备状态。多个玩法需要相同的批量采样时，Logica 可声明 LTSX Create 为前置并绑定 `MechanicalService`。两种路径均不得强制加载相邻区块。提交时复核区块代次和预期状态，拒绝写入已卸载、重载或被其他操作修改的目标。

先用固定输入验证同步计算与跨区块传播结果，再分别测量采集、计算、写回、通知和内存分配。若计算成为瓶颈，采用下文的[多线程工作流程](#多线程工作流程与-scheduler)验证收益。

### 后续跨模块协作

商店声明经济模块为前置，业务代码只引用该模块 `api/` 中的经济服务接口和数据类型。经济模块在 `onStart` 登记自己创建的经济服务，商店在 `onReady` 绑定本服实例。调用时直接执行契约方法，无需序列化本地请求。经济服务负责核对金额、余额、操作 ID 和记账结果。拒绝、余额不足、服务不可用分别返回明确结果。

**跨模块写入要明确失败归属。** 购买涉及扣款和发货时，由商店保存操作 ID 和进度，向经济服务请求预留，在确认发货后结算。确认未发货时释放预留，结果未知时先按操作 ID 对账再重试。对不可重复的发货记录最终凭据。普通事件通知不能替代交易确认，ltsxcore 不承诺任意两个服务天然具有原子性。

Logica 在服务器线程确认专精状态变更后触发自己的 Fabric Event，传递只读 `MasteryLevelUpEvent`。该通知表示升级已生效，写盘由原版保存流程负责。数据包含事件 ID、玩家标识、专精 ID、旧等级、新等级和状态版本。若需要公告，Logica 的监听器将已确认的升级数据传给 Assistant 提供的受限模板接口。模板参数只传必要的玩家标识、专精标识和等级。Assistant 无需引用 Logica 的事件类，依赖方向保持 `Logica → Assistant`。奖励接收方按事件 ID 去重，需要可靠补发的业务自行持久化待处理记录。

## 多线程工作流程与 Scheduler

**后续按需引入。** 第一阶段只在服务器线程更新基础指标和快照，不为此引入调度器。先用固定负载测量采集、计算、写回、通知和 I/O 的耗时。P1 的 SQLite 操作已有专用线程，后续可按需接入 `LtsxScheduler` 的 I/O 能力。计算路径确认瓶颈后再启用相应执行池。不预设固定线程数，也不把每个回调都转成异步任务。

### 分工与任务流程

| 参与方 | 负责 | 边界 |
|---|---|---|
| Fabric Event | 提供 tick、连接等触发时机，分发业务完成通知 | 同步监听器只做短操作。监听器中提交任务后立即返回，不等待结果 |
| `ltsxcore` 的 Scheduler | 管理本次开服的执行资源、容量、任务归属、取消、完成队列与指标 | 不决定热力公式、奖励归属、写入顺序或过期结果能否合并 |
| Logica 等业务模块 | 选择采样范围、划分任务、定义版本、计算、合并和提交规则 | 对业务正确性负责。后台只使用独立输入，不持有实时游戏对象 |
| 逻辑服务器线程 | 读取实时状态、生成快照、复核结果、写回并触发通知 | 不等待后台任务。渲染和音频仍归客户端线程 |

```mermaid
flowchart TD
    A["服务器线程采集数据和版本"] --> B{"队列能否接收"}
    B -->|否| C["返回繁忙，由模块合并或延后"]
    B -->|计算| D["计算池处理不可变快照"]
    B -->|读写| E["I/O 池执行有限时的操作"]
    D --> F["本次开服的有界完成队列"]
    E --> F
    F --> G{"服务器线程按预算复核"}
    G -->|过期或失败| H["丢弃、重算或按操作 ID 对账"]
    G -->|有效| I["业务模块提交变更"]
    I -->|提交成功| J["触发模块的 Fabric Event"]
```

1. **采集。** 在服务器线程按预算取得不可变输入。记录所属模块、开服实例标识、任务 ID 和输入版本。涉及世界时记录维度与区块代次，涉及玩家时记录会话标识。不要在后台闭包中捕获 `ServerLevel`、`ServerPlayer`、方块实体或可变背包。
2. **提交。** 核心按模块和任务种类检查容量，为已接收的任务预留完成结果的空间。调用方立即得到任务句柄或明确的拒绝原因。区分等待执行、运行中、等待提交，便于取消与排查积压。
3. **后台执行。** 计算池处理热传递、数值统计等 CPU 工作。I/O 池处理数据库或文件访问，设置超时。两类工作互相隔离。调用模块的计算函数时只传快照，产出结果或失败信息，不直接写世界或触发游戏业务事件。
4. **回到服务器线程。** 在后续 tick 读取已完成的任务，逐个核对开服实例、状态版本和业务前置条件。超出本 tick 预算的结果留到后续 tick，并在实际应用时重新检查。禁止在服务器线程调用阻塞式 `get` 或 `join` 等待工作线程。
5. **提交与通知。** 模块合并结果，在服务器线程执行最终修改。仅对实际成功且需要通知的提交触发一次 Fabric 通知。过期、失败和取消不会产生成功事件。处理结果的监听器需要新任务时，重新经过容量检查。

### 调度接口与资源限制

需要并行时，由 `ltsxcore` 为每次开服创建独立的调度器。模块从本服运行时取得绑定自身身份的调度入口，不直接持有线程池。Scheduler 将按模块和执行池汇总的读数交给 Management，不开放任务闭包。以下为拟议操作，具体命名和参数留到实现阶段确定。

| 操作 | 预期行为 |
|---|---|
| `submitCompute` | 接收不可变输入、计算函数和主线程结果处理逻辑。可携带区域或批次标识，供模块识别可合并的工作 |
| `submitIo` | 独立提交有超时的读写请求。可能产生外部副作用时附操作 ID，明确幂等与失败处理 |
| `cancel` | 尝试移除排队任务，通知运行中任务协作退出。尚未写回的结果可作废。已进入提交阶段则报告无法取消 |
| 状态与指标 | 按模块和执行池记录等待数、运行数、待提交数、排队与执行耗时、拒绝、取消、失败和过期数 |

- **容量与公平性。** 计算池、I/O 池和完成队列都设置上限。限制各模块在途任务和快照大小，按模块轮流处理完成结果。为采样和写回分别设置每 tick 的数量与耗时预算。工作批次必须足够小，避免一项工作耗尽整轮预算。
- **过载。** 队列满时立即返回繁忙。可替换的热力采样按区域合并，尚未接受的重要写入由业务方持久记录或明确返回失败。禁止用 `CallerRunsPolicy` 把重任务退回服务器线程，参见 [Java 25 线程池拒绝策略](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html)。
- **权限与外部写入。** `ActionContext` 在原调用结束后失效。延迟的受保护操作必须定义可信的继续执行条件，重新检查会话、权限和业务状态。未定义条件时保持同步或拒绝。取消与超时无法撤销已发生的数据库写入，结果未知时按操作 ID 对账，禁止盲目重试。
- **暂停和停服。** 暂停期间不能依赖 tick 消费结果。停服时按[公共基础设施的关闭顺序](#公共基础设施的管理)拒绝普通任务、取消未提交计算并隔离过期结果。原版存档随对象收尾，数据库最终事务限时处理，随后关闭执行池。关闭不依赖下一 tick，未确认的外部写入按业务记录恢复。

### Logica 热力计算示例

Fabric 26.1 的 [ServerTickEvents](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-lifecycle-events-v1/src/main/java/net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents.java) 给出了在 `END_LEVEL_TICK` 启动异步计算的时机。这里选用每个维度的 tick 末尾采样，在后续 `START_LEVEL_TICK` 处理已完成的结果。计算可以跨越多个 tick。

| 时机 | Logica 的动作 |
|---|---|
| 第 N 轮采样 | 只采集活动区段和已加载的邻接边界。读取温度、材质和必要的机械状态，记录维度、区块代次与状态版本 |
| 并行计算 | 各分区从同一轮快照读取，分别输出温度变化和候选相变。每条跨区边界只计算一次交换量，记录两侧等量反向的热量变化，工作线程不修改共享世界 |
| 后续 tick 校验 | 收齐同一批次所需结果后按固定顺序合并。复核边界两侧版本。任一侧已卸载或发生冲突时，舍弃相关交换并重新采样，禁止只提交一侧 |
| 提交后 | 实际修改温度、相变和点燃状态。按区段或批次触发变化通知，避免每个方块每 tick 都广播。若上一轮尚未完成，合并待采样区域，不重复排入相同计算 |

### Scheduler 后续验收

以下用例随相应能力验收。仅启用 I/O 时验证有界排队、拒绝、停服和写入恢复。引入计算池时补测执行池隔离和计算正确性。记录固定输入、机器配置、并发度、队列上限和每 tick 预算。用相同世界与负载对比同步和并行版本，观察服务器 tick 耗时的中位数、P95、P99、结果延迟与内存峰值。启用前先确定目标负载和可接受的 tick、结果延迟与内存预算。只有结果正确、各项预算达标、目标瓶颈确有改善时，才启用并行路径。若耗时集中在采样或提交，优先优化对应阶段。

| 编号 | 场景 | 通过条件 |
|---|---|---|
| T1 | 刻意让计算跨过多个 tick，记录采样、计算、提交和事件线程 | 服务器继续运行。后台只处理快照，写回和业务通知在服务器线程且顺序正确 |
| T2 | 阻塞测试 I/O，另提交独立计算，再分别压满两个池 | 两类任务互不占用对方的线程。队列有界，超量请求明确返回繁忙，主线程不代跑 |
| T3 | 单个模块制造大量结果，另一个模块持续提交小任务 | 完成队列受限，每 tick 按配置处理，其他模块仍能推进。指标能定位等待和拒绝来源 |
| T4 | 任务完成前卸载并重载区块、改动方块、重连玩家或撤销权限 | 过期或无权的结果禁止写回，无成功通知。同一 UUID 不能继承旧操作 |
| T5 | 分别取消等待、运行和等待提交的任务，另测计算异常 | 取消后无游戏写入，异常可定位，完成空间得到释放。后续任务仍可执行 |
| T6 | 模拟服务器暂停、带任务停服和同一进程重新开服 | 积压受控，停服无无限等待。旧结果和监听器不能影响新服务器 |
| T7 | 用固定输入对比同步与并行热力结果，打乱完成顺序并制造边界冲突 | 在预定数值误差内与同步基准一致。边界不重复计算、不单边写入，成功批次只通知一次 |
| T8 | 模拟外部写入成功但响应超时，重启后恢复 | 通过操作 ID 查明结果，不重复扣款或发奖。无法确认时保留待核对记录 |

## 网络与分端

第一阶段步骤 4.4–4.6 接入发行握手和聊天通信。Networking 统一管理复用的编解码、方向、通道归属、流量限制与调度，向 Management 提供分模块统计。业务模块仍可直接使用 Fabric 网络 API。游戏内管理查询和写操作复用 Networking 的消息与连接机制。服务器端 Management 负责查询授权和操作分发，GUI 负责交互和展示。客户端只能收到允许查看的数据和操作回执。直接调用、Service 和 Fabric Event 都不会自动跨越客户端与服务器边界。

**网络实施顺序。** [P1 步骤 4.4–4.6](LTSXCORE-P1.md#步骤-44-至-46-networking) 保留原版直发，已完成逐连接协议校验并记录[直发基线](LTSXCORE-P1.md#步骤-44-至-46-验证记录)。后续独立验证紧凑索引、小包聚合，再验证全连接传输和 Zstd，最后单独评估[延迟区块缓存](TODO-DCC.md)。GUI 与管理写操作仍按原阶段推进。


- **注册。** 按 [Fabric 26.1 PayloadTypeRegistry](https://maven.fabricmc.net/docs/fabric-api-0.144.0%2B26.1/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) 区分配置和游戏阶段，以及发往服务端和客户端的方向。通信双方使用同一发行组合的必需消息定义，专用服务器不加载客户端处理器。
- **授权。** 服务器根据真实连接确定玩家，核验会话、大小、频率、当前状态与业务权限。客户端传来的身份、权限布尔值或物品描述不充当授权凭据。
- **一致性。** 发行标识或必要协议不符，在进入业务会话前拒绝并记录差异。不提供跨版本协商或旧消息转换。
- **性能。** 首先测量直发时的流量、延迟与处理成本。确需批量或分片时限制累计大小、数量和超时，按会话隔离。断线清理并拒绝过期消息。

## Grafana 与游戏内开发人员 GUI

**后续接入顺序。** 先验证第一阶段的命令与只读快照。需要历史趋势时增加指标导出和 Grafana。第四阶段复用 Networking 接入游戏内只读开发人员 GUI。管理写操作单独上线，不能因面板接入自动获得执行权。

```mermaid
flowchart TD
    Modules["模块与 Lifecycle"] -->|健康、指标与生命周期| M["Management"]
    Registry["Service Registry"] -->|类型、提供方与已绑定模块| M
    Infra["Database / Scheduler / Storage / Networking"] --> M
    M --> Q["不可变状态与指标快照"]
    Q --> C["已授权的命令和 GUI 查询"]
    Q --> X["只读指标导出"]
    P["Prometheus"] -->|定期拉取| X
    G["Grafana"] -->|查询历史指标| P
    A["后续管理命令 / GUI / 已认证外部管理端"] --> W["Management Actions"]
    W --> V["核验来源、权限、目标状态和请求 ID"]
    V -->|允许| H["所属模块或基础设施执行"]
    V -->|拒绝| L["审计与回执"]
    H --> L
    H -->|更新状态和指标| M
```

### 外部监控

1. **导出。** 在受控网络启用只读 `/metrics`。导出器只读当前服务器最新的脱敏快照，按清单允许的指标导出。禁止由采集请求执行模块方法、等待服务器线程、扫描世界或访问服务实例。监控组件不可达时，命令、游戏逻辑和本服查询仍可用。
2. **采集。** [Prometheus 通过 HTTP 定期拉取指标](https://prometheus.io/docs/introduction/overview/)，保存时间序列。分别提供快照生成时间、Gauge 最后有效采样时间和可用状态，区分采集端失联、游戏暂停和样本过期。限制采集来源，监控端点不对公网开放，参见 [Prometheus 安全模型](https://prometheus.io/docs/operating/security/)。
3. **展示。** 在 [Grafana 的 Prometheus 数据源](https://grafana.com/docs/grafana/latest/datasources/prometheus/) 中配置查询。首屏显示实例、TPS、MSPT、内存和在线人数。按模块查看启动与健康状态、业务吞吐、任务积压、存储延迟和网络流量。尚未采集的项目显示缺失，不能用零代替。
4. **告警。** 根据基准负载设定持续时间与阈值。优先关注快照过期、持续降级、队列拒绝增加、存储失败和网络异常。重启时正确处理累计计数重置，不把两次开服的值直接相减。

导出时统一名称、单位和类型。例如 Assistant 的 `broadcasts_total` 可映射为 `ltsx_broadcasts_total{module="assistant"}`。标签只选模组、固定任务类别、方向等有限值。开服标识、玩家、区块坐标、请求 ID、错误文本和消息正文不作为标签。每种标签值组合会形成独立时间序列，参见 [Prometheus 指标命名与标签建议](https://prometheus.io/docs/practices/naming/)。

### 游戏内开发人员 GUI

GUI 的界面和渲染只在客户端加载，专服提供管理数据。业务模块通过 Management 登记信息，不需要分别实现面板网络协议。首版只读。

配置界面留到后续单独设计。可复用 P1 的字段类型、范围、说明和分类，按授权筛选可展示字段。元数据本身不授予查看配置值或提交修改的权限。若以后支持编辑，服务端仍须独立授权、校验、持久化并审计。

| 页面 | 读数与交互 |
|---|---|
| 概览 | 当前服务器、快照生成时间、性能和健康摘要。选择异常模块进入详情 |
| 模块与服务 | 查看依赖、启动情况、提供与已绑定的服务、业务指标及其新鲜度和脱敏错误。按模块切换到任务、存储或网络明细 |
| 公共资源 | 按执行池、存储用途或消息通道查找积压与错误，点选所属模块返回同一模块详情 |
| 诊断 | 查看可用范围内的错误摘要。操作记录单独授权，隐藏敏感参数 |

客户端通过 Networking 发送请求 ID、视图、筛选条件、分页参数与已知版本。服务器从连接识别玩家，按 `ltsx.core.inspect` 复核每次请求，限制频率和返回大小，只下发授权范围内的数据。返回开服标识、快照版本、时间和分页信息。客户端丢弃旧会话或过时的响应，翻页跨版本时重新取数。关闭界面后停止刷新，断线或失权后清除本地视图。

### 后续管理操作

**读写分开授权。** 管理命令、GUI 与将来的外部管理端共用 Management Actions。Grafana 只展示指标。其[原生面板动作](https://grafana.com/docs/grafana/latest/visualizations/panels-visualizations/configure-data-links/)支持基础的未认证请求，本方案不将其连接到高权限操作。外部写入需另设有身份认证和传输保护的管理入口，将运维身份映射到允许的动作与资源范围，不能冒充玩家或本机控制台。

1. **列出允许的操作。** 所属模块或基础设施显式登记动作 ID、目标范围、参数约束、执行权限、执行线程和结果定义。登记服务不会自动公开任何管理动作。只开放已声明操作，不暴露任意命令、反射调用、SQL 或完整配置写入。暂停某项模拟不等于卸载 Fabric 模组。
2. **校验。** 游戏内玩家通过 `ModulePermissions` 按动作检查，控制台与外部身份分别按明确策略授权。默认拒绝，执行点重新核对真实身份、目标开服标识、资源版本与参数，遵循[逐次授权原则](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)。例如查看热力指标不能授予 `ltsx.logica.heat.pause`。
3. **执行。** 按主体和请求 ID 去重。同一请求重试返回原进度或结果，内容不同则拒绝。改变世界的操作回到所属服务器线程。耗时操作返回受理结果，允许查询进度。执行前再次检查授权、会话与目标状态。对已经产生外部副作用的操作，按持久化凭据对账。
4. **反馈与审计。** 分别记录请求来源、操作者、目标、动作、脱敏参数摘要、时间、请求 ID 及结果，覆盖拒绝、失败和成功。结果区分已受理、完成、拒绝、失败和待核对。只有业务确认完成才更新为成功。

例如开发人员在 GUI 中发现 Logica 的热力队列积压，可以查看对应的 Scheduler 数据。后续若开放“暂停热力模拟”，由 Management 校验授权并分发给 Logica。Logica 停止提交新模拟，处理在途工作并确认暂停。无需变动服务绑定。即使热力模拟只在 Logica 内部使用，也能通过已声明的管理操作控制它。其他模块的任务继续运行，命令和 GUI 在下一份快照中看到相同状态。

### 后续接入验收

以下用例随对应能力实施，独立于第一阶段。Scheduler 本身的并行正确性仍按[多线程工作流程与 Scheduler](#多线程工作流程与-scheduler)验收。

| 编号 | 场景 | 通过条件 |
|---|---|---|
| R1 | 两个模块同时使用 Scheduler，按模块与执行池分别查询 | 同一批任务的归属、数量与等待状态一致。调整单个模块的预算不更改其他模块的预算 |
| R2 | 两个模块使用同名存储键，注入 I/O 延迟、写入失败和停服时未确认写入 | 逻辑写入可追溯到对应 I/O 任务，执行池与队列上限由 Scheduler 统一管理。命名空间隔离，连接池总量不重复计算，错误归属正确。恢复后按操作 ID 对账，没有重复提交 |
| R3 | 对不同通道发送相同大小的数据，再测试方向错误、限流和未接入统计的原生路径 | 已管理流量按模块、方向和通道正确统计，拒绝有原因。未统计的路径不伪造数据，正文不出现在指标里 |
| R4 | 让 Prometheus 抓取，核对命令和 Grafana 的同一采样记录，再模拟暂停、重启或断开监控 | 名称、单位和数值可对应。新鲜度和计数重置可识别。监控故障不阻塞服务器，导出端点没有写能力 |
| R5 | 在 GUI 翻页、乱序返回、撤权和重连，另测专服启动 | 同一版本与命令读数一致。过期数据不覆盖当前界面，越权查询被拒绝，专服不加载 GUI 类 |
| R6 | 只授予查询权，分别从命令、GUI 和外部入口请求暂停热力，再测试身份伪造、跨范围访问和过期版本 | 各入口均拒绝未授权或过期请求，无业务变更，有可追溯的拒绝记录 |
| R7 | 给指定操作授权，分别重试相同请求、改变参数重用 ID、排队后撤权 | 同一请求最多执行一次，参数冲突及撤权后尚未执行的请求被拒绝。受理与完成可区分，回执、状态和审计一致 |
