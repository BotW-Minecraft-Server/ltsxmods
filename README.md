# LTSX NEXT

LTSX NEXT 是面向 LTSX 自有专用服务器和配套客户端的封闭式 Minecraft 游戏系统。开发分支为 `next`，开发线为 **26.1.x**，默认开发、构建和验收版本固定为 **Minecraft Java 版 26.1 · Fabric · Java 25**。当前仅有方案文档，尚无可运行的实现。

核心模组 `ltsxcore` 统一接入 LuckPerms，协调模块生命周期，并通过 Management 管理本服状态、服务信息和指标。业务模块按玩法组织代码，方块、方块实体、加工规则和 Mixin 可由同一模块直接实现。客户端代码独立放在 `src/client/`。单人世界仅供内部调试。

**每个模组将自己的 `api/` 与实现打进同一个 JAR。** 核心和模块都可直接公开 Minecraft、Fabric 和已声明依赖的类型。例如 Logica 的热力查询可以直接接收 `ServerLevel` 和 `BlockPos`。使用其他模组的接口、事件或实现时，在 Gradle 和 `fabric.mod.json` 的 `depends` 中声明该模组。客户端专用接口放在 `client/api/`。

业务模块自行创建和销毁实例。需要跨模块共享的对象在 `onStart` 登记到 **Service Registry**，消费方在 `onReady` 绑定后直接调用。模块直接用 **Fabric Event** 注册监听器，在提交成功后同步通知订阅者。多个模块需要相同的异常处理时，再提取无状态工具方法。LogicB 可以直接依赖 Create-Fly 制作接轴机器。使用 LTSX Create 的共用查询或加工事件时，再将它列为前置。

## 设计与开发

- [总体方案与封闭生态](docs/LTSX-NEXT.md#封闭生态与版本基线)
- [ltsxcore 与模块职责](docs/LTSX-NEXT.md#ltsxcore-与模块职责)
- [工程结构、模组打包与发行装配](docs/LTSX-NEXT.md#fabric-平台与工程结构)
- [模块 API 与依赖规则](docs/LTSX-NEXT.md#模块-api-的管理与调用)
- [直接调用、Service Registry 与 Fabric Event](docs/LTSX-NEXT.md#模块间通信)
- [机械动力与 Create-Fly](docs/LTSX-NEXT.md#机械动力与-create-fly)
- [模块开发规范](docs/LTSX-NEXT.md#模块开发规范)
- [原版机制与 Mixin](docs/LTSX-NEXT.md#原版机制与-mixin)
- [多线程工作流程与 Scheduler](docs/LTSX-NEXT.md#多线程工作流程与-scheduler)
- [Management 统一管理](docs/LTSX-NEXT.md#management-统一管理)
- [公共基础设施的管理](docs/LTSX-NEXT.md#公共基础设施的管理)
- [Grafana 与游戏内开发人员 GUI](docs/LTSX-NEXT.md#grafana-与游戏内开发人员-gui)

## 第一阶段

`ltsxcore` 提供 **6 组公共 API**，涵盖模块与生命周期、Service Registry、Management、Permission、命令接入和配置。模块直接使用原生玩家、服务器、消息和 SLF4J 日志。命令参数交给 Brigadier，核心统一管理 `/ltsx` 路径和操作来源。

本机控制台或拥有 `ltsx.core.inspect` 的玩家可使用 `/ltsx core status`、`/ltsx core modules`、`/ltsx core services` 和 `/ltsx core metrics`。四条命令从统一的管理快照读取数据。第一阶段的管理功能仅供查询，无需部署外部面板。

使用打包后的 Assistant、Probe 和测试方块验证原生类型、服务绑定、分端加载与会话失效。另测 Fabric Event 的生命周期、回调线程与异常隔离。玩家直接使用 Assistant 广播或通过 Probe 转调，均检查 `ltsx.assistant.broadcast`。机械动力单独验收，第一阶段无需安装 Create-Fly。

- [第一阶段 API 清单与取舍](docs/LTSX-NEXT.md#第一阶段-api-清单)
- [权限与广播](docs/LTSX-NEXT.md#权限与广播)
- [实施路线](docs/LTSX-NEXT.md#实施路线与验收)
- [第一阶段验收标准](docs/LTSX-NEXT.md#第一阶段验收标准)

## 后续统一管理与监控

Scheduler、Storage 和 Networking 通过模块身份记录任务、存储操作与消息流量。模块主动上报热力、专精等业务指标。Prometheus 采集脱敏指标，Grafana 展示历史趋势。游戏内开发人员 GUI 通过服务器查询同一份快照。后续管理操作单独授权、校验和审计。

先测量同步路径，再决定是否引入 `LtsxScheduler`。服务器线程采集快照，后台计算或执行 I/O，后续 tick 按预算校验和提交结果，再触发 Fabric Event。调度器与热力并行计算单独验收，第一阶段无需业务线程池。
