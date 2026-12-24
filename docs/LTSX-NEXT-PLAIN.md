# LTSX NEXT 总体方案（直白版）

> 适用范围：封闭生态 · 开发线 `26.1.x` · 默认 Minecraft Java 版 `26.1` · Fabric · Java 25 · 分支 `next`
>
> 本文基于 [LTSX-NEXT.md](LTSX-NEXT.md) 改写，保留全部架构原则、图表、技术细节和验收项，用更直白的话讲清楚，不改动原文档。

LTSX NEXT 只给 LTSX 自己管的专用服务器和配套客户端用。所有业务模组、运行环境、第三方模组和发版清单都由团队统一维护，整套东西一起编译、一起测试、一起上线。

[P0 步骤 1–8](LTSXCORE-P0.md#开发顺序) 已完成，具体结果看[玩家权限验证](LTSXCORE-P0.md#权限验证记录)、[原生命令验证](LTSXCORE-P0.md#原生命令验证记录)和[广播与事件验证](LTSXCORE-P0.md#广播与事件验证记录)。[32 项验收](LTSXCORE-P0-ACCEPTANCE.md)全部通过。主工程已移除测试代码和依赖，正式包在没有业务模组的情况下也能开服、联机、停服和重启。

一句话概括这套架构的开发思路：
每个模块都是一个正常的 Fabric 模组，代码按玩法分包，对外公开的 API 和内部实现打在同一个 JAR 里发出去。模块写代码时，直接用 Minecraft、Fabric 和自己声明过的依赖模组就行，业务对象也归自己管。需要给别人共用的本服实例，登记到 `Service Registry`；事情干完要广播通知别人，直接用 `Fabric Event`。`ltsxcore` 通过 `Management` 把整台服务器的运行状态和指标汇总起来，让命令、游戏内开发面板和外部监控看的是同一份数据。

### 快速导航

| 你想了解的问题 | 直接看这里 |
|---|---|
| 跑在什么环境里、游戏版本怎么定 | [封闭生态和版本要求](#封闭生态和版本要求) · [Fabric 平台和代码目录结构](#fabric-平台和代码目录结构) |
| 谁管什么、谁能改游戏逻辑 | [ltsxcore 和各模块怎么分工](#ltsxcore-和各模块怎么分工) · [模块开发规矩](#模块开发规矩) · [改原版机制和写 Mixin](#改原版机制和写-mixin) |
| 依赖怎么写、模块之间怎么调用 | [模块 API 怎么管、怎么调](#模块-api-怎么管怎么调) · [模块发现和开服停服流程](#模块发现和开服停服流程) · [模块之间怎么通信](#模块之间怎么通信) |
| 怎么统一看模块状态和服务器资源 | [Management 统一监控和管理](#management-统一监控和管理) · [公共基础设施怎么管](#公共基础设施怎么管) · [Grafana 和游戏内开发面板](#grafana-和游戏内开发面板) |
| 第一版做什么、怎么算验收通过 | [第一阶段要做的 API 清单](#第一阶段要做的-api-清单) · [权限和广播怎么管](#权限和广播怎么管) · [命令、玩家、配置和日志](#命令玩家配置和日志) · [存档和数据库怎么选](#存档和数据库怎么选) · [Database API 怎么用](#database-api-怎么用) · [分阶段开发路线](#分阶段开发路线) · [第一阶段验收清单](#第一阶段验收清单) |
| 后面怎么接机械动力、第三方模组和业务 | [机械动力和 Create-Fly 怎么接](#机械动力和-create-fly-怎么接) · [第三方模组怎么接](#第三方模组怎么接) · [游戏数据和执行规矩](#游戏数据和执行规矩) · [网络通信和分端](#网络通信和分端) |
| 什么时候上多线程、怎么安全改世界 | [多线程和 Scheduler 怎么用](#多线程和-scheduler-怎么用) |

---

## 封闭生态和版本要求

| 方面 | 怎么定 | 具体规矩 |
|---|---|---|
| 开发和测试版本 | 大线定在 `26.1.x`，当前死磕 **`26.1`** | 本地开发、拉依赖、CI、专服和联机测试全用 `26.1`。不用动态版本号，不自动升小补丁 |
| 正式服运行 | 只在 LTSX 自己管的专服上跑正式业务 | 发版清单写死服务端和客户端各自要装哪些文件。正式客户端不能自己开单人本地玩法；客户端连上来没通过清单核对，直接拦在外面不让进游戏 |
| 内部开发调试 | 本地专服、测试客户端、Probe 测试模组 | 单人内置服务器只在明确开启开发调试时用来测东西，权限规矩和专服一样，不能当正式模式发出去 |
| 依赖组合 | 每次发版只认固定的一套游戏、加载器、API、模组和配置 | 多装了清单外的模组、版本对不上、必需的服务没起来，或者关键 Mixin 注入失败，直接拦住不让上线并报原因。我们只保证团队选定这一套能跑通 |
| 接口改动 | 可以直接做不兼容修改，提供方和使用方一起改 | 不留旧接口别名、不搞新旧双协议、不兼容其他加载器。新项目开新档；正式服数据升级前必须先备份，并且验证能恢复 |

**关于“封闭”能防什么、防不了什么：**
正式服务端文件和配置只发到团队自己的机器上。部署时会核对发版清单和实际文件，开服时 `ltsxcore` 核对跑起来的模块和服务，客户端连接时核对发行标识和协议摘要。但要注意：固定版本和握手核对只能保证“组件没装错、没装漏”，防不住别人把服务端整套拷贝走自己搭私服。如果以后真要防拷贝运行，得单独做服务端身份验证，这里不默认已经有了。

**以后升 `26.1.x` 补丁怎么升：**
先建一份新的候选清单，在同一次改动里把构建工具、第三方模组、Mixin 注入点和客户端/服务端协议全部同步更新。等专服启动、客户端联机、权限和玩法回归全部测通，再整套切换过去。万一出问题要回退，直接换回上一版完整发行包加数据备份。

---

## ltsxcore 和各模块怎么分工

`ltsxcore` 就是底座，提供基础开发库和运行时管理。各个业务模块管好自己的玩法内容、规则和原版接入——方块、物品、配方、事件、渲染器、Mixin 都能自己注册。一个模块能不能脱离别的模组单跑，完全看它实际依赖了谁。

| 模块 / 角色 | 管什么 | 具体边界 |
|---|---|---|
| `ltsxcore` | 模块发现与启停、Service Registry、Management、权限、命令、配置、数据库、聊天、网络、原版存档和饰品 | 找出有哪些模块、协调开服和停服顺序、核对操作是谁发起的、对接 LuckPerms。P1 还计划接入世界生成框架和多世界管理，通用调度以后单独做 |
| [Hwei](HWEI-DESIGN.md)（规划） | LTSX 通用客户端表现框架，负责界面、HUD、绘图、模型、材质、动画和预览 | 先独立构建，随 LTSX 客户端一起交付。Core 决定玩家身上哪件饰品显示在哪个部位，没有 Hwei 也能画出基础模型。是否向社区发布等实际反馈再定 |
| Assistant | 广播、聊天业务、外观、音乐、界面 | 管广播权限检查、发消息和统计人数，发完后用 Fabric Event 发 `BroadcastSent` 通知；用 Core 的聊天组件显示业务卡片 |
| Logica | 热力、专精、符文 | 可以直接操作区块、物品和玩家，管专精服务、机器产热和奖励归谁的规则 |
| LogicB | 自研机械设备和多方块结构 | 直接依赖 Create-Fly，自己注册机器、方块实体、配方和渲染器；用到专精时去调 Logica 的服务 |
| LogicC 和 LogicD | 自研模组之间互相扩展 | LogicC 写基础机器，LogicD 直接继承、组合或调用 LogicC 里可访问的类，自己注册派生出来的机器 |
| LTSX Create | 跨模块共用的机械查询、上游加工通知、共用修复 | 真的有多个模块需要复用时才加这个模组。如果只是自己接转轴、做机器或调 Create-Fly 的类，根本不需要绕道它 |
| Distribution | 统一打包、分服务端/客户端装配、发版前检查 | 把各模组完整的 JAR 收齐，生成发版清单，检查有没有漏依赖、类重复、循环依赖 |

**业务归模块自己管，资源账本归核心统一记。**
拿热力系统举例：Logica 自己决定什么时候建 `HeatManager`、什么时候释放、地图怎么分区、温度怎么算。需要别人来查温度时，把实例登记成 `HeatService`；想知道现在有多少个活跃热力区，就上报个指标。这样 `ltsxcore` 就能在同一个模块详情页里同时展示服务绑定关系、热力指标和任务积压，完全不用核心去接管区块对象，也不用核心替每个方法做代理转发。

**看服务走 Management，拿服务走 `runtime.services()`，两码事别混在一起。**
模块写代码时，用 `runtime.services()` 登记和获取本服的服务对象。运维排查问题时，走 Management 看有哪些服务、谁提供的、谁绑定了。服务只需要登记一次，Management 快照里只存描述信息，不存活的对象。就算一个模块压根没对外提供服务，它也照样能上报自己的指标；同样，服务启动和调用也不需要等管理快照生成。

---

## Fabric 平台和代码目录结构

### 运行环境

- **本地开发：** 在根目录跑 `./gradlew runServer` 和 `./gradlew runClient` 就能把所有模组拉起来，运行目录分别是 `run/server/` 和 `run/client/`。开发用的存档配置和 `distribution/build/` 里的正式发版产物分开存放，互不干扰。
- **P0 交付边界：** `ltsxcore` 在一个业务模组都不装的情况下就能独立跑通。文档里提到的 Assistant、Probe、Logica、LogicB 都是示例角色或后续要做的业务。为了测核心而写的假服务、调用方和故障复现代码，只放在隔离的测试工程里，不要提前建正式业务工程。P0 交付时的正式仓库和发版包里不能留任何测试代码。
- **游戏和工具链：** 目标是 Minecraft `26.1`、JDK 25、Gradle、Fabric Loader、Fabric API，以及面向未混淆版本的 `net.fabricmc.fabric-loom`。按照 [Fabric 的 26.1 说明](https://fabricmc.net/2026/03/14/261.html) 直接使用官方原名。工程跑通后把 Gradle Wrapper、Loom、Loader、Fabric API 的版本号全部写死，不能拿第三方项目里的快照插件版本当发版锁定的版本。
- **权限系统：** 专服锁定使用 [LuckPerms 5.5.85](https://modrinth.com/plugin/luckperms/version/DzQPkkXY)，并单独装上 `fabric-permission-api-v1`。远程客户端不装这两个东西。所有给玩家用的 LTSX 命令都走核心的 `ModulePermissions` 去查 LuckPerms（下面简称 LP），只有明确允许才能执行。不是玩家发起的命令，走命令声明的控制台策略或者 Minecraft 原生最低权限等级。
- **机械动力：** 唯一认准 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly/tree/26.1)。正式用上以后锁定具体提交号以及服务端/客户端构建包，不为其他移植版、别的加载器或未知模组写兼容代码。第一阶段 `ltsxcore` 可以不装它，独立验收。

### 按功能分目录写代码

Java 根包名和 Gradle `group` 统一用服务器域名 `link.botwmcs`。核心包名是 `link.botwmcs.ltsxcore`，业务模块叫 `link.botwmcs.<modId>`（比如 `link.botwmcs.logica`）。Fabric 模组 ID、权限节点和命令前缀不变。

不再强制拆成 `mod/` 和 `minecraft/` 两层目录。同一个玩法的方块、方块实体和加工规则直接放进同一个功能包里就行；只有纯算法真的需要脱离 MC 单独做单元测试时，再抽出来。下面是示例目录，实际用到哪块再建哪块：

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

核心的工程名、目录名和 Fabric 模组 ID 统一叫 `ltsxcore`，打出来的包叫 `ltsxcore.jar`。所有业务模块都按同样的功能分包方式组织，`util/` 里只放确实被好几个功能共用的工具类，别什么都往里塞。

各目录能用什么、要注意什么：

| 代码放在哪 | 能直接用什么 | 必须注意 |
|---|---|---|
| `api/` | JDK、MC、Fabric、已声明依赖的其他模组 API 和可访问的实现类 | 公开出来的类型在目标端（服务端或客户端）必须能找到；注释里写明在哪个线程调、对象多久有效、能不能直接改。没有要公开的类就不建这个包 |
| 公共功能包 | MC、Fabric、模块自己的代码、已声明依赖的其他模块 API/实现、第三方模组 | 可以直接改原版数据和写玩法逻辑。绝对不能在公共类的方法签名、初始化或注入代码里碰客户端专属类 |
| `mixin/` | 原版类或已声明依赖的模组类 | 谁写的 Mixin 谁维护目标类和注入点。公共 Mixin 和客户端 Mixin 配置拆开写，标明跑在哪一端 |
| `src/client/` | 界面、模型、渲染、音频、客户端 Mixin，以及已声明的客户端实现 | 只给客户端用的公开接口放 `client/api/`，专服启动和运行路径绝对不能加载这里的类 |

### 对外接口怎么选参数和返回值类型

**核心和业务模块的 API 都可以直接用 MC 和 Fabric 的原生类型**，不用为了“解耦”瞎包一层壳。只有确实要表达新的业务含义，或者要存独立状态时，才新建类型。

| 常见场景 | 建议写法 | 使用注意 |
|---|---|---|
| Logica 查某处温度 | `HeatResult queryTemperature(ServerLevel level, BlockPos pos)` | 必须在对应服务器线程里查；返回值要分清“正常读数 / 区块没加载 / 数据还没好”。0 度是正常读数，查询绝对不能顺手把区块加载出来 |
| Logica 加减热量 | `addHeat(ServerLevel level, BlockPos pos, double amount)` | 改之前先查世界、区块和参数合不合法，不对就直接失败不动状态。热量单位和玩法规则全由 Logica 说了算 |
| 在线专精与离线数据 | 在线操作直接传 `ServerPlayer`，落盘存数据按 UUID 索引 | `ServerPlayer` 只在这次调用里有效，别长期攥在手里；UUID 只是标识，不能拿来当权限凭证 |
| 原生物品和机械设备 | 直接用 `ItemStack`、`BlockState`，需要时也可以用 `KineticBlockEntity` | 写清楚会不会直接改调用方传进来的对象。如果只是读个数值，直接返回快照，别让调用方去管方块实体的生命周期 |
| 纯计算、配置、跨线程任务 | 值对象、基本类型、不可变快照 | 按需用纯 Java 类型。后台线程绝对不能碰实时的世界、玩家或背包 |

同步调用时直接传原生游戏对象没问题。但如果要把一个位置存下来以后用，记住维度标识 + 不可变的 `BlockPos`，千万别存调用方会反复复用的可变坐标（`MutableBlockPos`）。只要跨越了一次回调的时间，用之前就必须重新确认服务器还在不在、玩家连接断没断、区块卸没卸载。走网络发包和写存档时，只传稳定的基础数据。

### 每个模组自己打包自己的 API

`api/` 里放的是推荐给别人用的接口、值对象、事件和权限节点常量。它们跟着模组本体一起编译、打进同一个 JAR、一起升级。每个模组只出一个运行时 JAR，打包时绝不把几个模组的 API 混打成一个大包。

| 运行时 JAR | 包里带了什么 | 依赖关系示例 |
|---|---|---|
| `ltsxcore.jar` | 第一阶段计划的 13 组基础 API、服务注册表、管理查询和平台实现 | 第一阶段不包含通用事件总线、具体业务、外部监控服务或开发面板 GUI |
| `assistant.jar` | `BroadcastService`、`BroadcastSentCallback`、`BroadcastSent`、广播权限常量，以及 Assistant 自己的实现和资源 | 依赖 `ltsxcore` |
| `probe.jar` | 纯测试用的命令和监听器 | 依赖 `ltsxcore` 和 Assistant，不自己复制一份广播接口或事件类 |
| `logica.jar` | `MasteryService`、`MasteryLevelUpEvent`、专精实现和它自己的玩法内容 | 后续阶段加入；要发广播就声明依赖 Assistant |
| `logicb.jar` | LogicB 自己的机器、资源，以及按需公开的 API | 直接依赖 Create-Fly；要查专精就声明依赖 Logica |

P1 联查测试中，Assistant 把公开的频道行类放在自己的 `api/` 里一起打包，Probe 直接引用它。表构造类留在各自模块里。SQLite 运行库只随专服交付，装配时检查平台、版本和文件摘要，不把生成的数据库发给客户端。

### 构建、打包和分端装配流程

1. **编译：** 用到哪个模组，就在 Gradle 里直接声明对应的工程或固定版本 JAR。公共代码和客户端代码分开编译。检查公开方法里的参数、返回值、泛型、注解和父类在目标端能不能正常解析，公共 API 里不准混进客户端专属类。
2. **打包：** 每个模块把自己的类、入口、`fabric.mod.json` 和资源打进自己的 JAR。依赖的别的模组单独发，不能用 shadow/jar-in-jar 把别人的类塞进自己包里。同一套发版包里，每个 LTSX 类只能有一份定义。
3. **装配：** `distribution` 从同一个源码提交里收集服务端和客户端各自要用的完整 JAR 以及锁定的第三方模组，生成发行标识和发版清单，记下每个模组的 ID、版本、文件摘要、配置和适用端，并从 Fabric 元数据汇总前置依赖。Probe 只装进测试清单，绝不进正式清单。
4. **校验：** 按服务端和客户端分别核对 Gradle 依赖、Fabric 元数据和实际文件，并对照编译产物检查 JAR 里的 API 类。只要出现漏写前置、缺包或缺 API 类、类重复、循环依赖，直接打断构建不让发版。改了接口或实现后，必须在同一次构建里把受影响的模块一起重新编译、跑回归。

---

## 模块 API 怎么管、怎么调

核心和业务模组要给别人提供新接口，或者改已有接口，都按[公共 API 设计规范](LTSX-API-DESIGN.md)来。先写清谁来调、在哪一端调、什么时候失效，再用[验收清单](LTSX-API-DESIGN.md#变更与验收清单)检查调用方有没有一起改。

### 只要用到了别人的类，就得声明依赖它的模组

**哪怕你只引用了别的模组里的一个接口或事件类，也必须老老实实把它声明成前置模组。**
具体做法：Gradle 里引对应工程或制品，按 [Fabric 的依赖声明规则](https://docs.fabricmc.net/develop/loader/fabric-mod-json) 把对方的模组 ID 写进 `fabric.mod.json` 的 `depends`，并在对应端的发版清单里把对方装上。只在客户端用的类和依赖就留在客户端。只要代码里直接引了谁，就显式声明谁，不能指望靠第三个模组顺带传进来。

**对外方法签名里出现什么类型，调用方就得跟着依赖什么模组。**
举个例子：如果 LTSX Create 提供的查询方法只收 `ServerLevel` 和 `BlockPos`、返回读数快照，那调用方只需要声明依赖 LTSX Create 就行。但如果方法签名改成直接收 Create-Fly 的 `KineticBlockEntity`，那调用这个方法的模块也必须同时声明依赖 `create`。反过来，如果只是方法内部实现用到了上游类，外面签名没露出来，那就由实现方自己声明依赖即可。`ltsxcore` 的权限接口也是同理，对外绝不露出 LuckPerms 的类型。

| 使用场景 | 调用方要声明的直接前置 | 启动和运行时的表现 |
|---|---|---|
| Probe 监听广播完成，或引用广播权限常量 | Assistant | 常量在 `assistant.jar` 里。Probe 开服时拿到本服的 `BroadcastService`，直接订阅它上面的 Fabric Event |
| LogicB 通过 `MasteryService` 查专精 | Logica | 加载 `logica.jar` 后，在 `onReady` 绑定服务实例 |
| LogicD 继承 LogicC 的机器，或调它的实现类 | LogicC | 直接用可访问的类和方法，派生方块自己独立注册 |
| LogicB 继承 Create-Fly 的方块 | `create` | 用锁定版本的 Create-Fly，在原生注册阶段直接接入 |

> 上表只列了业务前置。用到 `ltsxcore` 基础 API 的模块，同样要直接声明 `ltsxcore`。
>
> 三者各管各的：`fabric.mod.json` 管模组加载前置；发版清单锁死两端实际要发的文件；消费方在 `onReady` 调 `require` 表示“开服时我必须拿到这个本服实例”。清单里不用再手工维护一张服务依赖表。如果缺模组，在部署或加载阶段就会报错；如果模组在、类也在，但没把服务实例注册出来，则在服务绑定阶段报错。

### 依赖方向和事件归谁定义

**谁定义事件类，谁就是被依赖的那一方。** 只要选对了事件归属，两个模块完全可以互相通信，同时还能把依赖方向死死控制在单向。构建工具会扫描所有依赖（包括只引了接口、值对象或事件的依赖），一旦查出循环依赖，直接报错并打出完整环路。

举个实际例子：LogicD 继承了 LogicC 的 `BaseMachineBlock` 和 `BaseMachineBlockEntity`，所以目前是 `LogicD → LogicC`。现在 LogicD 的机器加工完，想通知 LogicC 记统计，怎么办？
由 LogicC 在自己的 `api/` 里定义好加工完成回调和一个全局 Fabric Event。LogicD 提交产物后去触发这个事件，把当前服务器以及包含机器 ID、维度、不可变 `BlockPos`、产量的记录传进去。LogicC 收到回调后按服务器找到自己的统计实例去记账。这样 LogicC 从头到尾不需要 import LogicD 的任何类，依赖方向依然干干净净地保持 `LogicD → LogicC`。

只有真的遇到“一个共用类型放现有哪个模块里都不合适”的情况，才单独评估要不要为它新拆一个模组。

### 服务从注册到调用的全过程

拿 LogicB 调 Logica 的本服专精管理器来走一遍流程。Logica 可以直接把现有的管理器按接口（或具体类）登记进 Service Registry。注册表按“当前服务器 + 服务类型”存好实例引用、是谁提供的、以及谁绑定了它。Management 绑定完以后只去读描述信息，真正的业务调用走的是 LogicB 自己手里绑好的那个对象引用。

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

1. **编译和加载阶段：** Logica 在 `api/` 定义 `MasteryService`，在 `mastery/` 写实现，一起打进 `logica.jar`。LogicB 不管引用接口还是直接引用 `MasteryManager`，都要声明 Logica 为前置（优先引接口，少耦合内部细节）。
2. **开服阶段：** Logica 在 `onStart` 里建好管理器，调用 `register(MasteryService.class, manager)`。核心会校验登记来源和类型对不对。等所有模块的 `onStart` 都跑完，注册表冻结，LogicB 在 `onReady` 里调用 `require(MasteryService.class)` 拿实例。要是拿不到必需的服务，直接中止本次开服。
3. **正常运行阶段：** LogicB 直接拿手里绑好的对象调方法。不用每次去找 Logica、不用每 tick 查注册表、不用搞序列化，也不用让 `ltsxcore` 给每个业务写转发方法。如果是玩家触发的受保护操作，把本次的身份上下文传过去，执行点再复核一次权限就行。
4. **停服阶段：** 核心先拒掉新请求，让本次开服的访问上下文作废。LogicB 松开手里的引用，Logica 关掉自己建的管理器和本服事件。注册表清掉绑定记录，但不会替模块重复销毁实例。旧服务对象之后再被调用就直接拒绝。

---

## 第一阶段要做的 API 清单

第一阶段计划交付 **13 组公共 API**。P0 提供模块与生命周期、服务注册表、权限和命令。P1 到步骤 6.2 已增加配置、数据库、只读管理、聊天、网络、原版存档和 Trinkets 饰品。接下来做世界生成框架和多世界管理。业务事件直接用 Fabric Event。通用 Scheduler、监控导出、管理 GUI 和通用管理写入口留到后续。

### 原先 11 组 API 留哪些、砍哪些

以前设想的 11 组 API 逐个过了一遍，能直接用原版和 Fabric 的就绝不重复造轮子；同时把原来散在各处的运行状态、指标和查询授权统一收进新的 `Management`（详细见 [Management 统一监控和管理](#management-统一监控和管理)）：

| 原分组 | 去留决定 | 为什么这么定 / 用什么替代 |
|---|---|---|
| Module | 保留 | 用 `ltsx:module` 入口收集声明并核对身份。模组 ID、版本直接从 Fabric 元数据读，不再另写一套模块描述文件 |
| Lifecycle | 并入 Module | 核心按阶段统一调启动、就绪、停止、清理回调。业务对象自己什么时候建、怎么关，归模块全权负责 |
| Service | 保留 Service Registry | 模块登记本服共享实例，核心把关唯一性和必需绑定。服务清单和绑定情况统一从 Management 查 |
| Event | 砍掉，直接用 Fabric Event | 哪个模块的事就由哪个模块定义回调、拿事件对象、决定何时触发。公共工具只抽重复代码，核心不管监听器列表 |
| Permission | 保留 | 用 `PermissionRegistration` 登记节点，执行时用 `ModulePermissions` 按当前会话、LP 上下文和来源策略查权 |
| Command | 缩减范围 | 核心只管 `/ltsx` 根路径、子路径归谁、以及签发可信的操作来源。具体命令树、参数解析、补全和回执，全用原生 Brigadier 和命令来源 |
| Message | 砍掉独立 API | 直接用原生 `Component`、命令来源反馈方法和玩家发消息方法。广播权限和投递逻辑归 Assistant 自己管 |
| Player | 砍掉包装类 | 直接用 `ServerPlayer`。涉及受保护的操作时，照常在执行点复核发起者和会话 |
| Server | 砍掉包装类 | 直接用本次开服的 `MinecraftServer` 和 `PlayerList` 去查。需要固定一份收件人名单的模块自己当场拷快照 |
| Config | 声明式配置 | 模块写好字段、分类、范围、默认值和业务规则。核心读这些声明，负责管理实例、检查内容、生成文件和存盘 |
| Logger | 砍掉独立 API | 模块直接用 SLF4J，名字取自己的模组 ID。核心记录自己经手的注册、绑定、授权和配置故障 |

### 第一阶段分批交付（P0 和 P1）

动手写 P0 代码时配合看 [ltsxcore P0 开发方案](LTSXCORE-P0.md)，里面有详细的[开发顺序](LTSXCORE-P0.md#开发顺序)、[工程结构](LTSXCORE-P0.md#工程结构与交付)、4 组接口调用约定和 [32 项验收对照](LTSXCORE-P0.md#p0-用例对照)。

- **P0：** 跑通模块启动、服务绑定和端到端广播（原生 Fabric Event 用例 `E1–E5` 跟着 P0 一起测）。
- **P1** 在同一套运行时上补齐 Config、Database API、Management、客户端聊天与服务端投递、Networking 和 4 条管理查询命令。步骤 6.1 已加上原版存档。步骤 6.2 已支持饰品。步骤 6.3–6.4 的两组入口还是草案。M8 最终核对 13 组 API 的打包。

两批都要过下面表里的验收项（详细用例见[第一阶段验收清单](#第一阶段验收清单)）：

| 批次 | API | 最基本要提供的操作 | 规矩和限制 | 对应验收项 |
|---|---|---|---|---|
| P0 | Module 与 Lifecycle | `LtsxModule.register(registration)`、`onStart(server, runtime)`、`onReady()`、`onStopping()`、`onStop()` | 核心控阶段，模块自己建和清本服实例 | M1–M7、M9–M10、G1–G3、S5 |
| P0 | Service Registry | `services().register(type, instance)`、`services().require(type)` | 同一服务器每种服务只能有一个提供方；先登记后绑定，不依赖 Management | S1–S5 |
| P0 | Permission | `registration.permissions().register(node, description)`，运行时用 `runtime.permissions()` 的 `check` 和 `checkPolicy` | 玩家一律查 LP；跨模块受保护操作按原始发起者复核策略 | A1–A8、G2 |
| P0 | Command | `command(path, policy, build)` 挂原生子树，执行时拿 `ActionContext` | 直接用原生参数和回执；授权、帮助、补全用同一套策略 | C1、C3、A7–A8、S1 |
| P1 | Config | `request(key, type, defaults)`、`value()`、`update(next)` | 一个文件可放多个字段和多层分类。核心分模块管理，整份通过才生效 | [F1–F3](LTSXCORE-P1.md#config-专项验收) |
| P1 | Database API | `database()`、`request`、`requireRead`、`requireReadWrite`、`query`、`execute`、`transaction` | 模块声明表和初始行，核心管理同一 SQLite 库。支持类型化操作、参数化 SQL 和按表授权的跨模块访问 | [DB1–DB12](LTSXCORE-P1.md#database-api-专项验收) |
| P1 | Management | 模块用 `management()` 调 `health`、`counter`、`gauge`；查询方用 `snapshot` | 模块只能报自己的健康和指标；核心按来源鉴权，返回只读快照 | D1–D11、C2 |
| P1 | Chat | 服务端通过 `runtime.chat()` 定向投递和更新。客户端用 `LtsxClient.chat()` [添加消息和卡片](../modules/README.md#添加与修改消息)，用 `registration.chat().registerSuggestion` [注册补全](../modules/README.md#注册聊天补全) | 消息可用原版 `ChatType.Bound` 装饰，模块负责业务操作。普通聊天支持 `&` 补全和富文本预览，`/` 命令沿用原版补全 | [CH1–CH18](LTSXCORE-P1.md#聊天专项验收) |
| P1 | Networking | [声明通道](../modules/README.md#网络通信)，通过 `runtime.networking()` 收发 | 管理连接、方向、限额、分发与按模块统计 | [N1–N8](LTSXCORE-P1.md#networking-专项验收) |
| P1 · 6.1 | Storage | `registration.storage()` 声明，`onStart` 用 [`runtime.storage().bind(key)`](../modules/README.md#原版对象存档) 绑定 | 绑定原版存档，跨模块调用复用 Service Registry，无表也能保存 | [ST1–ST8](LTSXCORE-P1.md#storage-专项验收) |
| P1 · 6.2 | [Accessory](LTSXCORE-P1.md#步骤-62-验证记录) | `registration.accessories()`、`runtime.accessories()`，客户端通过 `LtsxClient` 接入 | 玩家和指定生物都能佩戴饰品。模块可以共用戒指位、新增槽位，或按等级和转生进度增减数量。Trinkets 负责保存和同步装备 | [TR1–TR6](LTSXCORE-P1.md#accessory-专项验收) |
| P1 · 6.3 | WorldGen | `registration.worldgen()` | 可选预设、内容与生成器扩展，支持各维度和模块自定义实现 | [WG1–WG8](LTSXCORE-P1.md#worldgen-专项验收) |
| P1 · 6.4 | Dimension | `registration.dimensions()`、`runtime.dimensions()` | 多世界目录、动态装卸、传送和受保护的存档操作 | [DIM1–DIM8](LTSXCORE-P1.md#dimension-专项验收) |

客户端在 Fabric `onInitializeClient()` 内调用一次 [LtsxClient.register](../modules/README.md#客户端接入)，按模块登记扩展。运行时通过 `LtsxClient.current()` 获取当前 Play 会话的 `ClientRuntime`，断线或重新配置后旧上下文失效。服务端命令、网络与卡片回调传递同一来源的 `ActionContext`，由最终业务提供方复核。

三个时间点的使用方式记住就行：
- **声明时**通过 `ModuleRegistration` 登记生命周期回调、权限节点、命令、网络通道、存档类型和饰品。步骤 6.3–6.4 还会收集生成器和固定维度定义。生成器要在创建世界前登记。模块身份由核心直接从 Fabric 入口拿，不用自己报。
- **开服时**通过 `ModuleRuntime` 拿到绑定自己身份的 `services()`、`permissions()`，P1 增加 `config()`、`database()`、`management()`、`chat()` 和 `networking()`。在 `onStart` 建对象、登记服务、表、指标和网络接收器，在 `onReady` 绑定其他模块的服务和授权表，挂本服监听器。
- **跑命令时：** 直接从 Brigadier 的 `CommandContext<CommandSourceStack>` 拿参数；要跨模块鉴权时传本次签发的 `ActionContext`。它只负责证明“这操作是谁在这次请求里发起的”，不去包装玩家、参数或消息回执。

---

## 模块发现和开服停服流程

### 原生注册归原生，核心声明归核心

模组加载时，方块、物品、方块实体、数据组件、客户端渲染器这些东西，照常走 Fabric 或目标模组规定的原生入口去注册。**原生注册绝不等 `onStart`，也不能指望本服 Service 这时候已经有了。** 只有需要用到 `ltsxcore` 声明和生命周期管理的模组，才额外配一个 `ltsx:module` 入口。

`ltsxcore` 收集声明就干三件事：
1. **找模块：** `ltsxcore` 在 Fabric 的 `main` 入口装好平台回调，用 Loader 的 `getEntrypointContainers` 扫出所有 `ltsx:module` 入口及其所属模组，再跟当前端的发版清单核对。纯原生模组可以不写 `ltsx:module`，它们依然受发版清单和 Fabric 校验。模块 ID、名称、版本直接读 `fabric.mod.json`。扫出来的顺序不能当业务依赖顺序用。
2. **收声明：** 用核心生命周期的模组，每个只声明一个公共的 `ltsx:module` 入口。入口构造函数不能有副作用，声明阶段也不能建本服管理器或碰在线玩家。
3. **冻声明：** 核对模块身份、权限节点归属和命令路径。全部收齐后，再查一遍每条玩家命令引用的权限节点是不是都登记过了（允许引用别的模块登记的节点）。但凡有一处报错，报清冲突并整批作废。注意原生注册一旦做了没法靠清服务表回滚，遇上不可恢复的注册错误就直接终止启动。以后重建命令树只读这份冻结声明；而服务和指标则是每次开服重新登记。

### 每次开服都是独立的一套运行时

| 阶段 | `ltsxcore` 干什么 | 模块要守的规矩 |
|---|---|---|
| 准备开服 | 给当前 `MinecraftServer` 分一个唯一的开服标识，建空的服务注册表，查 LP 和清单（P1 顺便初始化管理目录和配置） | 不能抓着上一次开服的对象不放 |
| `onStart` | 确认 LP 就绪，P1 先读取核心配置，再给模块发放各自的入口，记录启动耗时 | 创建本模块的实例，登记共享服务。P1 可请求配置、声明自己的表和初始行、上报健康和声明指标。此时不能绑定别人的服务或表 |
| `onReady` | 所有模块启动后冻结服务登记、表声明和指标定义，校验并记录绑定关系 | 绑定服务，取得其他模块授权的表，注册本服监听器。此时不能读写数据库或发起业务调用 |
| 正常运行 | 绑定完成后按需执行建表与迁移事务。成功后开放业务入口，交付数据库结果并发布管理快照。快照失败不阻断业务 | 异步提交数据库请求，在所属线程操作游戏状态、更新指标和触发 Fabric Event |
| `onStopping` | 停止普通业务和管理写入，拒绝新数据库请求，仅给当前收尾模块保留最终写入，限时处理已受理操作 | 停止发布事件，解除跨模块引用，按约定提交最后一次保存 |
| `onStop` | 回滚未提交事务，释放连接和数据库线程，撤销所有句柄，逆序调用清理回调，清除本服记录和快照 | 模块只关闭自己创建的实例，释放监听器和资源。重复清理安全 |

**如果开服半路失败怎么办？**
只要模块创建、绑定或必需的数据库初始化失败，业务入口绝不放开。核心先拦住后续绑定和发布，然后把**所有进过 `onStart` 的模块**（包括初始化一半挂掉的那个）按逆序调一遍 `onStop`。开服失败时，不要求模块保存还没就绪的业务数据。清理过程中如果某个模块抛异常，记下日志继续清后面的，绝不半途而废。启动日志里只留脱敏后的失败阶段、模块名和原因，严禁把这次残余的状态带到下一次开服。

服务器启停挂在 [Fabric 26.1 的服务器生命周期回调](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-lifecycle-events-v1/src/main/java/net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents.java) 上。按 [LuckPermsProvider 的就绪要求](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/LuckPermsProvider.java)，千万别在静态初始化或发现模块时去拿 LP 实例。要拿目标构建实测回调顺序，选在“LP 已经有机会初始化完、但业务入口还没开放”的节点去校验。LP 没装、版本不对、还没就绪，或者模块启动/绑定失败，一律中止开服、逆序清理并报原因，严禁卡住游戏主线程干等。

正式客户端不装 LP。`ltsxcore.jar` 只在服务端启动路径里核对 LP，远程客户端不能加载任何 LP 的类。本地开发如果开了内置服务器，照样要过这套检查。

---

## 模块之间怎么通信

### 三种方式怎么选

| 你想干什么 | 用哪种方式 | 谁决定发给谁 | 例子 |
|---|---|---|---|
| 目标很明确，要复用算法、注册项、方块或基类 | 直接 Java 调用、组合或继承 | 调用方写代码编译时就定了 | LogicD 继承 LogicC 的机器；LogicB 继承 Create-Fly 方块 |
| 要拿当前服务器里的共享实例去查状态或干活 | Service Registry | 消费方按类型要，`ltsxcore` 给本服提供方的实例 | LogicB 查玩家专精；Assistant 提供广播 |
| 某件事已经干完了，广播一声让关心的人自己看着办 | Fabric Event | 订阅方自己来听，发布方不管有谁听 | 专精升级后，任务、成就、聊天各自响应 |

**能直接调就直接调。** 手里已经有对象、调无状态工具，或者就是要复用具体实现，直接调 Java 方法就行，别动不动就套接口、注册服务、发事件。想让指定模块干一件事并拿结果，直接调对方对象或绑定好的服务。第一阶段不做“定向事件”。

**Service Registry 只放需要对外共享的本服对象。** 注册表按“当前服务器 + 类型”找对象，传接口或具体类都行。只在模块内部用的管理器，通过所属模块上报监控指标就行，不用为了展示特意注册成服务；就算一个模块零共享服务，Management 目录里也照样有它的信息。用服务的模块要直接声明依赖类型所在的模组。

| 公开方法 | 什么时候调 | 干什么用 |
|---|---|---|
| `register(type, instance)` | `onStart` | 提供方把自己建好的本服对象登记上去。核心会查类型和归属，同一类型被登记两次直接报双方名字并中止开服 |
| `require(type)` | `onReady` | 拿到本服已登记的对象。要是没找到，报出调用方和缺的类型，直接中止开服 |

第一阶段发版组合是固定的，所以只提供“必须存在”的 `require`。等以后真出现“模组必装，但这个服可以不建该实例”的可选玩法，再考虑加 `find(type)`。创建或绑定失败必须报错并中止开服。

[P0 步骤 4](LTSXCORE-P0.md#服务注册表) 已经按每次开服隔离做好了注册表：模块只能在自己的启动回调里操作，不准在后台线程用，也不准借别人的入口用。全部就绪后，业务代码直接调手里绑好的引用，不再查表也不支持运行时热替换。停服或回滚时清掉引用和绑定记录。提供方自己管对象的创建、销毁，以及被调用时的服务器/生命周期/业务校验。P1 的 Management 只读[服务描述](#服务和-management-的边界)，不攥业务实例，也不插手绑定和每次调用。

**这三种方式可以混在同一台机器里用：** 比如 LogicB 的粉碎机，查转速直接调 Create-Fly 方块实体的方法；玩家操作前，用开服绑好的 `MasteryService` 查专精够不够；等东西真粉碎完、产物落袋了，再发一次加工完成的 Fabric Event——就算没人监听，机器也照常转。

### 直接用 Fabric Event

事件归谁，就在谁的 `api/` 里写好回调接口和事件数据，用 [Fabric 26.1 EventFactory](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/api/event/EventFactory.java) 建一个 `Event<T>`。听的人直接 `register`，发的人在事情办完后调 `invoker()`。事件对象自己就是范围，`ltsxcore` 不用再建一张按类型转发的表。

**发业务通知的规矩：**
在所属逻辑服务器线程里，同步把所有监听器过一遍。没人听也算正常结束。监听器只管接收消息，不返回业务结果，不能把已经办完的事撤回，也不会自动跨网络发到客户端。如果想在动作发生**之前**拦住或改结果，别用这种事后通知，去用目标模组的扩展点、对应原生回调或 Mixin。

| 事件活多久 | 怎么注册 | 停服或重新开服怎么处理 |
|---|---|---|
| 整个进程级的原生回调，或静态业务事件 | 模组初始化时注册**一次**；在回调里靠参数找当前服务器，不能捕获某次开服的对象 | 留着同一个监听器。如果服务器还没就绪或已经关了，直接跳过不处理 |
| 只管当前这一次开服的业务事件 | 放在本服服务实例里持有 `Event<T>`，消费方在 `onReady` 拿到服务后注册一次 | 停服时先停发，再两边松手释放引用。下次开服建新的事件对象，**严禁**把旧事件、监听器或 invoker 塞进静态字段 |

注意 [Fabric 26.1 的 Event 接口](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/api/event/Event.java) 支持注册、阶段排序和触发，但**没有通用的取消注册（`unregister`）方法**。千万别在每次开服时往同一个静态事件里重复加监听器，不然开几次服就多跑几遍。玩家进出服务器直接用 [Fabric 26.1 的连接回调](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/main/java/net/fabricmc/fabric/api/networking/v1/ServerPlayConnectionEvents.java)（Assistant 用它发欢迎消息，核心用它做会话失效）。只有确实要按每次开服隔离状态的业务，才把事件放到本服服务里。

回调在哪个线程跑，要看是谁触发的。广播完成通知由服务器线程发出。玩家断线时，Fabric 可能在 Netty 线程通知模块。这时要用 `server.execute` 回到服务器线程，再确认清理的是原来的连接，避免误删玩家重连后的新会话。

### 什么时候抽工具、什么时候不包壳

**能用原生就用原生。** 第一阶段广播事件就放 Assistant 里。以后要是好几个模块都需要一模一样的分发逻辑，可以在 `ltsxcore` 里抽几个无状态工具方法，但事件本身还是归模块自己拿着，工具类不存服务器、监听器列表或任务队列。

| 遇到什么需求 | 怎么解决 |
|---|---|
| 普通订阅、触发、排前后顺序 | 直接用 Fabric 的 `Event<T>`。按需要声明阶段，别搞跨模块的模组 ID 排序；如果谁必须等谁的结果，改用直接调用 |
| 好几个模块都要防“一个监听器抛异常把后面的全搞挂” | 在 `invoker` 里复用逐个 try-catch 并打日志的方法；回调签名一样的话，也可以抽个返回原生 `Event<T>` 的工厂方法，大家照常用 `register` 和 `invoker()` |
| 敏感通知不想随便谁都能触发 | 所属模块把 `Event` 设私有，只对外暴露注册方法；直接公开原生 `Event` 时，谁能发靠团队约定和测试约束 |
| 耗时计算、延迟执行、失败重试 | 业务模块自己定策略，后面交给 [Scheduler](#多线程和-scheduler-怎么用) 去跑。监听器里禁止自己乱建线程池 |

只有等以后多个模块真的遇到工具方法解决不了的刚需（比如必须能动态单独取消订阅），再考虑做局部封装。现在绝不搞统一事件基类、第二份监听器表、通用发布总线或自动切线程的代理。

### 业务通知跑起来要守的规矩

- **线程：** [数组事件实现](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/impl/base/event/ArrayBackedEvent.java) 的 invoker 在哪个线程调就在哪个线程跑，不会帮你切回主线程。发布方发之前必须自己检查是不是在服务器主线程、服务器还活不活着，线程不对直接拦住不进监听器。
- **异常：** 自定义完成通知一律用两参数的 `createArrayBacked(Class, Function)`，逐个捕获普通运行时异常，记清楚事件名、监听器和来源模块，然后继续通知后面的监听器。已经提交的业务不回滚也不重发。**避坑：** 别用带 `emptyInvoker` 的三参数重载——它在只有一个监听器时会直接裸调那个监听器，绕开你在工厂里写的异常保护逻辑。原生平台回调按平台原有规矩办。
- **数据：** 事件数据尽量用不可变记录（`record`）。`ServerLevel`、`ServerPlayer` 这类活的对象只能在同步回调里临时读一下；如果要延迟处理、丢后台线程或存盘，先当场把需要的字段拷贝出来，不准把实时对象、可变物品栈或 `ActionContext` 带走。
- **可靠性：** 事件只是“顺口通知一声刚发生了啥”。发奖、记账这种丢不得、也不能重复干的活，自己存操作 ID、进度和凭据，不能指望监听器顺序或事件自动重放。

### 拿 Assistant 广播串一遍

1. Assistant 在 `api/` 里定义 `BroadcastSentCallback` 和只读数据 `BroadcastSent`，每个 `BroadcastService` 实例自己持有一个 `Event<BroadcastSentCallback>`。
2. Probe 在 `onReady` 里 `require(BroadcastService.class)` 拿到本服服务，再调 `broadcastSent().register(...)` 订阅。要是拿不到服务就直接中止开服。
3. Assistant 查完权限、给有效在线会话发完消息，确认至少发成功了 1 个人，才调一次事件的 `invoker()`。事件里只放事件 ID、来源模块、发起者标识和投递人数，**不放广播正文和授权凭据**，监听器也不能再去重发消息。
4. Probe 记下收到的结果。哪怕 Probe 监听器抛了异常，已经发出去的广播也不受影响。下次重新开服，Probe 会重新绑定新服务、订阅新事件。

---

## 权限和广播怎么管

### 同一个玩家干同一件事，只认同一个权限节点

**不管玩家是直接用 Assistant 发广播，还是借道 Logica（测试期是 Probe）发同样的自由文本广播，查的都是 `ltsx.assistant.broadcast`。** Logica 只是多提供了一个入口，声明依赖 Assistant 就行，不另造一套权限节点。测试期间用 Probe 顶替 Logica，不用提前写 Logica。

| 关键问题 | 谁负责 | 广播例子 |
|---|---|---|
| 谁发起的这次操作 | `ltsxcore` 按真实命令来源和当前会话签发只读 `ActionContext` | 玩家甲 |
| 谁转手的、谁真正干活 | 上下文一直带着原始发起者，最后由 Assistant 动手发 | Logica → Assistant |
| 这玩家有没有资格干 | Assistant 发消息前用 `ModulePermissions` 查原始发起者的权限 | 查玩家甲有没有 `ltsx.assistant.broadcast` |
| 谁能拿到这个权限 | 服主在 LuckPerms 里管玩家、用户组、继承和上下文 | 管理员组允许广播，普通成员默认拒绝 |

LuckPerms 里的[权限持有者](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/model/PermissionHolder.java)包括用户和组。权限节点描述的是**动作**，服主按需要授给个人或组，游戏里查的是玩家当前生效的最终权限。模块名只用于归属和排查问题，模块之间绑定服务不需要加玩家权限节点。另外，玩家看服务清单查的是管理查询权限，真正调业务还是按业务动作鉴权。

### 入口不一样，但动作一样 vs 动作真的不一样

| 场景 | 怎么判权限 |
|---|---|
| 玩家直接输 `/ltsx assistant broadcast <文本>` | 查 `ltsx.assistant.broadcast` |
| 玩家走 Logica 的别名命令，或 Probe 转调 | 原样把原始发起者传过去，查同一个 `ltsx.assistant.broadcast`，不需要 `ltsx.logica.broadcast` 或什么“模块调用权限” |
| Logica 新做了“排期定时公告”功能 | 这是个新业务动作，可以单独定 `ltsx.logica.announcement.schedule`；如果同时允许玩家随便填文本，还得一并满足广播权限（第一阶段不做排期） |
| 玩家专精升级后自动全服播报 | 以后由确认过的升级事件触发，走 Assistant 专门的受限模板，玩家不需要自由广播权。模板只收校验过的结构化字段，不收任意文本 |
| 本机控制台、RCON、命令方块、矿车、自动函数 | 自由广播只许玩家发；这些非玩家来源可以按原生策略查状态。来源不明的一律全拒 |

**红线：** 绝不准把玩家输入的话包一层壳伪装成“系统公告”来绕权限。模块之间调用不能传 `boolean hasPermission` 这种绕检参数，不能自己随便填个玩家 UUID，也不能自己捏造系统发起者。玩家触发的操作必须一路带着本次的 `ActionContext`，上下文没了也不能偷偷提权。

就算你是直接继承方块、调具体管理器或走原生入口，也一样要守这条规矩：把玩家操作交到统一的业务执行点，身份只认本次可信上下文，不能拿模块身份顶替。记来源模块只为了查日志方便，不搞“模块调用权限”。

### ModulePermissions 怎么判权限

声明阶段，模块调用 `registration.permissions().register(node, description)` 登记自己的节点和说明。核心只查归属对不对、有没有重名、命令引用的节点在不在，**绝不去改 LP 里的用户、组或权限配置**。节点统一叫 `ltsx.<modId>.<action>`（后面可以再分细）。Assistant 登记状态查询和广播两个节点，Probe 直接引用 Assistant `api/` 里公开的广播常量。服主可以把 `ltsx.assistant.status` 授给 LP 的 `default` 组，让普通玩家都能查状态。

开服运行后，模块通过 `runtime.permissions()` 查权限，分三种方法：
- `check(ServerPlayer, node)`：先确认玩家在线、连接有效、属于当前服务器，再去查 LP 里当前有效上下文下的[缓存权限结果](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/cacheddata/CachedPermissionData.java)。命令预检和普通查询只有拿到 `ALLOW` 才放行。
- `check(ActionContext, node)`：给**只允许玩家**干的活用的。先查调用还在不在本次执行范围内，服务器、原始来源、当前连接全对得上，再去查该玩家的 LP 权限。非玩家来调直接返回 `UNAVAILABLE`（原因 `INVALID_ACTOR`）。命令预检过了、手里有玩家对象、或者模块 ID 是谁，都不能顶替这次复核。
- `checkPolicy(action, policy)`：给**允许多种来源**的活用的。业务提供方自己定策略，提交前拿原始 `ActionContext` 复核。非玩家来源符合策略才给 `ALLOW`，玩家依然按已登记节点走下面这张表：

| `ltsxcore` 返回值 | 来自哪里 | 受保护操作怎么处理 |
|---|---|---|
| `ALLOW` | LP 有效结果是 `TRUE`（含组继承来的允许） | 放行 |
| `DENY` | LP 有效结果是 `FALSE` | 拒绝 |
| `UNDEFINED` | LP 返回 `UNDEFINED` | 默认拒绝 |
| `UNAVAILABLE` | `ltsxcore` 发现 LP 后端、用户数据、上下文或会话不可用，或查询出错 | 拒绝，并给出可排查的原因 |

前三个对应 [LuckPerms 三态](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/util/Tristate.java)，第四个用来把“操作身份失效”和“权限数据拿不到”分清楚（详见 [PermissionResult](LTSXCORE-P0.md#ltsxperm)）。组继承、通配符、上下文匹配全交给 LP 算。**核心自己不缓存最终结果，也不给 OP、原版权限等级或单人游戏开后门，更不阻塞游戏主线程等外部加载。** 万一运行中途 LP 挂了，所有玩家的 LTSX 命令一律拒绝；但策略里明确放行的非玩家来源（比如本机控制台）照样能用。

### 广播服务怎么把关

Assistant 用 `BroadcastService.broadcast(action, text)` 统一处理所有自由文本广播。不管是 Assistant 自己的命令直调，还是 Probe 用绑好的服务转调，最后都走到这同一个方法里。命令预检只管隐藏帮助和补全，真正发之前，服务里还会按当前会话再查一次同一节点。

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

几个落地细节：
- 空白或非法文本直接返回失败。Assistant 从当前服务器的 `PlayerList` 拉在线玩家，先记下每个收件人的 UUID 和具体连接身份，发之前逐个复核，再用原生方法发 `Component`。如果有人中途断线用同一个 UUID 重连了，新连接不能收到旧这一批的消息。最后只统计服务端确认投递成功的有效会话数；要是 0 个人收到，就不发成功事件。
- 返回结果里要明确区分：发起者失效、权限不足、权限不可用、文本无效、投递失败。调用方拿到结果只回命令反馈，不要自己再发一遍广播。监听器炸了不影响这次广播的结果。
- 模块直接用原生发消息方法也要守这套规矩，别写个循环给所有人私聊来绕过广播权限。不过话说清楚：跑在同一个 JVM 里的模组前提就是自己人可信，注册约束和测试拦不住存心作恶的恶意模组。

---

## 命令、玩家、配置和日志

### 命令、操作来源和消息回执

P0 步骤 6.5 已经接好了原生命令来源。模块通过 `registration.lifecycle(...)` 拿到 `ModuleCommands<M>` 来挂命令。即使没装业务模块，核心也提供查询。玩家看不到任何子命令时，`/ltsx` 也会隐藏。下面几种策略都在 `CommandPolicy` 里（例子看[模块示例](../modules/README.md#声明命令与权限)和[原生来源与函数](LTSXCORE-P0.md#原生来源与函数)）：

- `player(node)`：只许有对应 LP 权限的玩家用。
- `playerAndConsole(node)`：除 LP 授权的玩家外，本机专服控制台和 RCON 也能用；`console()` 则只许这两种控制台用。
- `playerAndNative(node, level)`：玩家查 LP，非玩家（控制台、命令方块、命令方块矿车、自动函数）查原版最低权限等级；`nativeOnly(level)` 只许够等级的非玩家用。

`ltsxcore` 通过 [Fabric 26.1 的 `CommandRegistrationCallback`](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-command-api-v2/src/main/java/net/fabricmc/fabric/api/command/v2/CommandRegistrationCallback.java) 注册 `/ltsx` 根节点。模块声明自己负责哪段子路径和来源策略，在 `build` 里用原生 Brigadier 拼参数、补全和执行逻辑。真正执行时，输入参数直接读 `CommandContext<CommandSourceStack>`，身份拿受信任命令入口签发的 `ActionContext`。每次重建命令树都按声明重新生成新节点，绝不把某次开服的玩家或服务实例抓死在闭包里。

**操作来源怎么认：**
核心在命令入口核对真实来源，为这次同步执行签发 `ActionContext`；执行完或者玩家断线，它立刻失效。本机控制台和 RCON 在 `source()` 里明确区分开。`blockPosition()` 只有在“固定位置的命令方块”执行时才给它原始维度和坐标。哪怕用 `/execute as/at/in` 换了执行实体、位置或维度，原始发起者也不会变。核对不出真实来源就直接拒绝。另外，核心不记录“这命令方块是谁放的”、不记方块历史、也没有独立方块授权，这一阶段也不提供保护模块接入点。

**数据包函数（`.mcfunction`）怎么管：**
只有声明了原生等级的命令才能写进函数里。加载函数时按 `function-permission-level` 检查，真正跑的时候再重查发起者。玩家手动跑 `/function` 会保留玩家身份——哪怕他是 OP，也不能跳过 LP 校验，更不能跑 `nativeOnly` 命令。非玩家调函数时，入口和实际执行栈两头都要够最低等级。注意 26.1 里控制台直调命令是 4 级，但进了 `/function` 里面会降成 2 级执行。自动函数（`load`/`tick`）和延时调度函数到期时，一律用 `FUNCTION` 来源和原版游戏循环权限，不继承当初提交者的身份。

第一阶段各条命令一览：

| 命令路径 | 谁能用 / 策略 | 返回什么 |
|---|---|---|
| `/ltsx assistant status` | 玩家要 `ltsx.assistant.status`；非玩家要原生等级 2（`GAMEMASTERS`）及以上 | Assistant 状态和当前在线人数 |
| `/ltsx assistant broadcast <文本>` | 仅玩家，`ltsx.assistant.broadcast` | 调 Assistant 自己的广播服务 |
| `/ltsx probe broadcast <文本>` | 仅测试用，玩家查同一个广播节点 | 调开服时绑好的广播服务 |
| `/ltsx core status` | 本机控制台、RCON，或有 `ltsx.core.inspect` 的玩家 | 当前发行版本、运行时长、在线数、模块和服务总数、健康摘要、快照时间 |
| `/ltsx core modules` | 同上 | 各模组 ID、版本、依赖、启动耗时、生命周期和健康状态 |
| `/ltsx core services` | 同上 | 本服已登记的服务类型、提供模块和已绑定模块（没人绑就显示空列表） |
| `/ltsx core metrics` | 同上 | 按模块列出指标名、含义、单位、数值和新鲜度 |

[这 4 条命令](LTSXCORE-P1.md#四条管理查询)读取管理快照，结果带开服标识和实际版本号。列表每页最多 20 项，可以按模块筛选。例如 `/ltsx core metrics module ltsxcore page 2` 查看核心指标第 2 页。翻页会重新检查权限。注意 `ltsx.assistant.status` 只能看业务状态，拿不到核心诊断数据。步骤 6.4 计划把维度操作放在 `/ltsx core world` 下，按操作单独授权。只有 `ltsx.core.inspect` 不能修改世界。

还有几条硬规矩：
- 每条命令必须显式写清来源策略，允许玩家用的路径必须指定 LP 节点。`/ltsx core` 是 `ltsxcore` 占用的保留路径，别的模块不准抢。路径撞车或引用了没登记过的节点，在建命令树之前就直接报错。帮助和 Tab 补全跟执行共用同一套策略，而且真正执行时一定会再查一遍。
- 命令回执直接用 `CommandSourceStack` 的原生反馈方法；给玩家发消息直接用 `ServerPlayer` 和 `Component`。自由文本广播按纯字面文本发（别乱解析样式）。命令回执、欢迎消息和广播正文分开计数；命令成功的回执不会自动转发给其他管理员。

### 直接用原生玩家和服务器对象

- **怎么查：** 用当前 `MinecraftServer` 的 `PlayerList` 查在线人数、按 UUID 找在线玩家；看名字、坐标、维度直接读 `ServerPlayer`。如果你需要一份稳定的名单，当场拷出来，别指望原版列表或实体对象一直不变。
- **注意有效期：** 玩家断线、重连、死亡重生换实体或者停服以后，手里攥着的旧 Java 对象可能还没被回收，照样能调方法。所以每次真正操作前，必须确认它属于当前服务器、连接没断、还是有效的玩家实例。旧请求绝对不能因为 UUID 一样就顺延到重连后的新会话上。后台任务和长期记录只存稳定的标识和快照。

### 配置和日志

**一份文件里可以放多种设置。** 比如 Assistant 把欢迎开关、文案、冷却时间、广播模式和一组高级设置都写在 `AssistantConfig` 里。开服时只要调用一次 `runtime.config().request("main", AssistantConfig.class, AssistantConfig::new)`，核心就会管理 `config/ltsx/assistant/main.json`。同一次开服中重复请求会拿到同一个实例。见 [P1 配置类与完整文件示例](LTSXCORE-P1.md#模块接入示例)。

- **一个数和一段区间有不同的写法。** 冷却时间只存一个数，比如 30 秒。`@ConfigRange(min = 0, max = 3600)` 限制它能填多大。等级区间需要能改两头，就用 `IntRange` 同时存 20 和 80。小数区间用 `DoubleRange`。两头不能写反，也可以再加范围限制。
- **字段可以分组。** `@ConfigEntry` 写名称、说明和单位，`@ConfigCategory` 给嵌套分类命名。开关、整数、小数、文字、枚举、列表和 `@ConfigColor` 标出的颜色都能放在一起。高级设置直接嵌在同一份文件里。
- **模块管内容，核心管文件。** 模块定义默认值和业务规则。缺文件时核心才调用默认工厂，已有文件就把读出的字段交给模块构造器。只改文案时保留其他选项，整份校验通过、文件替换成功后才用新值。出错保留原件，能指出具体哪个字段或列表元素有问题。
- **欢迎消息单独验。** 玩家加入时只向本人发一条，关掉就不发。主配置坏了就停用欢迎、报告降级。其他示例选项只用来测试配置，不改变广播和权限。详见 [Config 专项验收](LTSXCORE-P1.md#config-专项验收)。
- **GUI 以后再做。** P1 在专服保留字段说明和范围等元数据，不依赖 Cloth Config。配置界面、客户端同步、在线修改和热重载留到后续。四条管理查询也看不到配置内容。
- **日志：** 各模块直接用 SLF4J，Logger 名字就是自己的模组 ID。跨模块调用出错时，在执行点记下：干什么操作、谁发起的、提供方是谁、查了什么权限节点、结果是什么。日志里严禁打凭据、完整玩家数据、私聊内容或广播正文，也不能把内部异常堆栈直接糊到普通玩家脸上。

---

### 存档和数据库怎么选

先看数据跟谁走。两种能力都可以单独用。

- **跟着游戏对象走的状态用 [Storage](LTSXCORE-P1.md#步骤-61-storage-与跨模块服务)。** 全服共享进度跟整份存档走，热力网络跟维度走，专精跟玩家走。区块污染、实体等级、机器进度各跟自己的对象走。玩家跨维度保留专精，死亡后是否继承按声明决定。即使没有任何模块建表，原版存档也能保存和恢复这些数据。
- **要查账、检索或长期统计时用 Database。** 例如对外余额、玩家统计、方块变更记录和反作弊日志。模块也能把玩家或维度的快照写入数据库备份，注明来自哪个存档、哪个实例和哪个版本。备份失败不会抹掉原版数据，也不能拿旧备份自动覆盖新世界。
- **卸载和删除的结果不同。** 资源世界 A 卸载再加载，原来的机器还在。删除后重新创建同名世界 A，实例身份已经变了，旧机器、旧任务和历史记录都不能带进来。

[WorldGen](LTSXCORE-P1.md#步骤-63-worldgen-生成框架) 决定世界怎么生成。创建世界时多一个 LTSX 选项，原版预设照常保留。主世界、下界、末地和模块维度可以分别选择生成器，模块也能自己实现。[Dimension](LTSXCORE-P1.md#步骤-64-dimension-多世界管理器) 管理这些世界的创建、导入、装卸、传送、重置和删除。维度组、独立背包、自定义传送门、独立规则、模板、克隆和临时副本以后再做。

### Database API 怎么用

所有模块共用一份 SQLite 数据库，默认在专服的 `config/ltsx/ltsx.db`。服主在核心配置 `config/ltsx/ltsxcore/main.json` 的 `database` 里设置开关、文件名、等待时间和队列等参数。P1 先支持 SQLite。客户端不用装数据库，正式包也不会带上服里的数据。

1. **模块给出表和内容。** 例如 Assistant 用行类写清频道编号、名称、投递次数和开关。构造类再说明索引、初始频道、升级步骤和谁能访问。在 `onStart` 调用一次 `runtime.database().request(Channel.class, ChannelTable::new)`，核心就能按声明准备这张表。也可以自己写建表 SQL。
2. **同名表可以共存。** Assistant 和 Probe 都可以建一个叫 `channels` 的表。核心用模块 ID 区分。第一次建表才写初始行，重开不会把玩家已经改过或删掉的内容重置。
3. **用别人的表要得到授权。** Assistant 可以让 Probe 只读，也可以明确允许它改数据。Probe 声明对 Assistant 的依赖，在 `onReady` 拿到对应表。只有 Assistant 能升级自己的表结构。
4. **读写有两种方式。** 可以直接传行对象增删改查，也可以写带参数的 SQL，把自己表里的权重和别人的频道联查。两种写法遵守同一套权限，还能放进同一个事务，一起成功或一起回滚。
5. **核心管文件和连接。** 没模块要表时不开库。运行中由专用线程处理数据库请求，完成后回到本服服务器线程交付结果。四条管理命令只看内存中的统计，不查业务数据。停服时核心收尾并关闭数据库。

完整例子见 [P1 建表和初始数据](LTSXCORE-P1.md#模块声明表和初始数据)、[自定义 SQL 和联查](LTSXCORE-P1.md#类型化操作和自定义-sql)及 [12 项数据库验收](#database-api-验收)。

## Management 统一监控和管理

Management 负责把**查询（Inspection）**和**监控（Monitoring）**统一起来。第一阶段先靠命令看模块、服务、资源归属、健康状态和指标；后面再加**控制（Control）**——由 Management 验权限、把操作转给对应模块或基础设施、记审计日志，至于能不能执行由目标自己说了算。查、看、控三件事共用同一套身份和同一份数据。

### 服务和 Management 的边界

**同一份事实只认一个源头，不重复记两份。** Management 只是把各处已有的数据汇总成一份只读快照，模块不用为了展示再把服务登记一遍。服务绑定早于首份快照生成，管理查询也只读已经发布好的快照。所以模块调 `runtime.services().require(...)` 是直接找 Service Registry，根本不需要调 `snapshot(...)`，也不需要 `ltsx.core.inspect` 权限。

| 想确认什么事 | 谁说了算（权威源） | Management 怎么展示 |
|---|---|---|
| 模块有没有启动成功 | Module 与 Lifecycle | 展示当前生命周期状态和启动耗时 |
| 本服登记了哪些服务、谁绑过 | Service Registry | 展示服务类型、提供方，以及成功调过 `require` 的模块名单（直接调方法或拿着引用不会多出新绑定记录） |
| 某项业务跑没跑、能不能操作 | 业务模块自己 | 展示模块上报的业务指标和模块级健康；具体操作行不行由业务入口实时查 |
| 指标啥时候采的、过没过期 | 模块或公共设施采样，Management 记时间和版本 | 展示数值、单位、最后一次有效采样时间和新鲜度 |

举个具体例子：Logica 正常跑着，LogicB 绑了它的 `HeatService`。管理员按计划暂停了热力模拟。这时候 Logica 本身依然健康，只是它定期上报的 `heat.paused` 变成了 `1`；查 `services` 依然显示 Logica 提供 `HeatService`、LogicB 已绑定。Logica 可以继续响应温度查询，只是拒绝新的模拟任务。等后面恢复模拟时，接着用原来那个服务实例就行，不用重新绑定。另外，“已绑定模块列表”只说明谁在开服时要过这个服务，不代表它实际调了多少次。

### 模块目录和资源归属

每次开服建一份新目录。核心从发版清单和 Fabric 入口拿到模组 ID、版本、依赖和加载情况。纯原生模组只显示加载信息和“未接入管理”，核心不会瞎猜它健不健康。接入 `ltsx:module` 的模块自动分到一块自己的上报地盘。

| 要查的东西 | 核心自动拿到的 | 需要模块自己报的 |
|---|---|---|
| 服务器概览 | 发行标识、开服标识、运行时长、在线数、模块数、服务数 | 后续按实际采样能力加上 TPS、MSPT、JVM 内存趋势 |
| 单个模块 | ID、版本、依赖、生命周期状态、启动耗时 | 健康状态、简短原因、业务指标、后续支持的控制操作 |
| 共享服务 | 从注册表直接读服务类型、提供方、已绑定模块 | 不用额外登记；相关业务指标去所属模块底下看 |
| 公共资源 | Database 请求、Scheduler 任务、Storage 操作、Networking 通道的归属和统计 | 任务类别、存储用途、消息用途和业务限额 |

**资源账怎么算归谁：**
服务直接认注册表里的类型和提供方；指标按“开服标识 + 模组 ID + 指标名”定位。所有权由核心直接从模块运行时拿，客户端和调用参数没法冒充。以后你按模块看 `logica / heat / 待执行任务`，跟按 Scheduler 看对应队列，看的是同一份底账。共享池的总容量按池子看，每个模块只算自己用了多少。

### 第一阶段最简接口

4 条 `/ltsx core` 命令分别查 `overview`、`modules`、`services`、`metrics` 四个视图。请求参数只接受规定好的视图名、模块筛选和分页。每份快照都带当前开服标识、递增版本号和生成时间，每条记录保留所属模块。后面接 GUI 和外部监控直接复用同一套字段和过滤规矩。

| 入口 | 干什么用 / 有什么规矩 |
|---|---|
| `runtime.management()` | 拿当前模块自己的上报入口。只能改自己名下的数据，拿不到别的模块的实例或受限视图 |
| `health(state, reason)` | 报整个模块的健康度，只能是：正常、降级、故障、未知。原因必须简短且脱敏 |
| `counter(name, unit)` | 在 `onStart` 里声明累计计数器并拿更新句柄。只能加非负数，下次开服归零重算 |
| `gauge(name, unit)` | 在 `onStart` 里声明瞬时当前值并拿更新句柄。每次更新盖掉旧值；严格区分“还没采到过 / 采样失败 / 真实的 0” |
| `snapshot(actor, scope)` | 核心的独立查询入口。每次查身份和权限范围，只返回允许看的只读字段，绝不返回服务实例、闭包、配置全文或任意方法入口 |

Lifecycle 管模块的状态流转：`STARTING → READY → RUNNING → STOPPING → STOPPED`（启动炸了记 `FAILED`）。其中 `READY` 只代表这个模块绑定完了，等所有模块都过关后才一起进 `RUNNING`；启动失败的原因去启动日志查。模块健康度单独报——比如 Assistant 欢迎配置坏了，状态可以是“运行中，降级，原因：欢迎配置损坏”。模块里细分功能的数据，用 `heat.active_regions`、`mastery.pending_updates` 这种固定指标名来报就行，第一阶段不搞复杂的通用组件树。

**指标从哪来：**
核心经手的启动、绑定、授权结果和公共资源消耗，由核心自动记账。模块自己的直接方法调用、Fabric 回调、内部缓存和原生网络包，想看就由模块自己显式上报。**严禁**靠反射扫内存、全局拦截方法或反复扫地图来硬凑数据。指标名称、单位和类型开服时就定死，重复定义、跨模块乱写、或者拿玩家名/请求 ID 这种无限增长的值当标签，一律拒绝。

### 快照刷新和指标过期规矩

所有模块就绪后，核心尝试发布第一份不可变快照，初始建议每 20 tick（约 1 秒）汇总一次，后面按实测开销调。每轮采样都设数量和耗时上限。**任何人查快照，都只读已经发布好的静态数据，绝不会触发业务计算、查数据库或加载区块。**

| 数据 | 怎么更新、什么时候算过期 |
|---|---|
| 整份快照 | 只有成功发布才会涨版本号和更新时间。发布失败就保留上一份并标出异常。如果开服后一份都没发出来过，返回“暂不可用”，绝不卡住服务绑定和业务运行 |
| 当前值（Gauge） | 模块在所属线程按预算采样。每项记下最后一次成功采样的时刻——哪怕数值没变，只要成功采了就刷新时间；单纯把旧值拷进新快照**不算**刷新。超时或采样失败时，保留旧值但标“过期”；从未采到过显示“未知”；真实的 0 照常显示 0 |
| 累计值（Counter） | 每次开服从 0 开始，只在业务真正提交时累加。哪怕半天没人发广播，累计值依然有效，不能因为很久没涨就判它过期；只有整份快照停更了，才提示快照过期 |

判断过没过期，看的是**真实流逝的墙钟时间**对比有效期——就算服务器暂停了 tick，老数据照样会过期。同一版本号里的数值和时间戳永远不变，查询时只是现算“距今多久、过没过期”。某一项采样失败只影响它自己，整个快照发布挂了也绝不能影响服务绑定、权限判断或正常业务。

### 第一条跑通的监控数据链路

1. Assistant 在 `onStart` 登记 `BroadcastService`，顺手声明 `broadcasts_total` 和 `broadcast_recipients_total` 两个计数器。Probe 只在 `onReady` 绑定已有服务。
2. 玩家成功发了一条广播，玩家甲、乙都收到了。Assistant 在提交点给两个计数器分别 `+1` 和 `+2`，然后再发 `BroadcastSent`。Probe 转调跟直接调命令走同一个提交点，监听器不重复加数。
3. 0 个人收到、权限被拒、文本不合法都不加成功数；只发给了一部分人，就只加实际收到的人数。管理命令在下一份快照里就能看到最新数字，反复查不会改数字。
4. 后面的游戏内 GUI 和外部 Grafana 直接复用这两个指标名、单位和归属。来源模块可以记进受控诊断日志，但玩家名、UUID、广播正文、请求 ID 绝不能塞进监控指标里。

---

## 公共基础设施怎么管

P1 已接入 Database API、Networking 和 Storage。Scheduler 以后按需接入。各系统按本服、模块和用途记账，Management 汇总查看。还没启用的功能标明“未启用”。

| 基础设施 | 谁管什么 | Management 里能查什么指标 | 以后可开放的操作 |
|---|---|---|---|
| Scheduler | 提交任务的模块拥有任务；核心管线程池、队列上限、取消、主线程写回预算 | 按模块和池子看：等待数、运行数、待提交数、排队和执行耗时、拒绝数、过期数 | 取消指定任务、调某个模块的预算 |
| Database API | P1 由核心按模块和表管理共享 SQLite、授权、事务和串行执行 | 按请求模块统计队列、错误、超时和结果未知次数 | 四条命令只读内存统计，不执行 SQL |
| Storage | 封装原版存档，按对象更新、标脏、随游戏保存 | 分作用域统计更新、读取和序列化故障 | 查看诊断，不展示玩家或世界数据正文 |
| Networking | 模块定义消息含义；核心记下通道归哪个模块、什么阶段、什么方向，管公共编解码、限流和分发 | 按模块和方向看：消息数、字节数、解码失败数、限流和拒绝数 | 查看通道、调单个通道限额（保留必要的连接和管理回执通道） |

**一笔专精升级怎么记录。** Logica 用 Storage 更新玩家专精，原版按正常时机保存。需要排行榜时，Logica 可以另用 Database 写一份副本。发给客户端的更新由 Networking 统计。这三件事分开记录，升级只算一次。SQLite 仍走有上限的专用队列，同一连接按顺序执行。数据库结果不明时由调用模块先对账。

**正常停服时的顺序**

1. 拒绝新的业务和维度操作，停止接收普通任务和业务消息。
2. 模块在 `onStopping` 完成需要在线游戏对象的工作，让原版保存玩家、区块和维度。保存失败时禁止继续删除或重置。
3. 数据库单独限时处理已接收的请求和最终事务。释放本服资源后，旧回调不能影响新服务器或重新加载的维度。

---

## 模块开发规矩

写业务模块就守这 7 条：

1. **代码按玩法放一起。** 方块、实体、加工逻辑、专属 Mixin 全放自己玩法包里。真有别人要复用的东西，再抽进 `api/`。
2. **用了谁就老实声明依赖。** 只要引用了别的模组的 API、事件或实现类，同步改 Gradle 和 `fabric.mod.json`，重新生成发版清单。要用的共享服务在 `onReady` 绑定，绝不搞循环依赖。
3. **对外接口选顺手的类型。** 操作游戏直接用原生类型，纯计算用普通 Java 数据。写清楚调用线程、有效期、能不能原地改，以及调用方要额外声明什么依赖。客户端专用 API 和公共代码严格分开。
4. **选最省事的通信方式。** 手里有对象直接调；要跨模块共享本服实例就挂 Service Registry；干完活广播一声就用 Fabric Event。受保护的操作统一由真正干活的那一端做权限复核。
5. **盯紧真实跑起来的开销。** 每 tick 跑的高频逻辑直接调方法或绑好的引用。先拿固定负载测耗时和内存分配，真慢了再做批处理。依赖升级时把派生类、Mixin 注入点、服务端/客户端分端、重启读档全测一遍。
6. **主动报好管理数据。** 只报自己管的那一摊。内部管理器想看状态直接报指标，不用为了展示强行注册成服务。用公共基础设施一律从自己的 `ModuleRuntime` 拿入口，好让账算对模块。
7. **权限和命令别走野路子。** LTSX 命令全走 `ModuleCommands` 声明策略——玩家用必写 LP 节点，方块和函数用必写原生等级，别绕开核心自己瞎挂。查权限一律走 `ModulePermissions`，模块不直接依赖 LP。跨模块调用时把原始 `ActionContext` 传到底，真正动手前复核一次。

---

## 分阶段开发路线

[P1 步骤 5.1](LTSXCORE-P1.md#步骤-51-验证记录)已通过分步验收。权限声明和查询已分开，卡片点击保留发起人的操作身份，客户端统一从 `LtsxClient` 登记扩展和获取当前连接。[步骤 6 隔离集成](LTSXCORE-P1.md#步骤-6-验证记录)也已通过。两名玩家实际收到的广播和服务端记录能对上，暂停模拟时还能查温度。[步骤 6.1 原版存档与跨模块服务](LTSXCORE-P1.md#步骤-61-验证记录)也已通过。[步骤 6.2 饰品](LTSXCORE-P1.md#步骤-62-验证记录)已接入 Trinkets，当前已提供 11 组 API。完成 6.3–6.4 后再做[步骤 7 故障与重开](LTSXCORE-P1.md#步骤-7-故障与重开)和发行回归。

| 阶段 | 做什么 | 怎么算过关 |
|---|---|---|
| 第一阶段 P0 | 26.1 工程架子、分端装配、模块与生命周期、Service Registry、Permission、命令接入 | 在隔离工程里测通服务绑定、权限、会话、广播和 Fabric Event；删掉所有测试代码后，正式工程在零业务模组下能正常构建、开服、联机、停服 |
| 第一阶段 P1 | Config、Database、Management、Chat、Networking、四条管理查询及步骤 6.1–6.4 的 Storage、Accessory、WorldGen 和 Dimension | 复验数据库、广播与只读快照，联验原版存档、饰品、生成器与维度隔离。通过全部 116 项验收，正式清单不含测试模组 |
| 第二阶段 | Logica、物品组件、背包和原生接入 | 有权限后能领符文，满包、掉落、断线不刷重复物品 |
| 第三阶段 | Logica 使用 Storage 保存专精，按需用 Database 维护统计和排行榜 | 重开后专精随玩家恢复，服务和事件可用。统计副本失败可诊断，不能覆盖原版存档 |
| 第四阶段 | 界面、资源、原版钩子 | 验通消息归属和网络指标，防住换物、重放、断线、满包解绑问题，接上只读游戏内开发面板 |
| 第五阶段 | LogicB 原生机械、Logica 热力、按需加共用联动 | 按[机械动力验收表](#机械动力验收表)测通入网、读数和事件，再测热力查询与写入边界 |
| 独立后续项目 | LTSX 正式世界生成算法 | 在 P1 框架上单独设计并验收大陆板块、气候、山脉、河流、地质层和矿床 |
| 按需建设 | Scheduler 计算池、指标导出与 Grafana、Management Actions（管理写操作） | 哪个需要上哪个。监控导出靠只读快照，写操作靠身份核验、权限和审计，按[后续接入验收](#后续接入验收)分批过 |

第一阶段先把共享 SQLite 和专用执行队列做好。通用 Scheduler、HTTP 端口、Prometheus、Grafana、游戏内 GUI 和通用管理写操作留到后续。通用调度单独按[多线程和 Scheduler 怎么用](#多线程和-scheduler-怎么用)验收。

机械动力可以提前用一个简单的负载测试方块先验证着，第一阶段不用装 Create-Fly。如果 LogicB 只是接原版动力网，直接依赖 Create-Fly 就行；只有用到 LTSX Create 的服务或事件类时，才声明并装上 LTSX Create。

---

## 第一阶段验收清单

### 测试环境和怎么看结果

**分两批测：**
- **P0** 已在接入 Config、Database API 和 Management 前完成[发行回归](LTSXCORE-P0-ACCEPTANCE.md)，覆盖 `M1–M7`、`M9–M10`、`S1–S5`、`E1–E5`、`A1–A8`、`C1`、`C3`、`G1–G3`。不用为 P0 单独留发版模式。实例身份、清理次数和回调顺序由隔离工程内的临时模组直接记录。
- **P1** 在完整包上回归 P0 的 32 项，再补测 `M8`、`C2`、`F1–F3`、`D1–D11`、`DB1–DB12`、`CH1–CH18`、`N1–N8` 共 54 项。另按 [P1 新增用例](LTSXCORE-P1.md#p1-新增用例) 验收 ST1–ST8、TR1–TR6、WG1–WG8、DIM1–DIM8 共 30 项。第一阶段合计 [116 项](LTSXCORE-P1.md#证据与结论)，含 32 项回归、84 项新增。

**环境怎么搭：**
准备一台跑 Minecraft `26.1`、Java 25 和真实 LP 的专用服务器，加一台配套客户端，记下发版清单、版本、文件摘要和配置。P0 正式组合里只有 `ltsxcore.jar` 和规定的第三方组件；测 Assistant 和 Probe 时，在独立工程里按需打临时测试模组（一个当提供方、一个当调用方）。一定要拿**打包后的目录**来启动，防止开发环境类路径把漏打包的问题遮住。故障场景单独配测试清单。P0 移交前彻底查一遍工程、模板、依赖、入口和产物，把测试源码、诊断命令、测试模组和故障开关删干净，只留验收记录。

**测试角色怎么备：**
准备两个在线玩家甲、乙，加本机控制台。甲当操作人，乙当收件人。把测试节点上的多余组继承和通配符清干净，按用例逐个授权限。测非玩家来源时，在隔离世界摆好命令方块、命令方块矿车、临时数据包，并且只在本地开测试 RCON，记录原始来源、方块坐标、命令返回值和业务实际跑了几次。Probe 通过本服 Fabric Event 记下事件 ID、来源、投递人数和回调线程（绝不代发消息）。每跑完一个用例清一次观测记录，分清命令回执和广播正文。测 Management 时额外记下开服标识、快照版本号、快照生成时间、Gauge 最后有效采样时间和计数基线，只比同一份快照里的数据，或者等下一轮采样后比差值。

**广播用例过关标准：**
甲乙都在线时，一次合法请求必须让甲乙各收到 1 条正文，服务返回投递数 `2`，Probe 的 Fabric 监听器刚好收到 1 次 `BroadcastSent`。失败请求一条正文和事件都不能出。权限表里所有玩家用例都要走两遍：Assistant 直调 + Probe 转调；再另外用测试入口跳过命令预检直接调服务方法，确认服务自己照样把关。

### 模块、生命周期与构建（M1–M10）

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| M1 | 测试模组公开接口直接收 `ServerLevel`、`BlockPos`、`ServerPlayer`，返回原生 `BlockState`，另一模组在专服调它 | 正常编译加载；读写落在传入的维度和坐标上，跟原生读取一致，不用包一层自定义世界/坐标/玩家对象 |
| M2 | 故意重复声明入口、命令路径或权限节点；越权登记别人的节点；玩家命令传空节点或引用没声明过的节点。再测 `onStart` 登记服务后抛异常、`onReady` 中途挂掉 | 非法声明在构树前直接报错，点出模块名和失败阶段；进过 `onStart` 的模块按逆序清理，业务入口没开放，服务引用和绑定记录全清干净 |
| M3 | 同一测试进程里连续开服、停服两次，再拿真实专服停启一遍 | 每次开服和停服各自只跑一遍；新服里没有残留的旧服务、本服监听器或会话；旧服务和旧 `ActionContext` 再用直接报错拒绝 |
| M4 | 拿不装 LP 的配套客户端连专服；再故意把发行标识改错；再在服务端私自增删清单外的组件 | 匹配时正常进服，客户端不加载任何 LP 类；标识不对直接拦在业务会话外；服务端组件跟清单对不上，部署或开服直接失败 |
| M5 | 两个小测试模组模拟 LogicD 继承 LogicC 的方块并直接调它的方法，不把方法注册成服务 | 一起装上后派生方块正常注册运行，调方法返回正确结果，不依赖 Service 或 Fabric Event |
| M6 | Probe 只引 Assistant 的公开 API，分别测：删掉 Gradle 直接依赖、漏写 `depends`、从发行目录删掉 `assistant.jar` | 分别在编译/依赖检查、发行检查、部署/加载阶段报出缺前置；缺 Assistant 时根本进不到服务绑定 |
| M7 | 从另一模组的 `client/api/` 拿渲染类，再故意把它塞进公共 API 返回值、泛型参数、公共入口里 | 正常分端时客户端正常渲染、专服正常启动；乱引用在构建检查直接被打回，哪怕专服压根没调到那个方法 |
| M8 | 核对公开接口和 JAR。再分别移除 `BroadcastService`、把 `BroadcastSent` 复制进 Probe | 13 组核心 API 只在 `ltsxcore.jar`，广播 API、回调和数据只在 `assistant.jar`。正式包无 Probe、额外 API 包、通用事件总线、Scheduler 或面板依赖。漏打或重复打包都会阻止发布，并指明具体类和 JAR |
| M9 | LogicD 继承 LogicC 方块并触发 LogicC 定义的静态 Fabric Event；再让 LogicC 反过来引用 LogicD 的事件类 | 单向时 LogicC 正常收到 1 次通知；一加反向引用，构建立刻报出 `LogicD → LogicC → LogicD` 循环依赖（哪怕只引 API 也拦） |
| M10 | 测试 API 先只在方法体内部用上游类，再把上游类放到公开方法签名里，分别测调用方缺依赖和补齐依赖 | 只在内部用时，调用方只需声明 API 所属模组；放到公开签名后，调用方没声明上游依赖就在编译或发行检查报错，补齐后可直接传上游对象 |

### 服务与 Fabric Event 集成（S1–S5、E1–E5）

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| S1 | Assistant 建本服实例并登记，Probe 在 `onReady` 调 `require`，分别测直调和转调；再拿具体管理器类测一遍 | Probe 拿到的就是 Assistant 建的同一个对象实例；核心不另建副本，跑命令不重复查表；测试记录核对登记次数和对象身份一致 |
| S2 | 互换 Assistant 和 Probe 的 `onStart` 顺序；Probe 在 `onReady` 调两次 `require` 绑同一个服务，再发广播并停服 | 不管谁先 `onStart`，都在全部建完后才绑定；两次拿的是同一个引用，只订阅一次，每人只收到一条正文，成功事件只触发一次；全程不依赖管理目录、快照或查询权限 |
| S3 | 测试版 `assistant.jar` 保留 API 和权限声明，但故意不登记服务；Probe 在 `onReady` 调 `require` | 类能正常加载；到绑定阶段报出 Probe 缺 `BroadcastService`，清理已建实例并中止开服，跟 M6 的缺模组报错清清楚楚分开 |
| S4 | 两个模块抢着登记同一个服务类型；再测实例类型不符、`onStart` 偷跑去查服务、`onReady` 之后想覆盖服务 | 每种违规都准确报出模块和原因；启动阶段出错直接中止开服，运行中覆盖直接拒绝且原服务不受影响 |
| S5 | 同一个模块建一个共享服务实例和一个内部私有管理器，测正常停服和初始化中途失败 | 只有共享实例进了注册表；两个实例都只由所属模块自己关闭一次，核心清掉本服引用；重启后旧引用不能继续用 |
| E1 | 同一进程连开两次服，每次进服、重连、发广播；再测绑定途中失败后重开 | 全局连接回调只注册一次，玩家每进一次只跑一次；每次开服的新服务带自己的新事件，成功广播只通知本服监听器一次，失败或已关的旧实例不掺和 |
| E2 | 用独立事件分别挂 0 个、1 个、多个监听器，让唯一的监听器或多个里的第一个抛异常 | 0 监听器正常；抛异常打日志，后面的监听器照样各跑一遍；广播结果不变、不重发、不自动发网络包 |
| E3 | 模拟部分收件人离线、全员失效、权限被拒 | 部分成功只发 1 次 `BroadcastSent`，人数等于实收人数；0 人收到或被拒时不发事件 |
| E4 | 触发带维度和坐标的 Fabric Event 后，马上修改原来的可变坐标，下一 tick 查订阅方存下来的数据 | 订阅方手里是独立快照，维度和坐标没被改歪；没留着实时世界、玩家、物品或 `ActionContext` |
| E5 | 记下正常发布、回调、返回的线程和顺序；再从测试工作线程硬调同一个通知 | 正常时先提交，再在同一个服务器线程跑完所有回调，最后返回；错误线程在分发前就被挡住，一个监听器都不执行（不用装 Scheduler） |

### 权限与调用路径（A1–A8）

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| A1 | 专服删掉 LP、换个不支持的版本，或模拟 LP 初始化失败 | 直接拦住部署或开服并报具体原因，绝不悄悄退回 OP 鉴权；装回正确 LP 后正常启动 |
| A2 | 只给甲单独授 `ltsx.assistant.broadcast`，再改成通过甲所在的组授权 | 两种都是 `ALLOW`，直调和 Probe 转调全成功，不用给 Probe、Logica 或甲加什么转调权限 |
| A3 | 分别设明确拒绝、未定义、只给一个瞎编的 `ltsx.logica.broadcast` | 明确拒绝返 `DENY`，另两种返 `UNDEFINED`；两条路径全拦住，就算甲是 OP 也不开后门 |
| A4 | 分别在命令预检之后、业务提交之前撤权；再测真实 LP 撤权后重试，然后再把权限加回来 | 命令执行器和服务各自复核，一撤权立刻拒绝；恢复权限不用重启就能用；旧命令树和服务引用不会记住旧权限 |
| A5 | 组权限设成只在特定 LP 上下文生效，然后把玩家切到不匹配的上下文 | 判定跟着当前 LP 上下文走，两条路径结果一致 |
| A6 | 运行中模拟用户数据没加载好、查询选项缺失、查询异常或 LP 后端挂掉 | 玩家查询和玩家 `ActionContext` 查询全返 `UNAVAILABLE`（原因 `AUTH_UNAVAILABLE`），不卡主线程干等；玩家查状态和广播全拒，但策略允许的非玩家照常能查状态 |
| A7 | 乙有权、甲没权；试着硬塞乙的玩家对象、切执行实体、伪造来源、跨线程或嵌套命令借身份；再测正常/异常退出后复用旧 `ActionContext` | 两条路径都借不到乙的权限；过期或伪造的 `ActionContext` 返 `UNAVAILABLE`（原因 `INVALID_ACTOR`）；内层命令跑完后，还有效的外层身份正常恢复 |
| A8 | 把所有非玩家来源全拉出来试：自由广播、`console()`、原生 2 级和 3 级命令；再让 OP 通过函数试跑 `nativeOnly`，测策略复核 | 非玩家全不能广播；本机控制台和 RCON 能跑控制台命令和够级的原生命令；方块、矿车、自动函数只能跑够级的原生命令；玩家不能借函数蹭非玩家权限；来源不明全拒 |

**A8 补充验证 1——原生等级和函数：**
默认函数编译等级是 2。往普通函数里分别塞进 3 级命令、`player`、`playerAndConsole`、`console` 命令，每一种都必须导致函数解析失败。把编译等级调到 3 后，3 级命令能过编译；控制台直调能跑通，但走 `/function`、命令方块或延迟调度跑这个函数时实际等级只有 2，受限处理器必须拦住不执行，而函数里前后的普通命令照常跑。把 `load`、`tick` 和 `/reload` 都测一遍。业务侧调 `checkPolicy` 复核，过期、伪造、跨线程一律失败。

**A8 补充验证 2——命令方块和矿车：**
脉冲、循环、连锁三种命令方块都测一遍，开关输出跟踪，配合 `/execute` 换实体、位置、维度。每次 `blockPosition()` 都必须指着实际发命令的那个方块，链条里每个方块单独判。命令方块矿车有自己独立的来源，且 `blockPosition()` 为空。关掉命令方块游戏规则后，方块不能再触发。

### 命令、游戏对象与运维（C1–C3、G1–G3、F1–F3）

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| C1 | 玩家、本机控制台、RCON、命令方块、矿车、函数全来查 `/ltsx assistant status`；玩家测未定义、默认组授权、显式拒绝、撤权 | LP 放行的玩家和原生 2 级以上的非玩家能查；玩家走 `/function` 照样查 LP；在线人数跟原版一致；回执遵从来源反馈设置，不乱发额外聊天消息 |
| C2 | 本机控制台、RCON、有 `ltsx.core.inspect` 的玩家、无权玩家分别跑 4 条 `/ltsx core` 查询；撤权后再试 | 两种控制台和授权玩家能查；没权限的连补全都看不到，硬输也报错；撤权后旧命令树不漏权 |
| C3 | 授权、撤权、重建 Brigadier 命令树后看帮助和 Tab 补全；再发空白广播、带空格或样式码的文本 | 每条路径只出现一份；没任何可见命令时隐藏前缀；无权玩家硬输全命令也执行不了；空白文本直接拒且无副作用；有效文本按字面原样发一次；命令回执不算广播 |
| G1 | 从当前 `MinecraftServer` 按 UUID 查在线和离线玩家；记下位置快照后让玩家走动、切维度 | 只查到当前服在线玩家，离线查不到；原生对象跟着实时变，但自己之前拷下来的位置和维度快照不变 |
| G2 | 记下当前玩家和连接，投递前断线并用同 UUID 重连；再测跨服引用和死亡换实体 | 旧操作既不能授权也不能发给失效对象或重连后的新会话；新请求重新查当前玩家，按最新权限走 |
| G3 | 分别查未加载区块、已关闭服务器、错误线程发起查询，最后回主线程查正常位置 | 错线程和已停服在读之前就被拒；未加载区块明确返回未加载，绝不把区块加载出来；正常位置返回真实读数 |
| F1 | 查字段说明和范围，试各种字段放在一个文件里。首次生成、重复请求、改欢迎文案后重启，再关闭并重连 | 只在缺文件时生成默认值。重启后每项都读得回来，改一项不丢其他项。开启时每次加入 1 条欢迎，关闭时 0 条 |
| F2 | 两个模块请求同名配置。分别用错误注解、越界数字、写反的区间和坏文件测试，另测构造和写入失败，再修复重启 | 不串模块，不让半份配置生效。保住原文件和上一次的有效值。加载失败时欢迎停用，广播和权限照常工作 |
| F3 | 制造权限拒绝、服务冲突、监听器和配置错误，查日志、回执、管理结果及没有 GUI 时的双端运行 | 能定位模块、操作和出错字段。无凭据、配置正文、完整玩家数据或广播正文泄漏。普通玩家看不到堆栈，专服自己能处理配置 |

### Management 只读验收（D1–D11）

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| D1 | 跑 4 条 `/ltsx core` 查询；另装一个纯原生测试模组；Probe 反复绑定同一服务并调用多次 | 同版本快照里的模块数和服务数对得上；`services` 里 `BroadcastService` 只出现一行，提供方 Assistant，已绑定列表里 Probe 只出现一次；查询不返回对象实例，调多少次也不改列表；纯原生模组显示已加载但“未接入管理” |
| D2 | Assistant 和 Probe 各自声明同名指标；再试同一模块重复声明、冒充别的模块更新、塞任意玩家标签 | 不同模块同名指标互不覆盖；冲突声明、越权更新、乱加高基数标签全拒绝并定位来源，不污染别人数据 |
| D3 | 甲乙在线，Assistant 和 Probe 各成功广播 1 次；再测拒绝、0 投递、只有 1 人收到 | 前两次让累计广播数 `+2`、收件总数 `+4`，全记在 Assistant 账上；拒绝和 0 投递不加数；只发给 1 人时两个计数各 `+1` |
| D4 | 让一个 Gauge 依次经历：无样本 → 有效 0 → 停止采样 → 恢复采样（依然是 0）；期间持续发新快照、广播计数不动；最后暂停快照发布并往前拨测试时钟 | 新快照沿用旧值时不改原采样时间；Gauge 超时标过期，恢复采样哪怕还是 0 也恢复有效；一直没涨的 Counter 不算过期；停发快照后整份快照会过期；同一版本数值和时间戳不变，反复查询不触发计算或扫世界 |
| D5 | 弄坏 Assistant 的欢迎配置，再模拟某一项指标更新失败 | 模块照常运行，健康状态变“降级”并注明欢迎配置损坏；坏掉的那项指标标不可用或过期，别的指标、权限和广播全不受影响 |
| D6 | 用无权来源、伪造 RCON、命令方块、自动函数、失效会话直接要快照；再拿只有 `ltsx.assistant.status` 的玩家去查指标 | 全拦住拿不到受限数据；查状态权限不能拿来广播或写操作；返回值和日志里没凭据、正文或原始玩家数据 |
| D7 | 偷偷存下服务引用和指标句柄，停服再重开，拿旧句柄尝试更新 | 开服标识换新、计数归零；旧句柄直接作废，旧快照不会混成当前数据，服务和监听器不重复登记 |
| D8 | 不安装外部监控、数据库服务或 GUI，分别在无表请求和启用 SQLite 时运行四条管理查询及本服服务 | 命令和基础指标可独立工作，管理查询不执行 SQL，不依赖后台线程池，不开管理 HTTP 端口或写操作 |
| D9 | 测试模组模拟 Logica 和 LogicB：绑完 `HeatService` 后，提供方暂停模拟但保持采样，过会再恢复（不用装真实玩法或写入口） | 暂停时模块保持 `RUNNING` 且健康，`heat.paused` 变 `1`；还能查温度，新模拟请求被业务入口拒掉；恢复后原引用直接能用，服务清单和绑定关系自始至终没变 |
| D10 | 接入 `ltsx:module` 的测试模块只建私有管理器，报模块健康和 `heat.active_regions`，不登记任何服务 | `modules` 和 `metrics` 里能看到这个模块和指标，`services` 里没它；不用为了展示硬把内部管理器公开成服务 |
| D11 | 故意让第一份快照发布失败，恢复后再中断发布；期间正常测允许/拒绝广播，最后再恢复 | 第一次查询提示暂不可用，中途断更保留上一份快照并标异常；服务绑定和权限判断丝毫不受影响，成功投递照常只计一次，恢复后能看到最新累计数，不用重新登记服务 |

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

**每条用例怎么才算过关：** 写清测试环境、输入、预期、实测、结论和证据。异常场景可以用测试替身模拟，但真实权限、加载、命令、分端和跨世界行为必须在真实目标游戏环境里跑过。没留证据的一律算“未验证”。

---

## 机械动力和 Create-Fly 怎么接

### 机器由对应模块直接写，别硬包一层通用框架

**直接走方案 A：** LogicB 直接继承 [ZurrTum/Create-Fly](https://github.com/ZurrTum/Create-Fly) 的动力方块和方块实体，自己管注册 ID、加工逻辑、结构、模型、渲染器和 Mixin。`ltsxcore` 绝不依赖 Create-Fly。LTSX Create（拟用模组 ID `ltsxcreate`）只在真的有跨模块复用需求时再加，做一台新机器不用先造什么“通用机器框架”。

| 场景 | 谁依赖谁、归谁管 |
|---|---|
| 粉碎机接转轴、吃应力、参与过载 | LogicB 直接依赖 `create`，靠自己的原生方块实体加入上游动力网 |
| LogicD 复用 LogicC 的机械基类 | LogicD 声明依赖 LogicC；如果自己代码里还直接碰了 Create-Fly 的类，一并声明 `create` |
| 单台机器自己读转速、看能不能干活 | 机器所属模块直接调原生对象方法，别每 tick 去查什么 `MechanicalService` |
| 多个模块要查同一动力网状态，或要听上游机器加工完成通知 | 引用 `MechanicalService` 或加工完成 Fabric 回调的模块，声明依赖 LTSX Create；LTSX Create 自己依赖 `create` |
| 动力传递、转速更新、应力汇总、网络过载 | 全归 Create-Fly 原生动力网算，LTSX 不重复造一套动力模拟 |

### 盯死目标版本和提交

| 要核对的点 | 源码里的证据 | 我们的规矩 |
|---|---|---|
| 默认目标 `26.1` | [`0c30ffe` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/gradle.properties) 写明 `minecraft_version = 26.1`，[构建脚本](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/build.gradle) 用 Java 25 | 优先测这个提交或者维护者给的同版本构建，记下提交号、版本、文件摘要和实测组合 |
| 同分支后面的提交 | [`797422d` 的构建配置](https://github.com/ZurrTum/Create-Fly/blob/797422db248e873af58e860dbbfd8e05d4d35ab9/gradle.properties) 已经改成了 `26.1.2` | 这说明上游分支会往前推，**绝不能**按分支名或下载页“最新版”自动拉包 |
| 模组身份 | [模组元数据](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/resources/fabric.mod.json) 里 ID 是 `create`，入口包名 `com.zurrtum.create`，写着兼容 `>=26.1- <26.2-` | 元数据写兼容不代表每个小版本都测过联机；发版清单必须同时核对来源、精确构建和文件摘要 |

> 下面这些源码位置都是对照 [Create-Fly `0c30ffe`](https://github.com/ZurrTum/Create-Fly/commit/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e) 查的，目前只看了源码，还没实际编译开服联机测过。如果候选包在 `26.1` 跑不通，先保住 NEXT 默认的 `26.1` 基线，找对应的 `26.1` 修订重测。

### LogicB 开发原生机械的 6 个步骤

1. **声明依赖：** LogicB 在 Gradle 引锁定的 Create-Fly 构建，在 `fabric.mod.json` 的 `depends` 写上 `create`，两端发版清单装对应包。如果是别的模块只调 LTSX Create 的读数接口、且签名里没露出上游类，声明 `ltsxcreate` 就行；只要直接用了 Create-Fly 的类或调了带上游类参数的接口，就得加上 `create`。
2. **注册游戏内容：** 统一用自己模块的命名空间（比如 `logicb:crusher`）。需要上游早期注册回调时，LogicB 自己声明 `create_plugin`——[CreateRegisterPlugin](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/registry/CreateRegisterPlugin.java) 提供了方块、流体、数据加载器和实体属性回调。方块物品、方块实体类型、配方和客户端渲染器各自按原生阶段注册，千万别等到 `onStart` 才注册。
3. **定好哪面能接轴：** 在 `content/crusher/` 里选合适的动力方块基类，按 `IRotate` 实现 `getRotationAxis()` 和 `hasShaftTowards()`（比如水平贯通轴只允许轴线两头接，单面输入只认指定朝向）。写法参考 [MechanicalPressBlock](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/press/MechanicalPressBlock.java#L52-L60)。
4. **真正接入动力网：** 吃动力的方块实体继承 `KineticBlockEntity`，绑对 `BlockEntityType`，别把父类的更新和拆除逻辑弄丢了。[RotationPropagator](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L49-L86) 会检查两头轴向能不能对上，[邻居筛选](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/RotationPropagator.java#L428-L442) 也会校验旋转方块和动力方块实体。光去偷读旁边转轴的速度，并不会让你这台机器真正入网。
5. **算应力和推进加工：** 通过上游的基础应力注册或重写 `calculateStressApplied()` 定好基础负载，别两边重复算。[KineticNetwork](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L165-L175) 会拿“基础负载 × 理论转速绝对值”算实际应力。服务端按实际转速、最低工作转速和输入输出条件推进加工，停转或过载时绝不能继续扣料。
6. **其他类型机器和渲染：** 做动力源就继承 [GeneratingKineticBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/GeneratingKineticBlockEntity.java)，写清产出转速、容量和变化时的网络通知。特殊齿轮箱或多轴传动按对应原生机制写。模型、贴图、动画、界面归设备所属模块，渲染代码全放 `src/client/`。

**多方块结构必须单独实测：**
光继承基类不够——有些结构在 [ConnectivityHandler.partAt](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/connectivity/ConnectivityHandler.java#L409-L419) 里直接比对 `BlockEntityType` 身份，[ItemVaultBlock.isVault](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/logistics/vault/ItemVaultBlock.java#L119-L121) 甚至直接比对具体方块。先想清楚你是“同种方块自组”，还是“要跟上游原版方块混组”，然后把控制器选举、合并、拆分、重启读档全测一遍。如果一定要混组而上游判得太死，优先找上游维护者加扩展点，实在不行再由负责该联动的模块写精确 Mixin。

**现成的附属模组写法参考：**
可以参考 Crafts & Additions 的[轧机方块](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlock.java#L118-L128)（怎么定接轴面）和[轧机实体](https://github.com/chaevsfe/createaddition/blob/65fd6d84d629a4644a1c99f160ba6c2440024f67/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlockEntity.java#L37-L82)（怎么在原生更新里加工），以及 New Age 的[电动机实体](https://github.com/FmStudios-MC/create-new-age-fly/blob/e480fcbf4dc5813ac92171f567b1385973e2af26/src/main/java/org/antarcticgardens/cna/content/motor/MotorBlockEntity.java#L117-L145)（怎么做动力源）。注意这两个参考提交面向的是 `26.1.2`，只学思路，咱们项目还是按 `26.1` 验。

### 什么时候用 LTSX Create

只有多个玩法都要同一套机械读数、共用上游加工通知，或共用一处修复时，才把这些代码放进 `ltsx-create.jar`。它在 `onStart` 登记本服机械服务，在上游加工提交成功后发自己的 Fabric Event。如果 LogicB 只是接原生动力网，完全不用装 LTSX Create，也不用提前造什么 `MachineDefinition`、通用机器注册器或动态设备工厂。

- **读取规矩：** 在服务器线程确认区块已加载且方块类型对得上，再调原生方法读，对外返回不可变快照。只读查询绝不能触发区块加载、改动网络，也不能长期攥着方块实体引用。
- **遇到上游没提供接口：** 优先找维护者加上只读 Getter、快照或提交回调。共用钩子归 LTSX Create 管，只给某台机器用的钩子归机器所属模块管。严禁靠反射猜字段名、解析物品/护目镜提示文本，或者偷读 NBT 存档标签来当实时接口。
- **加工事件归谁定义：** LogicB 自研机器的加工事件，默认在 LogicB 自己的 `api/` 里定义，加工完触发。LTSX Create 只补上游机器的加工通知，同一个动作只能有一个发布方。如果 LogicB 已经依赖了 Logica，又想把加工进度报给 Logica，就改由 Logica 在 `api/` 里定义进度事件、LogicB 去触发——这样就避免了 Logica 反向依赖 LogicB。

### 现在能直接读到什么数据、还有哪些坑

| 想读什么 | 已核对的入口 | 注意的坑 |
|---|---|---|
| 实际转速和理论转速 | [KineticBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L335-L352) 的 `getSpeed()`、`getTheoreticalSpeed()` | 正负号代表旋转方向，别丢了；过载或世界冻结时实际转速也会变 0，**不能靠转速为 0 反推断网或过载** |
| 是否入网、是否过载 | [`hasNetwork()`](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L390-L396)、[`isOverStressed()`](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L439-L441) | 各自单独读。`hasNetwork` 为 true 只说明有网络 ID，不保证网络汇总数据已经就绪 |
| 方块基础应力 | [BlockStressValues](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/api/stress/BlockStressValues.java#L9-L31) 的 `getImpact`、`getCapacity` | 是 1 RPM 下的基础值，按方块配置键查，不能代替整网读数；没配时也可能返回 0 |
| 应力表所在整网数据 | [StressGaugeBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/gauge/StressGaugeBlockEntity.java#L77-L83) 的 `getNetworkStress()`、`getNetworkCapacity()` | 第一版只读应力表最近同步的整网负载和容量；读数只针对这个表连的网，不能套用到随便一台机器 |
| 任意机器所在整网数据 | [普通动力方块网络同步](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/base/KineticBlockEntity.java#L185-L215) 存了容量、负载和规模，[KineticNetwork](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L103-L179) 维护汇总 | 如果业务必须从任意机器读整网数据，先去上游补只读网络快照接口；没接口前老实返回“不支持”，别自己瞎重算 |

**千万别调出副作用：**
[TorquePropagator](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/TorquePropagator.java#L26-L41) 的 `getOrCreateNetworkFor` 调一下可能会新建网络；[KineticNetwork 的计算方法](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/KineticNetwork.java#L139-L163) 会顺手踢掉失效成员；动力方块算应力时还会改缓存。监控和只读查询严禁调这些方法！另外自己遍历已加载成员去求和也是错的，会漏掉上游保留的未加载区块里的负载。

### 计划提供的共用机械接口

| 拟定接口 / 事件 | 返回或发出什么 | 第一个用处 |
|---|---|---|
| `queryKinetics(ServerLevel level, BlockPos pos)` | `KineticSnapshot`：位置、采样 tick、实际/理论 RPM、连接和过载状态 | Logica 挑出运行中的设备，自己按公式算产热 |
| `queryNetwork(ServerLevel level, BlockPos pos)` | `NetworkSnapshot`：位置、tick、负载和容量（SU）；首版只支持应力表，网络规模等有可靠接口再加 | Assistant 展示负载（容量为 0 时别硬算百分比） |
| `sampleBatch(ServerLevel level, List<BlockPos> positions)` | 按请求列表一一返回结果；同一 tick 内复用同网汇总值，同时保留每台设备各自的转速 | 热力按活跃区段批量采样，避免每 tick 满世界乱扫 |
| `MechanicalProcessingCompleted`（Fabric Event） | 加工成功后的事件 ID、维度、机器坐标、类型、实际处理量、可确认的配方信息 | Logica 按自己的归属和奖励规则记专精进度 |

查询结果要明明白白分清：成功 / 区块未加载 / 不是动力方块 / 未接网 / 数据未就绪 / 不支持。机器没接网时，照样能返回标着“已断开”的单机转速快照；但查网络拿不到有效数据时，绝不能拿 0 伪装成成功。采样缓存只在当前服务器、当前维度和当前采样时段内有效，区块一卸载或网络一变立刻作废。

**上游加工事件先拿两个机器开刀：**
1. **先测磨粉机：** [MillstoneBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/millstone/MillstoneBlockEntity.java#L58-L153) 计时器归零后会进 `process()`，但找不到配方可能直接提前 return。所以必须只在服务端确认“原料真扣了、产物真交出去了”才发一次事件，绝不能把计时器归零、方法入口或随便哪个 return 点当成功。优先让上游加提交回调，暂时没有就由 LTSX Create 精准挂在成功分支上。
2. **再测压机：** [MechanicalPressBlockEntity](https://github.com/ZurrTum/Create-Fly/blob/0c30ffec022c7d2a3b09bb1fe027c6e34ffc285e/src/main/java/com/zurrtum/create/content/kinetics/press/MechanicalPressBlockEntity.java#L81-L196) 分工作盆、掉落物、传送带好几条路，必须把“模拟判定”和“实际提交”分清楚，防止压一次发好几份奖励。没人操作的机器绝不瞎猜“离得最近的玩家就是主人”；确认不了归谁，就只记机器生产量，不给玩家发经验。

### 机械动力验收表

`K1`、`K2`、`K6`、`K7` 测直接接入；其他项等共用联动或多方块上线时测。全部以 `26.1` 实际构建为准：

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| K1 | 测试发行包只装 LogicB + Create-Fly（不装 LTSX Create）；再测把 `create` 删掉 | 前者在客户端和专服都能正常注册、连接、放机器并运行；后者因为缺硬前置，在部署或加载阶段直接失败 |
| K2 | 放水平贯通的负载测试方块，分别从轴端和侧面插转轴，测正转、反转、断轴、冻结 | 只有允许的面能接轴并传到另一头；实际/理论转速、方向、连接和过载状态全跟上游一致 |
| K3 | 同一个网络加减负载，分别查应力表和普通机器 | 应力表读数跟上游一致；普通机器在缺接口时返回“不支持”；查询不会新建或重算网络 |
| K4 | 批量查跨区块设备，再测卸载区块后重载、把网络拆成两段 | 绝不触发区块加载，不串维度、不出过期数据；记下同样输入下的每 tick 耗时、调用次数和内存分配 |
| K5 | 磨粉机测无配方、停转、输出堵死、正常加工；压机测模拟分支和实际提交 | 没真提交就发 0 次事件，成功 1 次刚好发 1 次；没可靠归属就不给玩家发奖 |
| K6 | 开应力计算，给测试方块设基础负载 `4 SU/RPM`，在够用的网络里按 `64 RPM` 跑，再加负载让整网过载 | 单个方块给整网加 `256 SU`；过载后立刻停机不扣料；拆掉多余负载后恢复；拆掉测试方块后负载扣掉 |
| K7 | 看护目镜信息和旋转渲染，然后卸载区块、重连、重启世界 | 客户端和服务端显示一致；重载后机器只入网一次，存档和加工进度不错，专服没加载任何渲染器 |
| K8 | 分别测自组多方块和混组多方块：换控制器、拆开、重组、重启 | 只允许设计放行的组合，实体类型、容量、归属全对，不丢数据也不刷重复内容 |
| K9 | 测试模块只引 LTSX Create 的查询接口或事件类，分别测：正常组合、删 `ltsx-create.jar`、留着模组但不注册必需服务 | 正常时查询和订阅都好用，LogicB 机器不重复注册，同一动作只通知一次；缺模组时哪怕只订事件也在部署/加载期失败；缺服务则在绑定阶段报错并指明调用方和服务类型 |

---

## 第三方模组怎么接

业务模块可以直接依赖选定好的第三方模组，用它的公开 API、可访问的内部类、原生注册入口或基类；要是只改配方、标签、方块状态，直接写数据包就行。只有一项玩法用得到的接入，就放进那个玩法模块自己管；好几个模块需要一模一样的查询、通知或修复时，再抽到公共处维护。

| 需求 | 归谁管 | 怎么接 |
|---|---|---|
| 玩家权限 | `ltsxcore` | 统一接 LuckPerms；所有业务只调 `ModulePermissions`，不另接别的权限后端，也不留 OP 兜底 |
| 接转轴和动力网 | LogicB 等机器所属模块 | 直接依赖 Create-Fly，按[机械动力和 Create-Fly 怎么接](#机械动力和-create-fly-怎么接)干 |
| 多模块共用的机械查询和上游加工事件 | LTSX Create | 需要时提供查询服务和 Fabric Event，自研机器不用经它注册 |
| 皮肤、界面、音乐 | Assistant | 直接依赖选定测好的客户端模组（如 CustomSkinLoader），客户端专属类严禁漏进专服路径 |
| 季节和热力 | Logica | `heat/` 直接读已声明的季节模组状态，温度换算和采样规则全归 Logica |

**谁用谁负责升级验证。** 发版清单要记全每个第三方模组的精确构建、来源、文件摘要、模组 ID、跑在哪端、谁维护、有哪些硬前置。如果哪个模块直接用到了上游内部类，要把依赖的关键类、方法和注入点列出来，升级时一起重新编译跑回归。账号凭据绝不放进公共接口、事件或日志。

---

## 改原版机制和写 Mixin

负责具体玩法的模块，可以直接动手改 Minecraft 原版或已声明依赖模组的行为。顺序是：**先看原版扩展点、Fabric 回调、上游 API 够不够用；真不够，再在自己模块的 `mixin/` 里写精准注入。** 注入代码可以直接调自己功能包里的业务方法，但回调参数和抓出来的局部变量不准放进对外公共接口。

| 要改什么行为 | Mixin 写在哪 | 验证要注意什么 |
|---|---|---|
| 多个模块都要用的基础原版钩子 | `ltsxcore` | 统一触发时机，写清哪些参数允许改；干完的事实走特定 Fabric Event 通知出去 |
| 热力区段采样或熔炉步骤 | Logica | 直接调 `heat/`，动手前先查线程和区块状态 |
| 音乐接管、界面、客户端资源 | Assistant 客户端 | 只在物理客户端加载，确认接管成功再取消原版行为 |
| 自研机器的多方块识别 | LogicB | 只在原生扩展不够用时改目标判定，测齐自组、混组，且不能误伤上游原版设备 |
| 多模块共用的上游加工提交通知 | LTSX Create | 盯死目标提交号、逻辑服务端和真正成功的分支，一次提交只发一次事件 |

**一条规矩：** 同一个原版行为的接管、取消或替换，只允许由**一个**模块说了算，别两家打架。别人想要事后通知就去订事件，想要同步返回值就直接调方法或服务。构建和联机回归要查整套发版组合里有没有 Mixin 冲突；必要注入一旦挂了，直接拦住不让发版并报出失败目标。停服时清掉本服实例和回调引用，全局 Fabric 回调保持只注册一次，别想着去“卸载字节码”。

---

## 游戏数据和执行规矩

操作物品和世界直接用原生的 `ItemStack`、`ServerLevel`、`BlockPos`。只有像发物品、校验物品实例、成组提交这类规则真要跨模块复用时，再抽成公共方法。自定义属性、专精、热力、技能资源全由对应模块自己管。

### 线程和存盘规矩

- **改世界只在主线程：** 游戏状态只能在对应逻辑服务器线程里改，渲染和声音归客户端线程。后台线程只拿不可变输入，算完写回前必须复核服务器、会话、区块代次和状态版本。
- **改原生物品要说清归属：** 接口里写明传进来的 `ItemStack` 是原地扣掉、拿走所有权，还是只读不改。想留提交前状态就自己拷副本，跨线程只传不可变数据。
- **后台任务别乱开：** 容量、取消、停服收尾全按[多线程和 Scheduler 怎么用](#多线程和-scheduler-怎么用)办；第一阶段的短操作在主线程完成，SQLite 读写走核心专用线程。
- **数据保存。** [Storage 和 Database 分开使用](#存档和数据库怎么选)。原版存档负责玩家和维度等对象的状态，核心为数据库提供表、授权和事务。可重试的数据库写入带业务操作 ID，结果不明先对账。Management 只看统计和脱敏错误。
- **存盘和重载安全：** 同一个发行版存出来的新世界必须能自己完整读回来。加载坏了就保留原文件并报错，**严禁**拿一份空数据默默盖掉玩家存档。配置或数据包重载时，先校验整份新快照没问题，再一口气切换过去。

### 发放和绑定符文怎么做才防刷、防换物

**发放：** 建议管理员测试命令叫 `/ltsx logica rune`，要求有效玩家身份和 `ltsx.logica.rune.give` 权限。`ltsxcore` 验会话，Logica 在执行点用 `ModulePermissions` 复核权限，按定义造一枚带唯一实例 UUID 的符文塞进原版背包；背包满了就只把塞不进去的那部分掉地上。等别的模块也用得着时，再把背包发放抽成公共工具。

**绑定（重点防客户端选完以后偷偷换格子里的东西）：**
1. 服务端把可绑定符文的实例 UUID、背包槽位、专精状态版本、定义版本发给客户端；客户端提交时原样带回选中时的实例 ID、槽位、两个版本和本次请求 ID。
2. `ltsxcore` 按真实连接认出是谁发的，按“会话 + 请求 ID”去重——同一个请求 ID 换了内容直接拒绝。
3. Logica 在服务器主线程重新查背包实物和专精状态，逐项核对物品、数量、实例 UUID、等级、系列、冲突和目标槽位。**就算原槽位被换成了另一枚一模一样的同类符文（实例 UUID 变了），也必须拒绝。**
4. 先把数据和背包改动准备好，真正落笔前再核对一次版本并防重入。成组提交一旦失败就恢复原状；真提交成功了，再同步客户端并触发 Fabric Event。通知发失败只补发必要结果，不重复扣物或重复绑定。
5. 解绑必须把当初那枚原实例还回去；背包没空位就不让解绑。运行时的成组提交和磁盘断电恢复要分开测。

### 热力和世界操作

Logica 的 `HeatService` 直接收原生 `ServerLevel` 和 `BlockPos`。热力上线前要挨个测：同坐标不同维度、真实 0 度、未初始化、区块未加载、区块卸载再重载。查询绝不强行加载区块；参数不对或目标已经变了，写入不能改温度也不能把方块点着。

Logica 在 `heat/` 里批量采活跃区段、相邻边界和方块状态，算热传导、相变和点燃。需要读机器状态时：如果已经直接依赖 Create-Fly 就直接读；如果好几个玩法都需要同一套批量采样，就声明依赖 LTSX Create 并绑 `MechanicalService`。两条路都不准强行加载邻居区块。写回世界时核对区块代次和预期状态，遇到区块卸载过、重载过、或方块被别人改过的，直接放弃写入。

开发时先拿固定输入把**同步版**和跨区块传播验对，然后分段量耗时（采集、计算、写回、通知、内存分配）。只有实测证明“纯计算真的卡主线程了”，才按下面的[多线程和 Scheduler 怎么用](#多线程和-scheduler-怎么用)改并行并对比收益。

### 以后跨模块业务怎么配合

- **商店和经济（防扣钱不发货 / 发货不扣钱）：** 商店声明依赖经济模块，只引经济模块 `api/` 里的服务接口和数据类型；经济模块 `onStart` 登记服务，商店 `onReady` 绑定后直接调方法（不搞本地序列化）。经济服务自己查金额、余额、操作 ID 和入账，明明白白区分拒绝、余额不足、服务不可用。涉及扣款 + 发货两步时，由商店记下操作 ID 和进度，先请经济服务**预留资金**，确认货真发出去了再**结算**；确认没发货就**释放预留**；万一结果未知，先按操作 ID **对账**再决定要不要重试。不可重复发的奖励记下最终凭据。记住：普通事件通知代替不了交易确认，`ltsxcore` 也不会魔法般地让任意两个服务天然带分布式事务。
- **专精升级播报。** Logica 在服务器线程确认专精更新后，发送带有只读 `MasteryLevelUpEvent` 的 Fabric Event，写盘交给原版保存流程。事件包含事件 ID、玩家标识、专精 ID、旧等级、新等级和状态版本。需要公告时，由 Logica 的监听器把玩家、专精和等级交给 Assistant 的模板接口，依赖方向保持 `Logica → Assistant`。发奖励的订阅方按事件 ID 去重，需要补发时自行保存待发记录。

---

## 多线程和 Scheduler 怎么用

**什么时候引入调度器。** P1 的指标和快照在服务器线程更新，SQLite 有专用线程。后续先测量采集、计算、写回、通知和 I/O 的耗时，再决定是否接入 `LtsxScheduler` 的 I/O 池。计算池等 CPU 计算出现实测瓶颈后再引入。

### 谁干什么、数据怎么流转

| 角色 | 干什么 | 边界 |
|---|---|---|
| Fabric Event | 提供 tick、连接等触发点，事后分发完成通知 | 同步监听器只干快活；要扔后台任务就提交完立刻返回，别干等结果 |
| `ltsxcore` 的 Scheduler | 管本次开服的线程池、队列上限、任务归属、取消、完成队列和监控指标 | 不管热力公式、奖励归谁、写入顺序，也不替业务决定过期结果能不能合并 |
| Logica 等业务模块 | 定采样范围、切任务块、带版本号、写计算/合并/提交逻辑 | 对业务正确性负全责；后台只吃不可变快照，严禁碰实时游戏对象 |
| 逻辑服务器主线程 | 读实时状态、拍快照、复核结果、写回世界、发通知 | 绝不阻塞等后台；渲染和声音照旧归客户端线程 |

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

5 步走完一轮：
1. **主线程采样：** 按本 tick 预算拷出不可变输入，记好所属模块、开服标识、任务 ID 和输入版本（碰世界记维度和区块代次，碰玩家记会话标识）。后台闭包里严禁捕获 `ServerLevel`、`ServerPlayer`、方块实体或可变背包。
2. **提交入队：** 核心按模块和任务类型查配额，顺便给将来的完成结果预留槽位。立刻返回任务句柄或明确的拒绝原因，并区分“排队中 / 运行中 / 等主线程提交”三种状态，方便取消和查积压。
3. **后台执行：** 计算池干热传导、数值统计这类纯 CPU 活；I/O 池干数据库、文件读写并带超时。两个池子物理隔离，互不抢线程。计算函数只拿快照、吐结果或报错，不准改世界、不准发游戏事件。
4. **回主线程复核：** 后续 tick 消费完成队列，逐个核对开服标识、状态版本和业务前提。超出本 tick 预算的留到下一 tick，真正应用时再复核一遍。**严禁**在主线程调 `get()` 或 `join()` 死等后台线程。
5. **主线程写回与通知：** 模块合并结果、真正落盘或改世界。只有确实提交成功且需要通知的，才发一次 Fabric Event；过期、失败、取消一律不发成功事件。如果监听器里又要派新任务，照样重走容量检查。

### 拟议接口和资源红线

需要并行时，`ltsxcore` 给每次开服建一套独立的调度器。模块通过自己的 `ModuleRuntime` 拿绑定身份的入口，**严禁模块自己乱 `new` 线程池**。Scheduler 把按模块和池子汇总的指标交给 Management，不暴露任务闭包。下面是拟议操作（具体名字和参数到实现时敲定）：

| 拟议操作 | 干什么 |
|---|---|
| `submitCompute` | 传不可变输入、计算函数、主线程结果回调；可带区域/批次 ID 方便模块合并重复任务 |
| `submitIo` | 提交带超时的读写任务；有外部副作用时必须带操作 ID，写清幂等和失败处理 |
| `cancel` | 还在排队的直接踢出；正在跑的发协作取消信号；还没写回的结果作废；已经进主线程提交阶段的则老实报“取消不了” |
| 状态与指标 | 按模块和池子记：等待数、运行数、待提交数、排队/执行耗时、拒绝数、取消数、失败数、过期数 |

4 条硬限制：
- **有上限、讲公平：** 计算池、I/O 池、完成队列全都有界。限制每个模块在途任务数和快照大小，主线程按模块轮流消费结果；采样和写回分别设每 tick 的数量和时间预算。单个任务块必须切得够小，别让一个大块把整 tick 预算吃光。
- **队列满了怎么办：** 立刻返回“繁忙”。像热力采样这种新数据能盖旧数据的，按区域合并等下轮；重要的写入如果没塞进去，业务方自己持久化或明确报错。**严禁使用 `CallerRunsPolicy`** 把重活退回主线程自己跑（参见 [Java 25 线程池拒绝策略](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html)）。
- **权限和外部写入：** `ActionContext` 在原调用结束就没效了。延后执行的受保护操作必须有明确的可信续跑条件，执行前重新核对会话、权限和业务状态；说不清条件就老老实实同步跑或直接拒。取消和超时撤销不了已经落库的数据库写入，结果不明必须按操作 ID 对账，绝不闭着眼重试。
- **暂停和停服。** 服务器暂停时不能依赖 tick 处理积压。停服时按[收尾顺序](#公共基础设施怎么管)拒绝普通新任务、取消未提交计算、隔离过期结果。原版存档随对象保存，数据库单独限时收尾，处理完或超时就关闭执行池。未确认的外部写入按业务记录对账。

### 拿 Logica 热力计算举个例子

按照 Fabric 26.1 的 [ServerTickEvents](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-lifecycle-events-v1/src/main/java/net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents.java)，我们选在每个维度的 `END_LEVEL_TICK` 采样派任务，在后续 tick 的 `START_LEVEL_TICK` 处理算好的结果（允许一次计算跨多个 tick）：

| 时机 | Logica 干什么 |
|---|---|
| 第 N 轮末尾采样 | 只采活跃区段和已加载的相邻边界，读温度、材质和必要机械状态，记下维度、区块代次和状态版本 |
| 后台并行算 | 各分区从同一份快照里读，分别算出温度变化和候选相变。跨区边界上的热量交换**只算一次**，两边记下等量反向的变化；工作线程不改共享世界 |
| 后续 tick 开头校验 | 等同一批结果凑齐后按固定顺序合并，核对边界两边版本。只要任意一边卸载了或撞冲突了，整条跨区交换直接作废重采，**绝不能只改一边不改另一边** |
| 提交后 | 真正改温度、做相变和点燃；按区段或批次发通知，别每个方块每 tick 都广播。如果上一轮还没算完，就把新待采区域合起来，不重复排一样的活 |

### Scheduler 上线验收（T1–T8）

用到哪块测哪块：只开 I/O 池就测有界排队、拒绝、停服、恢复；开计算池时补测池子隔离和计算正确性。验收前先定死输入、机器配置、并发数、队列上限、每 tick 预算，拿同一份世界和负载对比“纯同步”和“并行”两版，盯紧主线程 tick 耗时的中位数、P95、P99、结果延迟和内存峰值。**只有结果对得上、各项预算不超标、瓶颈真的降下来了，才准切并行**；要是发现慢在采样或写回，就去优化采样和写回，别硬甩多线程。

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| T1 | 故意让计算跨好几个 tick，记下采样、计算、提交、发事件各自在哪个线程 | 服务器照常走 tick 不卡顿；后台只碰快照；写回和业务事件全在主线程且顺序正确 |
| T2 | 把 I/O 池堵死，同时照常交计算任务；再分别把两个池子压爆 | I/O 和计算互不抢线程；队列有界，塞满了立刻返繁忙，主线程绝不代跑 |
| T3 | 一个模块猛塞大堆结果，另一个模块持续交小任务 | 完成队列受限，每 tick 按配额轮流处理，小任务模块不被饿死；指标一眼看出谁在排队、谁被拒 |
| T4 | 任务算完前，故意卸载重载区块、改方块、玩家重连或撤权 | 过期或失权的结果绝不写回，不发成功事件；同 UUID 不能蹭旧操作 |
| T5 | 分别取消排队中、运行中、待提交的任务，再测计算函数抛异常 | 取消后零世界写入；异常可定位；完成队列占用的槽位正常释放；后面新任务照常跑 |
| T6 | 模拟服务器暂停、带着在途任务停服、同一进程再重开服 | 积压可控，停服不死等；旧结果和旧监听器碰不到新服务器 |
| T7 | 固定输入对比同步版和并行版热力，故意打乱完成顺序、造边界冲突 | 数值跟同步基准在允许误差内一致；边界不重复算、不单边写；成功批次只通知一次 |
| T8 | 模拟外部写入其实成功了、但回包超时，重启后跑恢复 | 靠操作 ID 查出真实结果，不重复扣款或发奖；实在查不清的留待核对记录 |

---

## 网络通信和分端

第一阶段步骤 4.4–4.6 用 Networking 接管发行握手和聊天通信，统一管可复用的编解码、方向、通道归属、限流和分发，并把按模块拆开的流量指标报给 Management。业务模块依然可以直接用 Fabric 原生网络 API。游戏内管理面板的查询和写操作也复用 Networking：服务端 Management 管鉴权和分发，客户端 GUI 只管画界面，客户端只能拿到允许它看的数据和操作回执。记住：**直接调用、Service 和 Fabric Event 都不会自动跨客户端和服务端。**

**网络实施顺序。** [P1 步骤 4.4–4.6](LTSXCORE-P1.md#步骤-44-至-46-networking) 保留原版直发，已完成逐连接协议校验并记录[直发基线](LTSXCORE-P1.md#步骤-44-至-46-验证记录)。后续独立验证紧凑索引、小包聚合，再验证全连接传输和 Zstd，最后单独评估[延迟区块缓存](TODO-DCC.md)。GUI 与管理写操作仍按原阶段推进。


- **通道注册：** 按 [Fabric 26.1 PayloadTypeRegistry](https://maven.fabricmc.net/docs/fabric-api-0.144.0%2B26.1/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) 分清配置阶段（Configuration）和游戏阶段（Play），以及 C2S / S2C 方向。两端用同一发版清单里的必需协议定义，专服绝不加载客户端处理器。
- **服务端鉴权：** 永远按真实网络连接认玩家，逐个查会话、包大小、频率、当前状态和业务权限。客户端传上来的“我是谁”、“我有权限=true”或物品描述，一律不当信任凭证。
- **版本一致：** 发行标识或必需协议对不上，在进业务会话前直接踢掉并记差异。不做跨版本协商，也不做旧协议转换。
- **性能优化：** 先量直发时的流量、延迟和 CPU；真需要合包或分片时，严格限制累计大小、数量和超时，并按会话隔离；一断线立刻清干净并拒收过期包。

---

## Grafana 和游戏内开发面板

**按顺序慢慢接，别一口吃成胖子：**
1. 第一阶段先验通 4 条管理命令和只读快照。
2. 要看历史曲线了，再加只读指标导出和 Prometheus + Grafana。
3. 第四阶段复用 Networking 接入游戏内只读开发人员 GUI。
4. 管理写操作（Management Actions）最后单独评审上线，绝不能因为装了面板就顺带开了写权限。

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

### 外部监控（Prometheus + Grafana）

1. **导出 `/metrics`：** 只在内网/受控网络开只读 `/metrics`。导出器只读当前服务器最新那份脱敏快照，只吐清单放行的指标。**严禁**因为监控来抓一次就去调模块方法、等主线程、扫世界或碰服务实例。就算外部监控全挂了，游戏、命令和本服查询也丝毫不受影响。
2. **Prometheus 抓取：** [Prometheus 走 HTTP 定期拉指标](https://prometheus.io/docs/introduction/overview/)存时序。同时导出快照生成时间、Gauge 最后有效采样时间和可用状态，方便分清“抓不到了 / 服务器暂停了 / 样本过期了”。严格限制谁能访问导出端口，绝不对公网暴露（见 [Prometheus 安全模型](https://prometheus.io/docs/operating/security/)）。
3. **Grafana 看板：** 接上 [Grafana 的 Prometheus 数据源](https://grafana.com/docs/grafana/latest/datasources/prometheus/)。首页放实例信息、TPS、MSPT、内存、在线人数；往下按模块看启停/健康、业务吞吐、任务积压、存储延迟、网络流量。还没采的项目显示缺失，别拿 0 糊弄。
4. **告警：** 按基线负载定持续时间和阈值，重点盯快照过期、持续降级、队列拒绝飙升、存储失败、网络异常。注意处理重启后 Counter 归零的问题，别拿两次开服的累计数直接相减。

**命名和标签避坑：** 导出时统一名称、单位和类型，比如 Assistant 的 `broadcasts_total` 映射成 `ltsx_broadcasts_total{module="assistant"}`。标签只放有限枚举值（模组名、固定任务类别、收发方向等）；**开服标识、玩家、区块坐标、请求 ID、报错文案、广播正文绝不能当标签**——不然每个组合都裂出一条新时序，直接把 Prometheus 撑爆（见 [Prometheus 指标命名与标签建议](https://prometheus.io/docs/practices/naming/)）。

### 游戏内开发人员 GUI

界面和渲染全放客户端，专服只吐数据。业务模块只要往 Management 报过数据，面板里自动能看，不用各家自己写一套界面发包协议。**第一版面板纯只读。**

配置页面以后单独做，可以复用 P1 整理好的字段名称、类型、分类和范围。能查运行状态不代表能看配置值或改配置。将来支持编辑时，服务器还要单独授权、检查新值、存盘和记录操作。

| 页面 | 看什么、怎么点 |
|---|---|
| 概览 | 当前服务器、快照生成时间、性能和健康摘要；点开异常模块直达详情 |
| 模块与服务 | 查依赖、启动状态、提供和绑定的服务、业务指标及其新鲜度和脱敏报错；按模块切去查对应的任务、存储、网络明细 |
| 公共资源 | 按线程池、存储用途、网络通道找积压和报错；点所属模块直接跳回同一个模块详情页 |
| 诊断 | 看权限范围内的报错摘要；操作审计记录单独鉴权，隐藏敏感参数 |

客户端走 Networking 发：请求 ID、视图名、筛选条件、分页和本地已知版本号。服务端按真实连接认出玩家，每次都复核 `ltsx.core.inspect`，限流限包大小，只下发允许看的数据，连带返回开服标识、快照版本号、时间和分页信息。客户端丢掉旧会话或乱序迟到的旧回包；翻页如果跨了快照版本就重新拉一遍。关掉界面停刷新，断线或被撤权立刻清掉本地缓存视图。

### 以后怎么做管理写操作（Management Actions）

**读和写彻底分开授权。** 管理命令、游戏内 GUI 和以后的外部管理后台共用同一套 `Management Actions`。Grafana 只拿来看图——它的[原生面板动作](https://grafana.com/docs/grafana/latest/visualizations/panels-visualizations/configure-data-links/)默认支持无认证请求，我们绝不把它连到高危写操作上。以后要从外部下发写操作，必须另建带身份认证和加密传输的管理入口，把运维账号映射到明确允许的动作和资源范围，不能冒充玩家或本机控制台。

写操作落地走 4 步：
1. **白名单登记操作：** 由所属模块或基础设施显式登记动作 ID、目标范围、参数限制、所需权限、执行线程和返回格式。登记一个 Service 不会自动公开任何写操作。只开明确声明过的动作，绝不提供万能命令、反射调用、任意 SQL 或覆盖整份配置。另外“暂停某项模拟”只是关掉业务开关，不是卸载 Fabric 模组。
2. **逐次硬核校验：** 玩家走 `ModulePermissions` 按动作查权，控制台和外部身份走各自策略，默认一律拒绝。到执行点再重查一遍真实身份、目标开服标识、资源版本和参数，严格遵守[逐次授权原则](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)——能看热力指标，绝不等于拥有 `ltsx.logica.heat.pause`。
3. **去重和执行：** 按“操作者 + 请求 ID”去重——一模一样的重试返回原进度或结果，同 ID 换参数直接拒。改世界的操作切回主线程；耗时操作先返回“已受理”并支持查进度。动手前再次复核权限、会话和目标状态；已有外部副作用的按持久化凭据对账。
4. **回执和审计：** 不管成功、失败还是被拒，全记审计日志：请求来源、操作人、目标、动作、脱敏参数摘要、时间、请求 ID、结果。结果状态明确区分“已受理 / 完成 / 拒绝 / 失败 / 待核对”，只有业务真正确认完事才标成成功。

串个场景看看效果：开发人员在游戏内面板看到 Logica 热力队列积压了，点进去看对应 Scheduler 数据，然后如果后面开放了“暂停热力模拟”，点一下由 Management 查权限再转给 Logica。Logica 停掉新采样、把在途任务收尾并确认已暂停——整个过程不用动服务绑定，就算热力模拟只在 Logica 内部用也能管得住。别的模块照常跑，命令和 GUI 在下一份快照里同时看到已暂停。

### 后续接入验收

这 7 项跟着对应功能上线时再验，不算在第一阶段里（Scheduler 自身的并发正确性还是看上面的 `T1–T8`）：

| 编号 | 怎么测 | 必须看到什么结果 |
|---|---|---|
| R1 | 两个模块同时用 Scheduler，分别按模块和按执行池查 | 同一批任务的归属、数量和等待状态两边对得上；调一个模块的预算不影响另一个模块 |
| R2 | 两个模块用同名存储键，故意加 I/O 延迟、造写入失败、在有未确认写入时停服 | 每笔逻辑写入都能追到对应的 I/O 任务，线程池和队列上限归 Scheduler 统一管；命名空间隔离、连接池总量不算重、报错归属没错；重启恢复按操作 ID 对账不重复提交 |
| R3 | 给不同通道发同样大小的数据，再测方向错误、触发限流、走没接统计的原生网络 | 纳入管理的流量按模块、方向、通道准确统计，拒绝有明确原因；没接统计的原生路径不造假数；消息正文不进指标 |
| R4 | 让 Prometheus 来抓，拿抓到的记录对照命令和 Grafana；再测暂停、重启、断开监控 | 指标名、单位、数值一一对应；能看出新鲜度和重启归零；监控挂了不卡服，导出端口不能写 |
| R5 | 游戏内 GUI 测翻页、回包乱序、中途撤权、重连，再测专服启动 | 同版本号跟命令读数一致；迟到的旧回包盖不掉新页面；越权查询直接拒；专服绝不加载 GUI 类 |
| R6 | 只给查询权限，分别从命令、GUI、外部入口试着暂停热力；再测伪造身份、越权范围、过期版本 | 所有入口全拦住，业务纹丝不动，留下可追溯的拒绝审计记录 |
| R7 | 授予指定操作权限后，分别测：原样重试同一请求、同 ID 改参数、排队中途撤权 | 同一请求最多执行一次；改参数和撤权后还没跑的直接拒；分清已受理和已完成，回执、状态和审计全一致 |
