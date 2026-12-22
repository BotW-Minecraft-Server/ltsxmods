# LTSX NEXT · ltsxcore 第一阶段 P0 开发方案

**已完成步骤 1–8。** 目标为 `next` 分支、Minecraft Java 版 **26.1**、Fabric、Java 25。参见[构建与运行](../README.md#构建与运行)、[平台验证记录](#平台验证记录)、[生命周期验证记录](#生命周期验证记录)、[服务注册表验证记录](#服务注册表验证记录)、[命令验证记录](#命令验证记录)、[权限验证记录](#权限验证记录)、[原生命令验证记录](#原生命令验证记录)和[广播与事件验证记录](#广播与事件验证记录)。步骤 8 已按[总体方案](LTSX-NEXT.md#第一阶段验收标准)完成[发行回归和全部 32 项验收](LTSXCORE-P0-ACCEPTANCE.md)。

**P0 只交付核心、构建工具和模块模板。** 主工程必须能在没有业务模块时正常启动、联机和关闭。本文的 Assistant 和 Probe 分别代表临时服务提供方和调用方，所示类名、权限节点和命令均用于隔离验收。只在仓库外的工程副本中按需生成这些模块，完成用例后保留验证记录。正式仓库无需预建 Assistant、Logica 或其他业务项目。

| 需要决定的事 | 阅读位置 |
|---|---|
| 第一批工作怎样拆分，做到哪一步再继续 | [开发顺序](#开发顺序) · [工程结构与交付](#工程结构与交付) |
| 当前进程和每次开服各创建什么 | [模块与生命周期](#模块与生命周期) · [服务注册表](#服务注册表) |
| 如何授权玩家、控制台、命令方块与函数 | [权限与操作身份](#权限与操作身份) · [命令接入](#命令接入) · [原生来源与函数](#原生来源与函数) |
| 怎样证明四组 API 能协同工作 | [广播与 Fabric Event](#广播与-fabric-event) · [步骤 7 实测](#广播与事件验证记录) · [步骤 8 实测](LTSXCORE-P0-ACCEPTANCE.md) · [验收与移交](#验收与移交) |

P0 只交付 **Module 与 Lifecycle、Service Registry、Permission、Command**。发行校验、连接识别和平台适配都留在核心内部。业务模组直接使用原生玩家、世界、消息、Brigadier、Fabric Event 和 SLF4J。Config、Management、欢迎消息和四条管理命令归 P1。此时不创建 Scheduler、Storage、Networking 框架、外部面板、GUI 或机械动力工程。

## 开发顺序

每一步都留下能重复验证的结果。先用最小测试模组验证失败路径，完成广播后再用打包好的正式组合与测试组合做整体验收。

| 步骤 | 本次交付 | 进入下一步前必须看到的结果 |
|---|---|---|
| 1. 建立分端构建 | Gradle 多工程、`ltsxcore` 空入口、服务端与客户端装配、固定工具链和发行记录 | 同一份核心 JAR 能在专服和远程客户端加载。专服安装 LP，客户端没有 LP。打包产物与声明一致 |
| 2. 验证平台时序 | 记录 Fabric 启停、命令注册、LP 可用时机。做最小发行握手和连接清理。用临时测试入口核对原始命令来源 | 正确组合能连接。缺 LP 的服务器拒绝启动，错版客户端不能进服。能区分玩家、控制台和来源不明的命令。记录目标构建的回调顺序 |
| 3. 实现模块与生命周期 | 发现入口、冻结声明、创建每服对象、关闭与失败回滚。用模板在隔离工程生成两个临时模块 | 故意让第二个模块启动失败，两个对象都恰好清理一次。同一进程再开服时对象全部换新 |
| 4. 实现 Service Registry | 在隔离工程登记和绑定共享实例，覆盖缺失、冲突、错误阶段、线程和旧引用 | 调换提供方与调用方的创建顺序仍取得同一对象。缺失或冲突时无业务入口。此时完全不需要管理目录 |
| 5. 接通第一条命令 | 建立 `/ltsx` 根、路径归属、原生参数和执行绑定。移除步骤 2 的临时诊断命令，在隔离工程验证 `/ltsx assistant status` | 获准的玩家与本机控制台能看到本服在线数。重建命令树后只执行一次，重开服后读取新实例。未知来源被拒绝 |
| 6. 接通 Permission | 冻结节点声明，为所有面向玩家的 LTSX 命令接入 LP。核验会话，管理 `ActionContext` 的签发和失效 | 玩家命令缺少已声明节点时注册失败。仅 `ALLOW` 可执行。预检后撤权、切换执行实体、重连或复用旧上下文均无法取得额外授权 |
| 6.5. 支持原生命令来源 | 接入 RCON、命令方块及矿车、数据包函数。按策略校验原生等级并提供同步业务复核 | 两种控制台可区分。方块保留原始位置。函数编译和执行分别检查权限。玩家经 `/function` 或 `/execute` 仍须通过原始玩家的 LP 检查 |
| 7. 核心 API 综合集成验收 | 在隔离工程用临时 `BroadcastService` 串起模块生命周期、服务绑定、命令和权限，分别经 Assistant 直调与 Probe 转调，使用本服 Fabric Event 通知 | 两人在线时各收一次正文，服务返回 2，正常监听器各收到一次通知。拒绝和零投递均无成功事件。核对重连、重开与异常隔离 |
| 8. 发行回归与清理 | 在隔离工程补全方块、公开类型、跨端与循环依赖测试。移出项目内的测试源码、测试依赖和临时入口 | [32 项 P0 用例](#验收与移交)都有记录。确认仓库及制品没有测试代码，零业务模块仍能构建、启动、联机、关闭与重启 |

## 平台验证记录

使用 macOS ARM64、Temurin 25.0.4.1、Gradle 9.7.1、Loom 1.18.4、Minecraft 26.1、Fabric Loader 0.19.5 和 Fabric API 0.145.1+26.1。测试专服仅监听本机回环地址。运行时制品版本和校验值见 [gradle.properties](../gradle.properties)。

| 检查 | 本轮观察 |
|---|---|
| 服务端权限依赖 | [LuckPerms Fabric 5.5.85](https://modrinth.com/plugin/luckperms/version/DzQPkkXY) 内含 `fabric-permissions-api-v0` 0.7.0，另要求 `fabric-permission-api-v1`。专服单独装配 [Fabric Permission API v1 1.0.4+25ffbac14c](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-permission-api-v1/1.0.4+25ffbac14c/)，保留原 Fabric API。编译期 LP API 为 5.5 |
| 启动与关闭 | 步骤 2 的顺序为核心初始化、命令注册、`SERVER_STARTING` 检查版本、LP 启用、`SERVER_STARTED` 取得 Provider、`SERVER_STOPPING`、LP 关闭、`SERVER_STOPPED`。步骤 6 已将专服版本检查提前到核心初始化阶段 |
| 实际联机 | Loom 双端以及装配后的 JAR 均完成配置握手并进入游戏。客户端未安装 LP 和独立 v1。退出后记录断连。装配验证使用隔离工程生成的 `logic_b` 和临时客户端测试入口 |
| 失败路径 | 从专服装配副本移除 LP，核心在启动时指出缺少对应 JAR。将开发客户端版本改成不同值，服务端在进入游戏前拒绝并向客户端说明原因。该次拒绝后原版日志另有一条 `handleDisconnection() called twice` 警告，没有进入游戏阶段 |
| 命令来源 | 步骤 2 的临时诊断命令实测玩家为 `PLAYER`、本机控制台为 `LOCAL_CONSOLE`、命令方块为 `UNKNOWN`。控制台用 `execute as` 切换为玩家时保留控制台来源。该步未测试 RCON。步骤 5 已移除诊断命令和开关 |
| 模板与构建 | 在隔离目录创建并构建 `logica` 和 `assistant`，两者自动进入开发启动和双端装配。另测中文显示名、重复目录、越界路径、关键字和保留名。主工程只保留[生成器](../gradle/create-module.gradle.kts)和[模板](../templates/module/)，不预建业务模块 |

本轮验证覆盖平台前置。跨模块绑定、LP 玩家授权和广播分别见步骤 4、6 和 7。握手状态、发行校验和命令来源的 11 项测试已在步骤 8 的隔离工程复跑，主工程不再保留其源码和依赖。核对发行清单时，开发运行只在没有清单的 Loom 环境下使用 `dev-<模组版本>`，正式组合从两端共同的制品记录生成发行 ID。

## 生命周期验证记录

| 场景 | 步骤 3 实测结果 |
|---|---|
| 主工程独立运行 | 无业务模块的发行专服完成 LP 检查，进入运行状态，收到 `stop` 后正常关闭。两端组合只有核心和各自规定的平台依赖 |
| 模板与客户端 | 在外部工程用 `createModule` 生成两个临时模块。打包后的双端均发现相同声明。客户端完成本机联机，全程没有创建本服对象，也未安装 LP |
| 正常停服 | 两个模块共用同一开服 ID。依次启动甲、乙，再依次就绪甲、乙。停服时先对乙、甲执行 `onStopping`，再对乙、甲执行 `onStop` |
| 失败回滚 | 在乙的 `onStart`、`onReady` 分别注入异常。两次均未进入运行状态，乙、甲各执行一次 `onStop`，跳过 `onStopping`。其后的平台关闭事件没有触发重复清理 |
| 入口校验 | 构建拒绝同一模组的重复声明。只改发行清单中的入口类名时，核心在执行声明前报告提供方与类名不符 |
| 同进程重开 | 隔离工程 14 项生命周期测试通过。一个 JVM 连续创建两个服务器作用域，开服 ID 与模块实例全部换新，旧上下文持续失效。另测工厂异常、平台未就绪、声明冻结和清理异常。此项为作用域测试，专服启停另用真实游戏验证 |

原版可能在 `SERVER_STARTED` 前打印 `Done`，也可能捕获启动异常并正常退出进程。验证启动是否成功时同时检查核心进入运行状态的日志、失败阶段和实际清理次数。

## 服务注册表验证记录

步骤 4 在仓库外的隔离工程中用模板创建两个临时模组。调用方显式依赖提供方的工程和 Fabric 模组。主工程没有加入这两个模块，也没有新增测试入口。

| 场景 | 验证结果 |
|---|---|
| S1、S2 的实例绑定 | 在实际 26.1 专服上交换两个模组的启动顺序。分别通过接口、具体类和重复绑定取得同一原对象。进入运行阶段后，调用方在服务器 tick 中直接调用成功 |
| S3 缺少服务 | 保留提供方及公开类型，跳过服务登记。调用方在 `onReady` 失败，报告开服 ID、调用方和请求类型。两个模组均逆序清理一次 |
| S4 重复登记与运行期保护 | 两个模组登记同一接口时，第二个模组在 `onStart` 失败，错误列出双方。正常启动后尝试重新查表和覆盖均被拒绝，已绑定引用仍可调用 |
| S5 资源归属 | 提供方创建共享实例和私有实例。正常停服及部分启动失败时，两者都由提供方各关闭一次。停服开始后，提供方通过 `isRunning()` 拒绝旧调用 |
| 隔离自动化 | 33 项注册表用例和原有 11 项回归用例通过。另测线程与回调身份、精确类型、绑定方去重、模块捕获异常、清理异常、同进程重开和并存作用域隔离 |
| 主工程 | Gradle 子工程只有 `ltsxcore` 和 `distribution`。以正式装配启动专服，零业务模块进入运行状态，随后正常关闭 |

步骤 4 覆盖 S1–S5 中的注册表行为。步骤 7 在同一条广播路径中复核了服务绑定、玩家会话、授权与事件订阅次数。

## 命令验证记录

步骤 5 在仓库外使用 `createModule` 生成临时 Assistant。测试使用装配后的 Minecraft 26.1 专服和两个本机 Fabric 客户端。普通玩家、管理员和本机控制台分别作为发起者。测试模块、客户端观察器及故障注入只在隔离副本中运行。

| 场景 | 实测结果 |
|---|---|
| C1 状态查询与回执 | 两名玩家在线时，普通玩家、管理员和控制台分别收到在线数 2。每次仅发起者收到一次回执。零人在线时控制台读到 0，原版 `execute store result score` 记录返回值 1 |
| C3 树重建与原生参数 | 执行 `/reload` 前后，两个客户端都能看到唯一的 `status` 补全项。普通玩家的帮助和三方查询各执行一次。隔离子树的原生字符串参数按原样保留空格和样式标记，处理器异常后其他命令仍可执行 |
| 来源与线程 | 玩家和控制台分别用 `execute as` 切换实体，回执仍发给原始来源。实际命令方块的成功次数为 0。缺少真实入口的玩家栈或服务器栈、替换来源、错误线程均不能进入处理器 |
| 实例有效期 | 同一进程在一个测试服务器对象上连续建立两个开服作用域，复用同一棵树，第二次命中新对象。就绪前、开始停服后和关闭后均拒绝调用。另用两次真实专服启动验证开服标识和处理次数重新建立 |
| 隔离自动化 | 26 项命令声明与构树用例、11 项原有回归用例通过。覆盖路径冲突、登记结束后写入、替换策略、根与中间节点及叶子的未绑定执行器、跨路径或跨树借用、重定向、保留可变节点后改写等。模块捕获重复声明异常后，整批声明仍然作废 |
| 主工程 | Gradle 仅含 `ltsxcore` 和 `distribution` 两个子工程。零模块正式组合通过 LP 检查并正常开服和关闭。测试业务命令和临时诊断命令均不可用 |

以上为步骤 5 对 C1 和 C3 的构树、帮助、补全及执行次数的记录。步骤 6 起，玩家查询状态也必须取得 `ltsx.assistant.status` 授权。空白输入、投递与事件的实测结果见[步骤 7](#广播与事件验证记录)。

## 权限验证记录

步骤 6 使用仓库外的隔离工程，通过模块模板生成临时 Assistant 与 Probe。专服运行 Minecraft 26.1、Fabric Loader 0.19.5 和 LuckPerms Fabric 5.5.85。两名玩家使用未安装 LP 的本机 Fabric 客户端连接。Assistant 直接调用本服对象，Probe 通过 Service Registry 绑定同一对象。两条路径都在业务入口复核原始操作的权限。

| 场景 | 实测结果 |
|---|---|
| 隔离自动化 | 53 项权限声明与命令策略用例、9 项 LP 后端用例、11 项既有回归用例全部通过。覆盖无效节点、重复声明、跨模块引用、未登记引用、用户未加载、查询选项缺失和后端异常 |
| 启动检查（A1） | 移除 LP 制品时发行清单校验失败。只将测试制品的版本元数据改为 5.5.84 并更新测试清单时，专服在核心初始化阶段拒绝启动。禁用测试制品的初始化入口时，`SERVER_STARTED` 因 Provider 未就绪而失败 |
| 玩家授权（A2–A5） | 个人授权和组继承都能使两条路径通过同一节点。未定义、显式拒绝和撤权均阻止执行，OP 也不例外。撤权后重用先前解析成功的命令仍被拒绝。切换游戏模式时，带上下文的组授权随之失效或恢复 |
| 后端与身份（A6–A7） | 运行中临时移除 Provider，玩家对象和有效操作的查询均报告 `UNAVAILABLE`，恢复后可再次查询。切换执行实体不能借用其他玩家权限。伪造、跨线程、嵌套借用和处理器退出后复用均失败。内层调用结束后外层身份恢复。重生及同 UUID 重连后旧实体均失效 |
| 非玩家来源（A8） | 本机专服控制台可查询状态和执行控制台专用命令，不能执行两条玩家专用命令。先用原版 `list` 确认本机 RCON 连接有效，再验证四条 LTSX 路径全部被拒绝。四个真实命令方块均已触发，成功次数均为零 |
| 可见性与状态（C1、C3） | 仅在隔离服务器给默认组授予状态节点后，无 OP 的玩家可查询两人在线。帮助和补全按玩家过滤，重载后仍保持差异。无权玩家直接发送完整命令也无法执行 |
| 主工程 | 只有 `ltsxcore` 和 `distribution` 两个子工程。零业务模块的正式组合正常启动和停止，无临时命令、测试权限或默认组授权 |

以上非玩家结果记录的是步骤 6 当时的策略。步骤 6.5 起，RCON 与本机控制台共用控制台策略，命令方块和函数可按原生等级使用模块显式开放的命令。广播正文、投递次数与 Fabric Event 见[步骤 7](#广播与事件验证记录)。

## 原生命令验证记录

步骤 6.5 在仓库外使用临时模块 `nativeprobe` 和数据包，专服与测试客户端均为 Minecraft 26.1、Fabric Loader 0.19.5，专服使用 LuckPerms 5.5.85。只在隔离专服上启用本机 RCON。命令处理器记录实际来源和原始位置，并通过 `checkPolicy` 复核策略。玩家客户端未安装 LP。

| 场景 | 实测结果 |
|---|---|
| 自动化 | 隔离工程通过 21 项新用例和原有 11 项回归用例。覆盖五种原生等级、策略声明、未登记节点、错误阶段查询及伪造入口 |
| 本机控制台与 RCON | 两种来源均可直接执行等级 2、3、4 及允许控制台的命令，均被玩家专用策略拒绝。经 `/execute` 切换维度和嵌套调用函数后仍能区分两种来源 |
| 固定命令方块与矿车 | 脉冲、循环、连锁和激活铁轨上的矿车均触发。开关 `TrackOutput`、切换执行实体、跨维度改变执行位置或转调函数后，仍可核对固定方块的原始位置。两段连锁分别报告自己的坐标。矿车没有固定方块坐标。关闭 `minecraft:command_blocks_work` 后处理器不再执行，恢复后正常 |
| 函数编译和执行 | 分别用编译等级 2 和 3 开服。玩家专用、玩家兼控制台及控制台专用命令在两组中均不能编入函数。等级 3 的命令仅在第二组编译成功。RCON、命令方块和定时任务调用该函数时，前后的普通命令均执行，等级 3 的处理器被拒绝。已核对 `load`、`tick`、宏、嵌套、`return run`、重载和延时调度 |
| 玩家与 LP | 普通玩家及 OP 均需 LP 授权。切换到盔甲架、经嵌套函数执行时仍按原始玩家判断。授权后可执行混合策略，不能使用 `nativeOnly`。撤权后已编译函数的返回值由 1 变为 0，重新授权后恢复 |
| 业务复核 | 处理器核对了当前策略和其他来源策略。复制操作字段、重用上一次处理器的操作、跨线程及停服后复核均失败。非玩家调用只接受玩家节点的 `check(action, node)` 返回 `INVALID_ACTOR` |
| 发行与模板 | 更新后的模板可生成并编译空模块。主工程只有 `ltsxcore` 和 `distribution` 两个子工程。零业务模块正式组合在临时目录正常启动、重载和停服，没有 `/ltsx` 根命令。实机使用的核心 JAR 与主工程发布包的 SHA-256 一致 |

本步骤只验证来源与权限。原版函数不显式返回结果时，即使内部命令成功，命令方块的 `SuccessCount` 也可能为 0。需要传递执行结果时，在各层函数内使用 `return run`。

## 广播与事件验证记录

**步骤 7 通过。** 2026-12-20 在仓库外从模板生成 Assistant 和 Probe，分别充当服务提供方和调用方。用打包后的专服与两个独立客户端联机。甲发命令，乙只收件。客户端分别记录正文和回执，服务端记录提交人数、事件 ID、入口、线程和返回值。所有连接和 RCON 均限本机，客户端未安装 LP。主工程没有新增业务模组、广播命令或事件系统。

### 综合验收

| 用例与输入 | 实测结果 |
|---|---|
| S1、S2 · 两个模块交换启动顺序，Probe 在 `onReady` 两次取得服务 | 两次绑定都指向 Assistant 登记的同一实例。每服只订阅一次。模拟订阅后绑定失败时服务关闭一次，观察次数为 0。再次启动后旧服务和事件均失效 |
| A2、C3 · 分别发送 `/ltsx assistant broadcast <文本>` 和 `/ltsx probe broadcast <文本>` | 只授权 `ltsx.assistant.broadcast` 即可使用两个入口。甲乙各收一份原样正文，中文、连续空格和样式标记均保留，只有甲另收一次回执。服务返回 2，Probe 观察到一次人数为 2 的完成通知。用原版 `execute store result` 另核对转调结果为 2 |
| A2–A5、C3 · 改用组继承、生存模式上下文，再切换模式、撤权、重载 | 两个入口同步显隐，匹配时均能发送。OP 被明确拒绝、节点未定义或只获假设的 Logica 节点时都不能发送。已解析的两条命令在撤权后均失效。恢复授权后无需重启，重载后帮助和命令树正确，投递与订阅均未重复 |
| A4、A6、A7、C3 · 绕过命令预检、提交前撤权、临时移除 LP Provider、切换执行实体、复用身份或输入空白 | 服务独立复核，拒绝时正文与成功事件均为 0。后端失效为 `AUTH_UNAVAILABLE`。伪造、跨线程、内层借用及处理器成功、拒绝或抛错后重用身份均为 `INVALID_ACTOR`。内层返回后外层身份仍有效。两条路径的空白正文都返回 0 |
| C1、A8 · 通过本机控制台、RCON、命令方块、命令方块矿车和定时函数执行 | 显式开放的状态查询均成功。两条广播命令均被拒绝。方块与矿车核对了实际执行记录和成功次数。含广播的两个数据包函数均在解析时被拒绝 |
| E2 · 分别使用零监听、唯一监听抛错、三个监听中首个抛错的独立事件 | 三次均投递 2 人，每人仅收一份。两次异常各记录一次。第三次余下两个监听器各执行一次，返回值不变 |
| E3、G2 的重连场景 · 保存原两人批次，分别让乙、甲以原 UUID 重连后重试旧批次 | 乙重连后只投递给甲，返回 1，发布一次人数为 1 的事件。甲也重连后返回 0，无成功事件。两条新连接均未收到旧批次正文 |
| E4、E5 · 改动原始可变坐标，核对下一 tick 的事件快照，再从工作线程发起调用 | 第 578 tick 发布的下界位置在第 579 tick 仍为 `(4, 65, -9)`。正常顺序为提交、同步通知、返回，三者线程相同。工作线程调用服务或触发事件均在投递和分发前被拒绝 |

常规组合使用 LP 默认 H2 存储。18 次成功广播共投递 35 份正文，甲收到 18 份、乙收到 17 份，差额来自 E3 跳过的一条旧连接。18 个完成事件的 ID 均不同。Probe 的普通观察器执行 16 次，另外两次分别为零监听和仅注册异常监听。启动顺序、故障注入、预存批次、坐标快照和错误线程由临时模块控制。E4 使用独立的位置事件，实际方块与跨维度查询见[步骤 8 的 M1、G1–G3](LTSXCORE-P0-ACCEPTANCE.md)。

### 断线清理与同进程重开

**复现并修复了断线清理问题。** 在修复前的专服，Fabric 从 Netty 线程触发 `DISCONNECT`。核心直接进入要求服务器线程的会话访问方法，后续监听器未执行。乙离开后在线人数为 1，权限会话表仍有 2 条记录。修复仅涉及[核心入口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/LtsxCore.java)。清理经服务器线程执行，沿用原连接身份校验。复测覆盖 Netty 线程和服务器线程两种来源，在线人数与会话数均从 2 降到 1、再降到 0，常规组合共记录 7 次加入和 7 次断开。

**E1 在隔离条件下通过。** 同一 JVM 连续启动并关闭两个专服实例。两轮各让甲乙加入、直调、双方重连、转调、离开。全局测试回调仅安装一次，8 次加入和 8 次断开各触发一次。两轮的服务和事件对象均不同，4 次成功广播共收到 8 份正文，对应 4 次通知和 4 次观察。

原版专服停服会关闭进程级执行器，直接再次启动还会重复冻结注册表。LP 的调度线程池也已关闭，默认 H2 的类加载器无法直接复用。仅在 E1 专项组合中，临时测试模块让平台初始化只执行一次，保留 Minecraft 执行器到第二轮结束，重建 LP 调度器并使用 HOCON 存储。该项验证核心与监听器的生命周期。正式部署仍通过新进程重启。

### 构建与证据

- 验收使用 `next` 工作区，基于 `fadb4227f9a1` 的未提交源码。Minecraft 26.1、Java 25.0.4.1、Gradle 9.7.1、Loom 1.18.4、Fabric Loader 0.19.5、Fabric API 0.145.1+26.1、LuckPerms 5.5.85。
- 步骤 7 时主工程和隔离工程均通过 `./gradlew --offline build :distribution:assembleTest` 与原有 11 项回归测试。主工程正式包单独复制至临时目录，零业务模块正常开服、关闭，没有 `/ltsx` 根命令。主工程与两组隔离实测的 `ltsxcore.jar` SHA-256 均为 `e3f1768260eb0aedd5fcf41bb15d4912ff429ecad4f4afa47884e0b29c1f3fad`。
- 下表记录实际启动的发行 ID。本机脱敏明细保存在 `build/reports/broadcast.log`，包括源码与制品摘要、用例结果、会话计数、事件 ID 与顺序。构建目录可清理，本文保留关键证据。步骤 8 另行记录各隔离组合的发行 ID。

| 组合 | 发行 ID |
|---|---|
| 主工程正式包 | `2ca4ff6f611d0a265d1c5135c7fdafeda0635f2b2b9dfe2c69bf8cfff1cd83d4` |
| 隔离广播与事件 | `2fe642d933f3d94bd50fb3032959f0921918d8edc36b92de9ac0de0639fd89f7` |
| 隔离同进程重开 | `d38d0826d13fb9719bd95eaa8b9794c37786b3d5f1af0b1cee3e5c922738c1ac` |

## 发行回归与清理记录

**步骤 8 已完成，[32 项逐项记录](LTSXCORE-P0-ACCEPTANCE.md)全部通过。** 仓库外的隔离工程通过 44 项自动化测试、20 个构建场景和 13 个部署场景。另用真实专服及客户端完成方块、跨维度查询、授权、命令补全、广播、重连和事件回归。用例数量按总体方案编号统计，各类测试次数不累加到 32 项中。

主工程已移除 3 个单元测试源文件、JUnit 依赖与专用任务配置。清理后重新构建，核心 JAR 的 SHA-256 与步骤 7 一致。将正式装配复制到独立目录，在同一存档上用两个专服进程先后开服。两轮均允许匹配的无 LP 客户端加入并正常停服，发行 ID 不匹配的客户端在配置阶段被拒绝。正式组合不包含业务模块。

## 工程结构与交付

### Gradle 工程与源码

使用一个 Gradle 多工程构建。每个 Fabric 模组独立打包，`distribution` 负责生成和校验发行目录。Java 根包和 Gradle `group` 均使用服务器域名 `link.botwmcs`。核心包名为 `link.botwmcs.ltsxcore`，模块模板按 `link.botwmcs.<modId>` 生成包名。

下图为 P0 交付结构，省略重复的构建文件。

```text
ltsxmods/
├── settings.gradle.kts                 包含核心、装配工程，自动发现实际创建的模块
├── build.gradle.kts                    共享工具链、仓库、检查任务与双端启动任务
├── gradle/                             Wrapper 和模块生成脚本
├── run/                                本机开发环境，由根工程管理，保留在 Git 之外
│   ├── server/                         开发专服配置、世界与日志
│   └── client/                         配套客户端配置、存档与日志
├── ltsxcore/
│   ├── src/main/java/link/botwmcs/ltsxcore/
│   │   ├── LtsxCore                    Fabric main 入口，只安装一次平台回调
│   │   ├── api/
│   │   │   ├── module/                 LtsxModule、ModuleRegistration、ModuleLifecycle、ModuleRuntime
│   │   │   ├── service/                ServiceRegistry
│   │   │   ├── permission/             LtsxPerm、PermissionResult
│   │   │   └── command/                ModuleCommands、CommandPolicy、CommandBuild、ActionContext
│   │   ├── module/                     发现、声明冻结、本服运行时与清理顺序
│   │   ├── service/                    本服实例表和绑定记录
│   │   ├── permission/                 节点归属、判定和仅服务端加载的 LP 适配器
│   │   ├── command/                    命令树、来源判定与执行作用域
│   │   ├── connection/                 发行校验、会话建立和失效
│   │   └── mixin/                      命令来源与专服游戏模式变化
│   ├── src/main/resources/             fabric.mod.json 和必要的资源声明
│   └── src/client/java/link/botwmcs/ltsxcore/client/
│       └── LtsxCoreClient             客户端入口和发行校验应答
├── modules/                            仅保留开发说明，按业务需求新建模块
├── templates/module/                   原生入口、生命周期声明、本服对象及模组元数据
└── distribution/                       装配规则、分端清单和制品检查
```

构建文件使用 Kotlin DSL，模组源码使用 Java 25。每个模组有自己的构建文件与 `fabric.mod.json`。普通平台初始化用 `main`，客户端接收器和渲染用 `client`。步骤 3 引入 `ltsx:module`，供需要核心生命周期的模块声明。核心本身通过 `main` 管理引导过程，无需把自己再注册成一个业务模块。

### 构建与分端

按 [Fabric 的 26.1 工具链说明](https://fabricmc.net/2026/03/14/261.html) 和 [26.1 示例工程](https://github.com/FabricMC/fabric-example-mod/blob/26.1/build.gradle) 采用 `net.fabricmc.fabric-loom`、官方名称、标准 `implementation` / `compileOnly` 和 `jar`。使用 `splitEnvironmentSourceSets()` 将客户端源码与公共源码分开编译，仍由所属模组交付一个 JAR。[Loom 多工程文档](https://docs.fabricmc.net/develop/loom/)给出了直接引用子工程的方式。

| 工程 | 直接依赖与加载约束 | 制品与装配 |
|---|---|---|
| 根工程 | `./gradlew runServer` 和 `./gradlew runClient` 统一加载核心和业务模组，仅专服加载 LP 和独立权限组件 | 使用本机 `run/`，根工程自身不产出模组 JAR |
| `:ltsxcore` | Minecraft、Loader、Fabric API。LP API 仅编译期可见，接口和客户端加载链不能出现 LP 类型 | `ltsxcore.jar` 两端相同。LP Fabric 制品仅随专服独立安装 |
| `:modules:<id>` | 创建后直接依赖 `ltsxcore`、Fabric API 和实际使用的上游工程 | 每个模组独立产出一个 JAR，P0 主工程没有此类子工程 |
| `:distribution` | 消费上面各工程的 JAR、选定的第三方制品和发行配置 | 生成服务端、客户端目录与清单，无运行时模组或公共 API JAR |

**第一步锁版本。** 固定 Minecraft 26.1 与 JDK 25。Gradle Wrapper、Loom、Loader、Fabric API、LP API 及 LP Fabric 制品在双端启动验证后记录精确版本和来源，发布清单记录实际文件摘要。不能让开发环境的隐含依赖替代发行校验。

**构建检查分三层。**

1. Gradle 声明工程依赖时检查依赖环并报告完整路径。编译时按公共和客户端源码集隔离类路径。引用另一模组的 `client/api/` 只允许在客户端源码集中显式接入其客户端输出。
2. 打包时对照编译输出与 JAR，核对类型归属、直接工程依赖、Fabric `depends` 和入口。检查字节码、类型声明及所引用成员的签名，覆盖父类、接口、泛型、注解和初始化引用。公共代码不得引用客户端类型。仅出现在被调用方方法体内的上游类型不增加调用方的依赖。
3. 装配时分别生成正式、测试目录。两端共用一个发行 ID，各自记录不同的文件、摘要、模组、入口和版本。对照实际部署目录核验顶层制品，再对照 Loader 中的模组身份。第三方 JAR 内附带的模块与顶层文件分开核对。发行清单不复制服务依赖表。

**构建任务。** 根工程 `check` 汇总各模组检查、`verifyPlatform` 第三方制品摘要核验和 `:distribution:checkMods`。后者使用构建脚本依赖 ASM 读取类文件。ASM 不随模组打包。使用 `ltsx:module` 时要求单个公共入口，装配把类名写入所属制品的 `moduleEntrypoint`。

各模组的 `jar` 产出独立制品。`:distribution:assembleRelease` 与 `:distribution:assembleTest` 分别在 `distribution/build/release/` 和 `distribution/build/test/` 下生成 `server/`、`client/` 和对应清单。两者使用当前工程实际发现的模组和不同的发行 ID。常规 `build` 只装配正式组合。主工程没有测试源集内容、测试依赖或测试模块选择开关。

**LP 的分端约束。** 同一份 `ltsxcore.jar` 的公共 `depends` 不无条件要求 LP。专服部署清单强制包含 LP，核心初始化时检查实际加载的版本，避免错版进入停服回调。客户端联机无需安装 LP。若在客户端环境启动逻辑服务器，则在 `SERVER_STARTING` 检查版本。两种服务器都在 `SERVER_STARTED` 取得 Provider。公共入口的字段、参数、静态初始化和客户端处理器均不解析 LP。

### 最小连接校验

M4 需要在进入业务会话前完成发行校验。P0 只在 `connection/` 实现一对配置阶段消息。参考 Fabric 26.1 的 [配置事件](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/main/java/net/fabricmc/fabric/api/networking/v1/ServerConfigurationConnectionEvents.java)、[服务端收发接口](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/main/java/net/fabricmc/fabric/api/networking/v1/ServerConfigurationNetworking.java)和[客户端收发接口](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/client/java/net/fabricmc/fabric/api/client/networking/v1/ClientConfigurationNetworking.java)。

1. 双端在安装接收器前注册配置阶段请求和应答类型。服务端在 `CONFIGURE` 检查客户端通道支持，加入本连接的校验任务，发送本次请求标识。
2. 客户端从本地装配结果读取发行 ID，带回请求标识。服务端按开服、连接和未完成任务匹配应答。只对正确的本次应答完成任务。配置回调涉及共享状态时切回所属服务器线程并重新核对连接。
3. 缺通道、超时、格式错误或发行不符时断开并记录原因。断连时移除待处理任务，旧应答不能让新连接通过。进入游戏阶段后才建立玩家业务会话，重入配置阶段时重新校验。

握手只核对双方声明的发行组合。服务端文件完整性由部署检查负责，客户端自报的 ID 不能证明文件完整，也不能赋予玩家权限。

## 模块与生命周期

**先分清三个有效期。** 模块入口描述“每次开服要创建什么”。每服运行对象保存“这一次创建的实例”。命令执行时再取得“谁在本次发起操作”。只有声明可以跨开服保留。

| 有效期 | 核心持有 | 模块持有 | 到期处理 |
|---|---|---|---|
| Fabric 进程 | 模块身份、冻结的工厂和命令定义、权限节点、一次性平台回调 | 无状态的入口与构建函数、公开类型和常量 | 命令树重建复用声明，重新构造节点 |
| 一次开服 | 以实际 `MinecraftServer` 实例定位的开服记录、唯一开服 ID、各模块运行对象、服务表、LP 适配器和会话 | `AssistantRuntime`、`ProbeRuntime`、业务服务、绑定引用、本服事件 | 停止时先关闭访问，再释放模块资源，最后移除索引 |
| 一次同步命令 | 可信来源、原生权限、当次 `ActionContext` 的有效性，玩家另有当前连接及玩家实例 | 原生参数、临时收件人快照和返回结果 | 命令正常结束或异常退出都撤销操作身份。连接或玩家失效时提前拒绝 |

### 声明接口

核心在 Fabric `main` 中通过 [Fabric Loader 的 getEntrypointContainers](https://maven.fabricmc.net/docs/fabric-loader-0.18.4/net/fabricmc/loader/api/FabricLoader.html) 收集 `ltsx:module`。模块 ID 与版本取自入口的提供模组。先收齐全部声明，再检查跨模块引用。不能要求 Assistant 先于 Probe 被发现。

| 声明接口 | 调用方与返回值 | 约束 |
|---|---|---|
| `LtsxModule.register(ModuleRegistration registration) → void` | 核心对每个业务入口调用一次 | 仅声明工厂、权限节点与命令。不取得服务器或创建业务实例 |
| `ModuleRegistration.lifecycle(Supplier<M> factory) → ModuleCommands<M>` | 模块提交创建本服运行对象的工厂，`M` 实现 `ModuleLifecycle` | 每个接入的模块只调用一次。无命令时可忽略返回值。步骤 5 改变了方法的返回类型，已有模块必须重新编译 |
| `ModuleRegistration.permissions() → LtsxPerm` | 取得绑定声明者的节点登记入口 | 此时只允许 `register`，无需 LP 已加载。权限查询留到运行期 |
| `ModuleCommands<M>.command(path, policy, build) → void` | 在工厂所属模块下声明一条命令及其原生子树 | 路径、来源和权限策略在此固定。详见[命令接入](#命令接入) |

当前[模板](../templates/module/)只需调用 `registration.lifecycle(MyRuntime::new)`。如需玩家命令，按[模块示例](../modules/README.md#声明命令与权限)登记或引用节点，再用 `lifecycle` 返回的对象声明路径。运行对象构造器只初始化字段，真正的资源获取放在 `onStart`，这样部分初始化失败也有明确的清理对象。隔离工程的 Assistant 通过 `ModuleCommands<AssistantRuntime>` 声明状态和广播命令。Probe 提交自己的工厂，引用 Assistant 发布的广播权限常量。

**冻结条件。** 对照该端清单检查预期入口和提供方，拒绝重复入口、重复工厂、重复节点、冲突路径和越权占用的命名空间。收齐全部模块的声明后，核对每条玩家命令引用的节点是否存在，避免依赖模块发现顺序。校验失败报告冲突项，整批声明作废。冻结后继续使用声明入口写入应明确报错。普通方块、物品、数据组件、渲染和 Mixin 仍按原生阶段注册，不能等到开服才注册。

### 本服接口与平台接入

每服调用一次各模块自己的工厂。建议对已收集的模块按模组 ID 稳定排序，便于重现故障。正确性由“全部创建后统一绑定”保证，测试会主动改变创建顺序。

| `ModuleLifecycle` 回调 | 允许做的事 | 禁止或失败处理 |
|---|---|---|
| `onStart(MinecraftServer server, ModuleRuntime runtime) → void` | 保存本次上下文，创建私有管理器与共享实例，登记服务 | 禁止解析其他服务或接受业务。进入前加入清理栈 |
| `onReady() → void` | 取得必需实例，建立本服监听，检查依赖 | 不再登记或替换服务。不发布业务事件。任一绑定失败都终止整次启动 |
| `onStopping() → void` | 正常停服时停止发布、解除跨模块引用，完成需要实时游戏对象的收尾 | 入口已关闭，禁止发起新的受保护操作。单个模块失败仍继续收尾 |
| `onStop() → void` | 释放自己创建的对象与本服引用，包括只创建了一部分的情况 | 不依赖在线玩家、世界、LP 或其他服务。即使没有先执行 `onStopping` 也能安全清理 |

| `ModuleRuntime` 成员 | 作用 |
|---|---|
| `moduleId() → String` | 来自提供模组，贯穿服务提供方、绑定方与命令归属。调用者不能指定别的模块 ID |
| `serverId() → UUID` | 每次开服新生成，用于区分同一存档或同一进程的多次运行。不能凭 ID 取得服务或权限 |
| `isRunning() → boolean` | 仅本次开服全部就绪且未开始停止时为真。服务提供方在入口复核它以及线程和目标服务器 |
| `services() → ServiceRegistry` | 返回绑定本服和本模块的服务入口，调用者不能指定其他模块身份 |
| `permissions() → LtsxPerm` | 提供绑定本服和本模块的检查入口。不能再登记权限节点 |

服务器对象已经由 `onStart` 以原生类型提供。模块将其保存在自己的本服对象中。P0 不提供静态“当前服务器”、全局服务定位器或根据任意模块 ID 访问运行对象的接口。

下表按 [Fabric 26.1 的服务器生命周期](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-lifecycle-events-v1/src/main/java/net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents.java)安排回调。[LP 的 Fabric 引导源码](https://github.com/LuckPerms/LuckPerms/blob/master/fabric/src/main/java/me/lucko/luckperms/fabric/LPFabricBootstrap.java)展示了启动与关闭的接入点。该链接指向上游开发分支，选定制品的实际顺序须在步骤 2 记录并复核。

| 平台时机 | 核心动作 |
|---|---|
| 核心初始化 | 校验发行清单。专服额外核对 LP 版本，此时不访问 Provider |
| `SERVER_STARTING` | 客户端环境启动逻辑服务器时核对 LP 版本。建立本次开服记录，入口保持关闭。此时不依赖玩家列表、世界或 LP Provider 已就绪 |
| `SERVER_STARTED` | 检查 LP Provider，再逐个创建模块并调用 `onStart`。全部成功后冻结服务表，逐个调用 `onReady`。完成一个标记一个 `READY`，全部成功后才统一进入 `RUNNING` |
| 正常运行 | 只有当前服务器处于 `RUNNING` 且连接校验通过，玩家才可使用业务。平台回调根据实参定位本服，找不到时拒绝执行 |
| `SERVER_STOPPING` | 先进入 `STOPPING`，拒绝新调用并使会话、操作身份失效，再逆序调用 `onStopping`。收尾不依赖 LP 仍然在线 |
| `SERVER_STOPPED` | 逆序调用 `onStop`，清除服务表、会话、LP 引用和开服索引，标记 `STOPPED`。世界已经关闭 |

**失败回滚。** 在启动协调器内立即处理失败，不能单靠之后的 Fabric 停服事件。先标记 `FAILED` 并封闭入口，再对已经进入 `onStart` 的模块逆序执行 `onStop`，跳过正常停服保存。工厂本身抛错时清理此前已进入启动的对象。每个已创建的资源由所属模块关闭一次，清理失败单独记录并继续。清空索引，保留首个故障并使服务器启动失败。之后到达的停服回调不得重复关闭。

例如 Assistant 先启动成功，Probe 在登记部分资源后抛错。预期记录为 `Assistant.start → Probe.start → Probe.stop → Assistant.stop`。没有 `onReady` 或业务调用。若在 Probe 绑定时失败，已完成自身 `onReady` 的 Assistant 同样不能对外提供广播。

## 服务注册表

每次开服的 [ModuleSession](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/module/ModuleSession.java) 持有一张独立的 [ServiceTable](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/service/ServiceTable.java)。各模块从 `runtime.services()` 获得绑定自身身份的 [ServiceRegistry](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/service/ServiceRegistry.java)。所有登记、绑定和清理均在所属逻辑服务器线程执行。参见[模块用法](../modules/README.md#共享本服实例)。

| 操作 | 输入与返回值 | 生效条件 |
|---|---|---|
| `register(Class<T> type, T instance) → void` | 接受公开接口或具体类及模块已创建的非空实例 | 只在提供方自身的 `onStart` 有效。检查类型匹配、归属和唯一性。重复登记即使对象相同也报错 |
| `require(Class<T> type) → T` | 返回按该精确类型登记的本服原对象 | 只在消费方自身的 `onReady` 有效。成功后将消费方记入集合，再次绑定仍返回原引用，集合去重 |

**记录格式。** 表的键为精确的 `Class<?>`，表项保存实例、提供模块 ID 和已绑定模块 ID 集合。按 `BroadcastService` 登记后只能按该类型解析。不会按继承树查找、自动实例化、跨服回退或搜索其他模块。P0 只有必需绑定，缺失时中止开服。提供方与消费方无需再手填另一张依赖表。

**错误定位。** 缺失时报出开服 ID、阶段、消费方和请求类型。冲突时同时列出原提供方和新提供方。越阶段、错误线程、借用其他模块的入口、旧作用域或类型不符的请求在读写表之前拒绝。启动期间记录首个服务错误，即使模块捕获异常也会触发回滚。所有模块完成绑定后关闭登记和查询入口，运行中的非法操作不会改动已有绑定。停服或回滚时清空表项及绑定记录。

**运行时不再查表。** Assistant 把自己创建的实例保存在 `AssistantRuntime`。Probe 把 `require` 的结果保存在 `ProbeRuntime`。命令执行和高频查询直接调用这些字段。注册表不做方法代理、玩家授权、调用计数或对象销毁。

**旧引用的处理。** 清空注册表无法撤销已经交出的 Java 引用。提供方保留创建时的 `ModuleRuntime`，在业务入口先拒绝已停服、错误线程或跨服务器的请求，再访问世界或玩家。重启后旧对象只能看到旧运行时已失效。P1 的 Management 可读取类型名称、提供方和绑定方的只读副本，不会取得实例，也不会改变 P0 的绑定流程。

## 权限与操作身份

### LtsxPerm

**所有面向玩家的 LTSX 命令都必须通过 LuckPerms（LP）授权。** 隔离工程由 Assistant 声明状态查询节点 `ltsx.assistant.status` 和广播节点 `ltsx.assistant.broadcast`。Probe 转调广播时直接引用后者。模块绑定服务、调用 Java 方法或订阅事件无需额外的玩家节点。

登记节点不会修改 LP 用户或组。运维可以[将状态查询授给默认组](../modules/README.md#声明命令与权限)，也可以只授给指定用户或组。P0 使用 `LtsxPerm`，模块不直接接入 LP。[P1 步骤 5.1](LTSXCORE-P1.md#入口迁移对照) 已将其拆为 [PermissionRegistration](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/permission/PermissionRegistration.java) 与 [ModulePermissions](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/permission/ModulePermissions.java)。

| 操作 | 允许使用的入口 | 结果与约束 |
|---|---|---|
| `register(String node, String description) → void` | `registration.permissions()`，仅声明时 | 节点采用 `ltsx.<modId>.<action>`，动作可继续细分为多段，如 `ltsx.logica.rune.give`。各段匹配 `[a-z][a-z0-9_]*`。拒绝空说明、重复登记和冒用其他模块前缀 |
| `check(ServerPlayer player, String node) → PermissionResult` | `runtime.permissions()`，本服运行中 | 校验玩家和当前会话，供普通查询、命令可见性与预检使用。持有目标玩家对象不能证明由他发起 |
| `check(ActionContext action, String node) → PermissionResult` | 同一运行时入口，原命令同步执行期间 | 只接受当前玩家操作，按其当前上下文重新查询。非玩家返回 `UNAVAILABLE`，原因为 `INVALID_ACTOR`。Assistant 自由广播在投递前必须走此入口 |
| `checkPolicy(ActionContext action, CommandPolicy policy) → PermissionResult` | 同一运行时入口，原命令同步执行期间 | 业务提供方使用自己定义的策略复核原始操作。玩家按策略中的节点查 LP，非玩家按来源和原生等级判断。不可把入口命令的预检结果当成服务授权 |

两个入口都由核心根据阶段与提供模组创建，不能由调用者传入模块名切换身份。声明结束后登记入口失效。选错阶段、节点格式非法或引用未声明节点属于开发错误。节点已经登记，但 LP 中没有针对该玩家的有效规则时，结果为 `UNDEFINED`。

[PermissionResult](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/permission/PermissionResult.java) 的 `status()` 返回 `PermissionResult.Status`，`allowed()` 只在 `ALLOW` 时返回 `true`。`reason()` 返回 `Optional<PermissionResult.Reason>`。仅 `UNAVAILABLE` 附带原因，其中 `INVALID_ACTOR` 表示操作身份或会话失效，`AUTH_UNAVAILABLE` 表示授权数据或后端不可用。具体异常仅留在服务端诊断中。

| `status` | 来源 | 受保护动作 |
|---|---|---|
| `ALLOW` | LP 当前有效结果为 `TRUE`，或有效非玩家来源满足策略 | 仍需通过业务输入和状态校验 |
| `DENY` | LP 当前有效结果为 `FALSE`，或有效来源不符合策略 | 拒绝 |
| `UNDEFINED` | LP 当前结果未定义 | 默认拒绝 |
| `UNAVAILABLE` | 会话、发起者、当前查询上下文、用户数据或 LP 失效，或查询发生异常 | 拒绝并记录可诊断的原因。不能降级到 OP、原版权限等级或控制台 |

**服务端适配步骤**

1. 到约定启动点才调用 [LuckPermsProvider](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/LuckPermsProvider.java)。缺失、版本不符、启用失败或此时仍未就绪，终止启动并清理。禁止在类初始化、命令构树或模块声明时提前取实例。
2. 在逻辑服务器线程确认开服状态、实际连接和当前玩家实例。用 [UserManager 的在线用户查询](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/model/user/UserManager.java)按 UUID 取得已加载用户。用户不存在就返回 `UNAVAILABLE`，不等待加载或启动阻塞式重试。
3. 通过 [ContextManager](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/context/ContextManager.java) 的 `getQueryOptions(User)` 获取当前有效查询选项。选项缺失时拒绝。显式把选项传给 [CachedDataManager](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/cacheddata/CachedDataManager.java) 的 `getPermissionData(options)`，避免丢失在线上下文时退回静态条件。
4. 调用 [CachedPermissionData.checkPermission](https://github.com/LuckPerms/LuckPerms/blob/master/api/src/main/java/net/luckperms/api/cacheddata/CachedPermissionData.java) 并映射三态。继承、上下文和通配符均交给 LP。核心不缓存最终授权结果，不发起强制重载，不阻塞等待。运行期 LP 不可用时，玩家的所有 LTSX 命令均遭拒绝，包括状态查询。已确认的非玩家来源仍可执行策略允许的命令。

### 发起者、连接和失效

核心通过 [Fabric 的加入与断开回调](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-networking-api-v1/src/main/java/net/fabricmc/fabric/api/networking/v1/ServerPlayConnectionEvents.java)管理连接。每次加入建立新的会话标识，按开服、玩家 UUID 和实际连接关联。`DISCONNECT` 可能在 Netty 线程触发。[核心入口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/LtsxCore.java) 通过 `server.execute` 将清理交给所属服务器。服务器已停止时由停服流程清空会话。正常运行时，[PermissionSession](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/permission/PermissionSession.java) 只删除连接对象仍匹配的记录，迟到的断开回调不能移除新会话。复核时还要向本服 `PlayerList` 取得最新的玩家实例，即使连接没有变化，也要拒绝实体替换前签发的操作。

**`ActionContext` 只在当前同步命令内有效。** 对模块只读。`source()` 和 `moduleId()` 分别返回来源类别和入口模块 ID。`playerId()` 仅在原始来源为玩家时提供其 UUID。`blockPosition()` 的类型是 `Optional<GlobalPos>`，仅在固定命令方块发起时提供原始维度和坐标。核心内部核对本次开服、执行作用域及来源。仅复制可见字段无法构造有效操作。执行点必须使用核心传入的原对象复核当前权限。

| 情形 | 核心的判定 |
|---|---|
| 甲直接执行命令或经 Probe 转调 | 两次入口均按甲授权。Probe 将自己的这次 `ActionContext` 原样传给 Assistant，Assistant 无需重新签发 |
| 甲通过命令切换为乙执行 | 能证明原始发起者时始终按甲检查。只剩乙的执行实体而无法证明原始来源时拒绝受保护操作 |
| 本机控制台、RCON | 允许查询状态，禁止自由广播。两者在 `source()` 中可区分。切换为玩家执行也不会获得玩家权限 |
| 固定命令方块、命令方块矿车、自动函数 | 可执行原生等级满足要求的状态查询。不能使用仅玩家或控制台可用的命令 |
| 只有执行实体或无法核实入口 | 拒绝。玩家实体、坐标或权限等级无法单独证明原始来源 |
| 命令结束、发生异常、跨线程、断连重连、换实体、停服后重开 | 旧上下文失效。不能把旧请求重新指派给同 UUID 的新对象 |

原始来源取自可信的原生执行入口。核心通过定点 Mixin 保留原始身份，不从命令文本、名称或执行位置推断。升级 Minecraft 时，需回归嵌套调用、切换实体与维度、延时执行和异常退出。

## 命令接入

**命令树可以比本服对象更早建立，也会重建。** 存在命令声明时，核心只注册一次 [CommandRegistrationCallback](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-command-api-v2/src/main/java/net/fabricmc/fabric/api/command/v2/CommandRegistrationCallback.java)。每次回调根据冻结声明构造新的 Brigadier 节点。业务处理器在执行时才获得当前开服的运行对象。无声明时不挂空根。

**当前实现范围。** 步骤 6.5 提供五种策略。使用 `console()` 或 `playerAndConsole(node)` 的已有命令现在也对 RCON 开放。允许命令方块或函数时，模块须显式声明原生最低等级。以下三条业务命令均为隔离验收用例，主工程不会注册这些命令。投递和完成通知见[步骤 7 实测](#广播与事件验证记录)。

### 声明与执行接口

| [公开接口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/command/) | 职责 |
|---|---|
| `ModuleCommands<M>.command(String path, CommandPolicy policy, CommandBuild<M> build) → void` | 在 `/ltsx <modId>` 下登记单个字面量，规则为 `[a-z][a-z0-9_-]*`。核心保留 `/ltsx core` |
| `CommandPolicy.player(node)` | 仅允许持有指定节点的有效玩家 |
| `CommandPolicy.playerAndConsole(node)` | 玩家同样需要指定节点，另允许本机专服控制台与 RCON |
| `CommandPolicy.console()` | 只允许本机专服控制台与 RCON，无玩家节点 |
| `CommandPolicy.playerAndNative(node, level)` | 玩家需要指定节点，非玩家按指定原生最低等级检查。允许符合编译等级的函数引用 |
| `CommandPolicy.nativeOnly(level)` | 仅允许满足原生最低等级的非玩家来源。允许符合编译等级的函数引用 |
| `CommandBuild<M>.build(literal, buildContext, binder) → void` | 取得原生 `LiteralArgumentBuilder<CommandSourceStack>`、`CommandBuildContext` 与当前路径的绑定器。直接挂参数、补全和执行叶子 |
| `CommandBuild.Binder<M>.bind(handler) → Command<CommandSourceStack>` | 返回可交给 Brigadier `executes` 的回调。执行时根据当前服务器和冻结的模块身份取本服对象，复核来源与命令策略 |
| `CommandBuild.Handler<M>.run(M module, CommandContext<CommandSourceStack> context, ActionContext action) → int` | 模块从原生上下文取参，用本服对象执行业务，通过原生命令来源反馈。按 Brigadier 约定返回数值结果，可抛出原生 `CommandSyntaxException` |

这里的 `M` 是调用 `lifecycle` 时确定的运行对象类型。以 Probe 为例，它构建参数时无需访问 `BroadcastService`。执行时核心从命令来源找到本服记录，按声明所属模块取出 `ProbeRuntime`，处理器使用其中早已绑定的广播引用。此路径不会在运行期调用 `require`。

**构树规则。** 核心合并公共前缀，每个完整路径只有一个所有者。根和模块前缀只向至少有一条可见子命令的来源展示。模块用[原生 Brigadier 构建器](https://github.com/Mojang/brigadier/blob/master/src/main/java/com/mojang/brigadier/builder/ArgumentBuilder.java)添加参数，不得改写核心的路径策略。挂接前核心检查所有带执行器的节点，包括路径本身、中间节点和叶子。执行器必须由当前路径的绑定函数生成，拒绝可绕过策略的重定向。P0 不封装命令参数、反馈消息或自定义命令语言。

**26.1 的时序。** 玩家首次收到命令树时可能尚未写入 `PlayerList`。在会话与权限就绪前隐藏玩家命令。登录、重生、LP 用户数据重算或上下文变化时，核心按玩家合并刷新请求，在服务器 tick 末尾重发命令树。实测 `/reload` 重建服务端命令树后未自动更新在线客户端，核心在重载成功时也刷新在线玩家的命令树。

**游戏模式上下文。** 在上述专服组合中，仅监听 LP 事件时，切换游戏模式后客户端命令树未及时更新。专服的 `PlayerGameModeMixin` 在原生切换成功后，对当前在线玩家调用 LP 的 `signalContextUpdate`。刷新命令树只影响可见性，实际执行依然重新查询权限。

原生补全可能直接调用 `listSuggestions`，所以[命令树](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/command/CommandTree.java)对核心路径的补全也应用同一可见性条件。实际执行还必须通过[可信入口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/command/CommandOrigin.java)核对原始来源。玩家操作另核对在线实例、连接身份并重查 LP。

### 原生来源与函数

原生等级参数使用 `net.minecraft.server.permissions.PermissionLevel`，例如 `GAMEMASTERS`（2）、`ADMINS`（3）和 `OWNERS`（4）。`CommandPolicy.nativeLevel()` 返回声明中的可选最低等级。`allowsNative(PermissionSet)` 只判断等级，不能证明来源。业务执行点应使用 `checkPolicy(action, policy)`。下表描述 26.1 专服的执行来源。

| `ActionContext.Source` | 原生入口 | 判定依据 |
|---|---|---|
| `PLAYER` | 已验证的玩家命令连接 | 原始玩家的 LP 节点和会话。玩家的原生等级不能替代 LP |
| `LOCAL_CONSOLE` | 本机专服控制台 | 控制台策略，或满足原生最低等级。默认等级 4 |
| `RCON` | 远程控制台 | 同上，来源仍为 RCON。核心不启用 RCON，也不改写服务器配置 |
| `COMMAND_BLOCK` | 脉冲、循环和连锁命令方块 | 默认等级 2。每个执行方块独立取原始维度与坐标，关闭输出跟踪不改变身份 |
| `COMMAND_BLOCK_MINECART` | 命令方块矿车 | 默认等级 2。没有固定方块位置 |
| `FUNCTION` | 数据包自动函数与到期调度 | `minecraft:load`、`minecraft:tick` 及 `/schedule function` 到期时使用原生游戏循环来源，等级 2 |

**方块。** 命令方块是否运行由 26.1 游戏规则 [`minecraft:command_blocks_work`](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-11) 控制。经 `/execute as`、`positioned` 或 `in` 改变执行实体、位置或维度，`blockPosition()` 仍对应发起命令的方块。核心不追踪放置者、编辑者或红石触发者，不建立审批、方块历史或保护模块接入点。

**函数。** 数据包加载或重载时，Minecraft 在函数编译上下文解析命令。此时只检查命令能否编入函数，以及 `server.properties` 的 `function-permission-level`（默认 2）是否满足声明。该阶段不访问本服实例、LP 或玩家，也不签发操作身份。函数中写 `ltsx assistant status`，省略前导斜杠。

实际调用仍需本服处于运行状态。手动 `/function` 和同步嵌套调用沿用原始发起者。即使函数已经编译，玩家也必须通过 LP，不能执行 `nativeOnly`。延迟调度到期时由游戏循环另行执行，不沿用提交者的连接、权限或 `ActionContext`。

**执行等级。** 非玩家使用原生策略时，入口权限和当前命令栈必须同时达到最低等级。26.1 的 `FunctionCommand.modifySenderForExecution` 会调用 `withMaximumPermission(GAMEMASTER)`。两个按等级判断的权限集经过 `LevelBasedPermissionSet.union` 时取较低等级。因此控制台和 RCON 手动调用函数仍保留各自的来源，但函数内为等级 2。将编译等级调到 3 可以让声明为 `ADMINS` 的命令通过解析，该命令在函数内执行时仍会被拒绝。

### 三条命令

| 路径 | 来源与预检 | 处理器与返回值 |
|---|---|---|
| `/ltsx assistant status` | `playerAndNative`，玩家检查 `ltsx.assistant.status`，非玩家要求 `GAMEMASTERS` | 读取本服运行状态与原生在线人数，只向命令来源反馈。成功返回 1，即使在线人数为 0 |
| `/ltsx assistant broadcast <文本>` | 仅玩家，检查 `ltsx.assistant.broadcast` | 使用 Assistant 创建的实例。成功返回实际投递人数，业务拒绝或零投递返回 0 |
| `/ltsx probe broadcast <文本>` | 仅测试，策略和节点与 Assistant 一致 | 使用 Probe 在 `onReady` 绑定的同一对象，传入原始操作和文本，返回同一业务结果 |

**执行顺序**

1. 帮助、补全和执行共用来源及节点策略。预检不签发 `ActionContext`。命令树只表达当时的可见性，旧树不能授权，必要时按平台机制刷新玩家命令树。
2. 每个绑定的执行器都验证服务器线程、本服状态、真实来源及当前权限，定位该模块的运行对象。玩家另验连接。不能确认条件时不调用业务处理器。
3. 核心建立只在当前同步调用内有效的 `ActionContext`，交给模块处理器。模块间普通 Java 转调沿用原操作。嵌套命令单独记录内层作用域，不能借用或覆盖外层身份。
4. 使用原生字符串参数保留含空格的正文。语法错误交由 Brigadier 处理，空白文本仍要在业务入口拒绝。回执只给命令来源，正文和回执分别计数。
5. 无论正常返回、参数错误还是业务抛异常，退出作用域时都撤销本次身份并恢复外层记录。日志记录阶段、模块和结果，排除正文、凭据和原始玩家数据。

## 广播与 Fabric Event

用一次广播验证模块启动、跨模块调用、授权、原生消息和完成通知。隔离工程将广播契约打入临时 `assistant.jar`，核心不依赖 Assistant 或 Probe。

| Assistant 公开内容 | 契约 |
|---|---|
| 广播权限常量 | 值为 `ltsx.assistant.broadcast`，命令策略和最终执行点共用 |
| `BroadcastService.broadcast(ActionContext action, String text) → BroadcastResult` | 在所属服务器线程同步调用。成功结果含实际投递人数，失败结果含可区分的原因。拒绝、授权不可用、输入无效、会话失效及零投递都不能产生成功事件 |
| `BroadcastService.broadcastSent() → Event<BroadcastSentCallback>` | 每服一个事件。`onReady` 允许取得事件并订阅一次，此时 `isRunning()` 仍为假。只有进入 `RUNNING` 后 Assistant 才能投递和发布 |
| `BroadcastSentCallback.onBroadcastSent(BroadcastSent event) → void` | 同步消费已提交结果，不干预授权和投递，无需返回值 |
| `BroadcastSent` | 只读数据，包含本次事件 ID、入口模块 ID、发起者标识和实际投递人数。排除正文、原生玩家对象、连接和操作上下文 |

```mermaid
sequenceDiagram
    participant C as ltsxcore
    participant A as AssistantRuntime
    participant P as ProbeRuntime
    participant B as BroadcastService
    C->>P: onStart，创建本服字段，暂不绑定
    C->>A: onStart
    A->>B: 创建本服实例及事件
    A->>C: register
    Note over C,B: 所有 onStart 成功，冻结服务登记
    C->>A: onReady
    C->>P: onReady
    P->>C: require
    C-->>P: 返回 Assistant 创建的同一实例
    P->>B: 注册一次完成监听
    Note over C,B: 全部模块就绪，允许业务调用
    C->>C: 核验当前会话与 LP 广播权限
    break 拒绝或不可用
        C->>C: 拒绝执行，不签发操作身份
    end
    alt Assistant 直接入口
        C->>A: 执行命令并提供当次操作身份
        A->>B: broadcast
    else Probe 转调入口
        C->>P: 执行命令并提供当次操作身份
        P->>B: broadcast
    end
    B->>C: 复核原始玩家和当前广播权限
    alt 允许且正文有效
        B->>B: 逐个复核并投递，计算成功数
        opt 成功数大于零
            B-->>P: 通过 Fabric Event 通知一次
        end
    else 拒绝或输入无效
        B->>B: 终止，不投递也不通知
    end
```

**投递和完成规则**

1. Assistant 先核对所属线程、服务器和服务有效期，校验文本，执行 `check(action, node)`。即使调用者绕过命令预检，实际执行点也必须拒绝无权操作。对用户只返回必要的失败原因。
2. 从原生 `PlayerList` 获取本批次收件人，保存 UUID、当时的连接身份和玩家实例。每次发送前比对当前对象，跳过离线、已重连或已替换的目标。将正文作为字面文本交给原生消息方法。投递数按服务端成功提交的会话计，无法据此断言客户端已阅读。
3. 如果两人中只有一人仍然有效，返回 1 并发布一次人数为 1 的完成事件。零投递不发布。只有 Assistant 能决定提交结果，Probe 的监听器只记测试观察，不能重复发送或将通知当作授权。
4. 用 [Fabric EventFactory 的两参数形式](https://raw.githubusercontent.com/FabricMC/fabric/26.1/fabric-api-base/src/main/java/net/fabricmc/fabric/api/event/EventFactory.java)创建事件，在调用器内逐个隔离普通监听异常。单监听器也须执行同样的保护逻辑。零监听器直接完成，某个监听器失败时其余监听器仍能收到通知，已提交消息不重发。
5. 每次开服创建新事件，停服先停止发布，再释放本服服务、监听器和调用器引用。进程级平台回调只装一次。本服事件不放进静态字段。测试用的方块事件另行覆盖不可变位置与线程约束，无需在核心增加事件总线。

## 验收与移交

### 测试组合

| 组合 | 安装与运行方式 | 目的 |
|---|---|---|
| 核心逻辑测试 | 测试工厂、模拟生命周期和授权结果，必要时注入可控故障 | 精确复现创建顺序、清理次数、撤权时点和引用失效。替身结果单独记录 |
| 正式组合 | 从主工程装配目录启动真实 26.1 专服、实际 LP 和无 LP 配套客户端。只安装核心与平台依赖 | 验证零业务模块时的启动、联机、断开、停服和重启。确认无业务模块、诊断路径和测试依赖 |
| 测试组合 | 在仓库外的独立工程中按用例生成临时提供方、调用方、测试方块及客户端渲染代码 | 直调和转调对照、事件计数、原生类型、跨世界及分端加载。至少准备甲乙两个独立会话 |
| 故障组合 | 每次只引入目标故障，使用独立构建和装配目录。发行不匹配测试只更换指定一端 | 确认故障发生在预期阶段。例如 M6 移除制品必须提前失败，S3 保留合法制品和 API，只省略登记，必须进入绑定阶段 |

### P0 用例对照

每个编号只在下表归组一次。详细输入与预期结果沿用[总体方案](LTSX-NEXT.md#第一阶段验收标准)。表中“步骤”表示主要开发落点，步骤 8 的实测与结论见[验收记录](LTSXCORE-P0-ACCEPTANCE.md)。

| 用例 | 项数 | 步骤 | 主要验证方法与证据 |
|---|---|---|---|
| M4、A1 | 2 | 1–2 | 两端各自的制品清单、LP 就绪顺序、握手成功及错版拒绝。另测缺少、错版和初始化失败的 LP |
| M5、M6、M7、M9、M10 | 5 | 1、8 | 编译日志和 JAR 检查，加载派生机器及静态事件。逐项复现缺前置、跨端误引、依赖环与上游签名泄漏 |
| M2、M3、S5 | 3 | 3–4 | 回调顺序与关闭次数。重复声明、部分启动失败、绑定失败、同一进程两次开服和实际专服重启 |
| S1、S2、S3、S4 | 4 | 4、7 | 直接比较对象引用，调换启动顺序，重复绑定。核对缺失、类型不符、冲突、错误阶段与运行期拒绝覆盖 |
| M1、G1、G2、G3 | 4 | 2、5、8 | 在不同维度同一坐标读取方块，验证原生列表、位置快照、重连、换实体、错误线程及未加载区块。不得为了查询而加载区块 |
| C1、C3 | 2 | 5–7 | 状态节点授权与撤销，玩家、控制台、方块与函数的查询及回执对象。重建树后检查帮助、补全、带空格和样式标记的文本、空白输入及重复执行 |
| A2、A3、A4、A5、A6、A7、A8 | 7 | 6–7 | 真实 LP 验证直接授权、组、拒绝、未定义和上下文切换。另测撤权、后端异常、切换执行实体、RCON、方块来源、函数编译和执行时的等级差异及同步策略复核 |
| E1、E2、E3、E4、E5 | 5 | 7 | [步骤 7](#广播与事件验证记录) 记录事件 ID、投递数、回调顺序与线程。验证重开服、零到多监听、单个异常、部分投递、零投递、位置快照和线程拒绝 |
| 合计 | **32** | 8 | [32 项通过，0 项失败，0 项未验证](LTSXCORE-P0-ACCEPTANCE.md) |

**广播对照。** 甲发起、乙收件，两人在线时分别执行 Assistant 与 Probe 命令。每次先重置观察记录，成功时甲乙各见一条正文、返回 2、Probe 观察到一个事件。拒绝时正文和事件均为零。另用受控测试入口跳过命令预检，直接请求广播服务，验证执行点仍会复核。测试成功与失败都要覆盖同一调用结束后复用旧身份的情况。

**P0 收尾检查已完成。** 主工程仅含核心与装配两个子工程，`modules/` 只保留开发说明。已核对模板、源码、依赖、入口、清单和 JAR。`./gradlew clean build` 可重新生成正式组合。隔离工程中的测试不会在主工程的 `test` 任务中运行。

**交付证据。** [验收记录](LTSXCORE-P0-ACCEPTANCE.md)保留源码基线、工具链、发行 ID、制品摘要、测试条件、各项预期与实测结果。本机脱敏明细在 `build/reports/p0-release.log`，清理构建目录会删除该文件。P1 继续回归这 32 项，再增加 M8、C2、F1–F3 和 D1–D11。
