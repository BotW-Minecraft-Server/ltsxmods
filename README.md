# LTSX NEXT

LTSX NEXT 是面向 LTSX 自有专用服务器和配套客户端的封闭式 Minecraft 游戏系统。开发分支为 `next`，开发线为 **26.1.x**，默认开发、构建和验收版本固定为 **Minecraft Java 版 26.1 · Fabric · Java 25**。

项目使用服务器域名 `link.botwmcs` 作为 Java 根包和 Gradle `group`。核心包名为 `link.botwmcs.ltsxcore`。新模块按 `link.botwmcs.<modId>` 生成包名，详见[模块开发说明](modules/README.md#创建模块)。

**P0 已完成，[32 项验收全部通过](docs/LTSXCORE-P0-ACCEPTANCE.md)。** `ltsxcore` 可独立开服，已接入 Fabric 模块发现、逐服生命周期、[Service Registry](docs/LTSXCORE-P0.md#服务注册表)、失败回滚和[命令与权限](modules/README.md#声明命令与权限)。已在隔离工程通过[广播、跨模块调用与 Fabric Event 验收](docs/LTSXCORE-P0.md#广播与事件验证记录)。清理后的正式包已在同一存档上两次完成开服、联机与停服。

**P0 只交付核心和开发工具。** 主工程允许零业务模块启动。下面出现的 Logica、Assistant 等名称用于说明未来用法。验证模块只在仓库外的独立工程中生成，主工程和发行包均无测试代码、测试依赖或临时入口。

## 构建与运行

使用 JDK 25，在根目录运行 Gradle Wrapper。Windows 下使用 `gradlew.bat`。如果用 IntelliJ IDEA，打开根目录并将 Gradle JVM 设为 JDK 25。

| 命令 | 用途 |
|---|---|
| `./gradlew build` | 编译所有模组，核验平台制品、模组依赖与分端引用，装配正式组合 |
| `./gradlew :distribution:assembleTest` | 将当前工程的同一批制品装配到独立目录，使用单独的发行 ID，不添加测试模块或依赖 |
| `./gradlew runServer` | 在根目录的 `run/server/` 启动开发专服，加载核心、业务模块和服务端权限依赖 |
| `./gradlew runClient` | 在根目录的 `run/client/` 启动配套开发客户端，加载核心和业务模块 |

在 IDEA 重新加载 Gradle 后，运行 **Both Start** 即可同时启动专服和客户端任务。客户端从 `run/server/server.properties` 读取地址和端口，等专服开始监听后自动进服，最多等待两分钟。也可以用 **Minecraft Server** 和 **Minecraft Client** 分别启动两端。

`runClient` 和 **Both Start** 都使用固定的开发玩家名 `Hwei`。本机离线专服会为这个名字生成稳定的 UUID。需要测试核心查询时，进服后在专服控制台执行 `lp user Hwei permission set ltsx.core.inspect true`，再在游戏中输入 `/ltsx core status`。

首次启动专服按 Minecraft 提示处理 [EULA](https://www.minecraft.net/eula)。仅本机调试时在 `run/server/server.properties` 中设置 `server-ip=127.0.0.1`。停服时在专服控制台输入 `stop`。

核心默认提供 `/ltsx core`，模块声明的命令挂在 `/ltsx <modId>` 下。当前来源没有可用子命令时隐藏相应前缀。**所有面向玩家的 LTSX 命令都必须通过 LuckPerms 授权**，包括状态查询和玩家通过 `/function` 发起的同步调用。模块用 `registration.permissions()` 登记节点、用 `runtime.permissions()` 复核操作，运维在 LuckPerms 中分配权限。未授权、权限不可用或会话失效时均拒绝执行，OP 也遵守此规则。

本机专服控制台和 RCON 共用控制台策略，来源分别记录。命令方块、命令方块矿车和数据包函数只可使用显式声明原生权限等级的命令。具体规则见[命令接入](docs/LTSXCORE-P0.md#命令接入)。示例命令只在[隔离工程](docs/LTSXCORE-P0.md#原生命令验证记录)中注册。

根工程直接加载每个模组的 JAR，无需手动放到 `run/*/mods/`。本机世界、配置和日志保存在 `run/`，不提交 Git，`./gradlew clean` 会保留它们。

正式和测试组合分别位于 `distribution/build/release/` 与 `distribution/build/test/`。将对应端目录中的 `mods/` 和 `ltsx-release.json` 一起部署到已安装 Minecraft 26.1 和 Fabric Loader 0.19.5 的干净实例中。专服还要复制 `libraries/sqlite/`，在 `-jar` 前加入 `--enable-native-access=ALL-UNNAMED`。构建机与专服平台不同时，用 `-Psqlite_target=linux-x64` 等[目标参数](docs/LTSXCORE-P1.md#数据库平台与分端)选取专服运行库。两端必须来自同一组合。输出不包含游戏本体或启动器。Loom 开发运行使用独立的开发标识，不要向开发目录重复复制发行 JAR。

## 创建业务模块

```sh
./gradlew createModule -Pmodule=logica -PmoduleName="Logica"
./gradlew :modules:logica:build
```

第一条命令根据[模块模板](templates/module/)生成 `modules/logica/`。第二次 Gradle 调用会自动发现新工程，IDE 中重新加载 Gradle 即可。模块 ID 采用 2–64 个小写字母、数字或下划线，以字母开头。`-PmoduleName` 可省略。生成器拒绝覆盖已有目录。更多说明见[模块开发入口](modules/README.md)。

模板保留 Fabric 的 `main` 和 `client`，并在 `ltsx:module` 入口登记运行对象工厂。每次开服都会创建一批新对象。所有模块完成 `onReady` 后，`ModuleRuntime.isRunning()` 才返回 `true`。正常停服时逆序执行 `onStopping` 和 `onStop`，启动失败时只逆序执行 `onStop`。参见[模块与生命周期接口](ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/module/)和[共享服务示例](modules/README.md#共享本服实例)。

## 架构规划

核心模组 `ltsxcore` 统一接入 LuckPerms，协调模块生命周期。**Service Registry 负责本服实例绑定，Management 统一提供服务清单、模块状态和监控指标。**

业务模块按玩法组织代码，方块、方块实体、加工规则和 Mixin 可由同一模块直接实现。客户端代码独立放在 `src/client/`。单人世界仅供内部调试。

**每个模组将自己的 `api/` 与实现打进同一个 JAR。** 核心和模块都可直接公开 Minecraft、Fabric 和已声明依赖的类型。例如 Logica 的热力查询可以直接接收 `ServerLevel` 和 `BlockPos`。使用其他模组的接口、事件或实现时，在 Gradle 和 `fabric.mod.json` 的 `depends` 中声明该模组。客户端专用接口放在 `client/api/`。

业务模块自行创建和销毁实例。共享实例只在 `onStart` 通过 `runtime.services().register(...)` 登记一次，消费方在 `onReady` 通过 `require(...)` 绑定后直接调用。模块直接用 **Fabric Event** 注册监听器，在提交成功后同步通知订阅者。多个模块需要相同的异常处理时，再提取无状态工具方法。LogicB 可以直接依赖 Create-Fly 制作接轴机器。使用 LTSX Create 的共用查询或加工事件时，再将它列为前置。

## 设计与开发

**新增或修改核心、业务模组的公共接口时，遵循[公共 API 设计规范](docs/LTSX-API-DESIGN.md)。** 设计前先确定入口和有效期，提交前按[变更与验收清单](docs/LTSX-API-DESIGN.md#变更与验收清单)核对使用方、分端和失败处理。现有调用示例见[模块开发说明](modules/README.md)。

- [总体方案与封闭生态](docs/LTSX-NEXT.md#封闭生态与版本基线)
- [ltsxcore 与模块职责](docs/LTSX-NEXT.md#ltsxcore-与模块职责)
- [工程结构、模组打包与发行装配](docs/LTSX-NEXT.md#fabric-平台与工程结构)
- [模块 API 与依赖规则](docs/LTSX-NEXT.md#模块-api-的管理与调用)
- [直接调用、Service Registry 与 Fabric Event](docs/LTSX-NEXT.md#模块间通信)
- [机械动力与 Create-Fly](docs/LTSX-NEXT.md#机械动力与-create-fly)
- [模块开发规范](docs/LTSX-NEXT.md#模块开发规范)
- [原版机制与 Mixin](docs/LTSX-NEXT.md#原版机制与-mixin)
- [多线程工作流程与 Scheduler](docs/LTSX-NEXT.md#多线程工作流程与-scheduler)
- [Service Registry 与 Management 的边界](docs/LTSX-NEXT.md#服务与管理的边界)
- [Management 统一管理](docs/LTSX-NEXT.md#management-统一管理)
- [快照与指标新鲜度](docs/LTSX-NEXT.md#快照与指标新鲜度)
- [公共基础设施的管理](docs/LTSX-NEXT.md#公共基础设施的管理)
- [Grafana 与游戏内开发人员 GUI](docs/LTSX-NEXT.md#grafana-与游戏内开发人员-gui)

## 第一阶段规划

`ltsxcore` 截至步骤 6.1 已提供 **10 组公共 API**。第一阶段计划扩展到 **13 组**。

- **P0** 提供模块与生命周期、Service Registry、Permission 和命令接入。验证从启动、绑定、授权到广播与停服的完整流程，全程无需管理快照。
- **P1** 已通过[本服目录与生命周期](docs/LTSXCORE-P1.md#步骤-1-验证记录)、[Config API](docs/LTSXCORE-P1.md#步骤-2-验证记录)、[Database API](docs/LTSXCORE-P1.md#步骤-21-验证记录)、[Management 上报](docs/LTSXCORE-P1.md#步骤-3-验证记录)、[只读快照](docs/LTSXCORE-P1.md#步骤-4-验证记录)、[客户端聊天组件](docs/LTSXCORE-P1.md#步骤-41-验证记录)、[聊天输入](docs/LTSXCORE-P1.md#步骤-42-验证记录)、[服务端聊天投递与交互](docs/LTSXCORE-P1.md#步骤-43-验证记录)、[Networking](docs/LTSXCORE-P1.md#步骤-44-至-46-验证记录)和[四条核心管理查询](docs/LTSXCORE-P1.md#步骤-5-验证记录)的分步验收。模块可通过 `runtime.management()` 上报健康、累计次数和当前值，无需登记共享服务。`runtime.snapshot(action, scope)` 复核本次权限后返回指定视图。

**[P1 步骤 6 隔离集成](docs/LTSXCORE-P1.md#步骤-6-验证记录)已通过分步验收。** 双玩家实收、广播事件与指标一致，欢迎配置降级、共享库联查和暂停模拟均已验证。正式组合仍为零业务模块。[步骤 6.1 原版存档与跨模块服务](docs/LTSXCORE-P1.md#步骤-61-验证记录)已通过 ST1–ST8。六类存档由模块[声明和绑定](modules/README.md#原版对象存档)，无需启用数据库。下一步是 6.2，完成下表三项后进入[步骤 7 故障与重开](docs/LTSXCORE-P1.md#步骤-7-故障与重开)和发行回归。

| 待开发 | 交付范围 |
|---|---|
| [6.2 Accessory](docs/LTSXCORE-P1.md#步骤-62-accessory-封装-trinkets) | 按 [6.2.1–6.2.8](docs/LTSXCORE-P1.md#饰品实施顺序) 验证 Trinkets 双端依赖，支持玩家与其他生物的标准槽位、模块扩展、动态容量和装备行为 |
| [6.3 WorldGen](docs/LTSXCORE-P1.md#步骤-63-worldgen-生成框架) | 增加可选 LTSX 预设与生成框架，保留原版预设，允许模块为不同维度实现生成器。正式地形算法单独开发 |
| [6.4 Dimension](docs/LTSXCORE-P1.md#步骤-64-dimension-多世界管理器) | 多世界创建、导入、动态装卸、传送、重置与删除，独立授权并保护存档 |

使用步骤 5.1 之前的权限或客户端入口时，须按[迁移对照](docs/LTSXCORE-P1.md#入口迁移对照)更新并重新编译。

模块在自己的 `onStart` 调用 `runtime.config().request("main", AssistantConfig.class, AssistantConfig::new)`。核心管理 `config/ltsx/<modId>/main.json`，同一个文件可以包含开关、范围、区间、枚举、列表和嵌套分类。运行期只读内存，完整示例见[配置类与模块接入](docs/LTSXCORE-P1.md#模块接入示例)。

P1 的 [Database API](docs/LTSXCORE-P1.md#database-api-与共享-sqlite) 通过核心配置 `config/ltsx/ltsxcore/main.json` 管理一个共享 SQLite 文件，默认路径为 `config/ltsx/ltsx.db`。模块提供行类和表构造类，声明字段、初始数据和共享权限，支持类型化读写、参数化 SQL 和跨模块联查。表所属模块维护[结构版本与迁移 SQL](docs/LTSX-API-DESIGN.md#数据版本与迁移职责)，核心管理文件和连接，在启动事务中执行并校验迁移。无表请求时只生成核心配置，不开库，也不启动数据库线程。

服务端模块通过 [runtime.chat()](modules/README.md#服务端聊天投递) 向指定玩家发送和更新消息、处理卡片点击。受保护的操作通过 `context.action()` 传递原始身份。客户端模块在 [LtsxClient.register](modules/README.md#客户端接入) 中登记聊天和网络扩展，通过 [LtsxClient.chat()](modules/README.md#添加与修改消息) 添加原版组件、富文本或[交互卡片](modules/README.md#交互卡片)，用句柄原位更新。聊天装饰沿用原版 `ChatType`。普通聊天输入 `&` 可选择格式码，输入框上方实时预览富文本。模块可[注册聊天补全](modules/README.md#注册聊天补全)和[复用滑动动画](modules/README.md#复用滑动动画)。`/` 命令补全沿用原版。

模块通过 [registration.networking() 和 runtime.networking()](modules/README.md#网络通信) 声明消息、绑定接收器并收发。发行握手和聊天已经接入，客户端与专服需要同步升级。流量快照按模块和方向统计压缩前载荷，保留[直发基线](docs/LTSXCORE-P1.md#步骤-44-至-46-验证记录)。

本机控制台、RCON 和拥有 `ltsx.core.inspect` 的玩家可使用[四条只读查询](docs/LTSXCORE-P1.md#四条管理查询)，包括 `/ltsx core status`、`/ltsx core modules`、`/ltsx core services` 和 `/ltsx core metrics`。列表支持 `[module <modId>] [page <n>]`，例如 `/ltsx core metrics module ltsxcore page 2`。每页最多 20 项，翻页时重新授权并标明实际读取的快照版本。业务暂停不改变绑定关系，快照发布失败不影响模块调用。四条查询保持只读，无需部署外部面板。检查权限不授予计划中的维度操作权限。

在隔离工程中使用临时提供方、调用方和测试方块验证原生类型、服务绑定、分端加载与会话失效。另测 Fabric Event 的生命周期、回调线程与异常隔离。以广播为例，直接调用和跨模块转调均检查 `ltsx.assistant.broadcast`。机械动力单独验收，第一阶段无需安装 Create-Fly。

- [ltsxcore P0 开发顺序、工程结构与四组 API 设计](docs/LTSXCORE-P0.md)
- [P0 发行回归、32 项验收结果与清理记录](docs/LTSXCORE-P0-ACCEPTANCE.md)
- [P1 开发方案与 116 项验收计划](docs/LTSXCORE-P1.md) · [数据库专项验收](docs/LTSXCORE-P1.md#database-api-专项验收)
- [第一阶段 API 清单与取舍](docs/LTSX-NEXT.md#第一阶段-api-清单)
- [权限与广播](docs/LTSX-NEXT.md#权限与广播)
- [实施路线](docs/LTSX-NEXT.md#实施路线与验收)
- [第一阶段验收标准](docs/LTSX-NEXT.md#第一阶段验收标准)
- [Networking 模块指南](modules/README.md#网络通信) · [网络专项验收](docs/LTSXCORE-P1.md#networking-专项验收) · [DCC 独立待办](docs/TODO-DCC.md)

## 后续统一管理与监控

Database、Storage 和 Networking 分别按模块记录数据库请求、存档操作和消息流量。Management 汇总指标。后续按需接入 Scheduler、Prometheus、Grafana 和游戏内开发人员 GUI。

**[Storage 与 Database 各自独立](docs/LTSX-NEXT.md#storage-与-database-的分工)。** 玩家专精、机器状态和维度进度随原版对象保存。对外余额、大量统计、方块变更和反作弊记录由 Database 管理。模块可显式将存档快照写入数据库备份，副本不自动回写。SQLite 使用专用执行队列，通用调度和热力并行计算单独验收。
