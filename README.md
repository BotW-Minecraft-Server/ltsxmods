# LTSX NEXT

LTSX NEXT 是面向 LTSX 自有专用服务器和配套客户端的封闭式 Minecraft 游戏系统。开发分支为 `next`，开发线为 **26.1.x**，默认开发、构建和验收版本固定为 **Minecraft Java 版 26.1 · Fabric · Java 25**。当前仅有方案文档，尚无可运行的实现。

核心模组 `ltsxcore` 提供基础 API，统一接入 LuckPerms 并管理每次开服的服务实例。业务模块按玩法组织代码，方块、方块实体、加工规则和 Mixin 可由同一模块直接实现。按需用 `api/` 公开纯 Java 契约，客户端代码独立放在 `src/client/`。单人世界仅供内部调试。

模块可以直接依赖其他模块或选定的第三方模组，复用具体实现。需要本服共享实例时用 **Service**，已完成的变化用 **Event** 同步通知该类型的全部订阅者。LogicB 可以直接依赖 Create-Fly 制作接轴机器。多个模块需要共享机械查询、上游加工通知或修复时，再引入 LTSX Create。

## 设计与开发

- [总体方案与封闭生态](docs/LTSX-NEXT.md#封闭生态与版本基线)
- [ltsxcore 与模块职责](docs/LTSX-NEXT.md#ltsxcore-与模块职责)
- [工程结构与发行装配](docs/LTSX-NEXT.md#fabric-平台与工程结构)
- [模块 API 的管理与调用](docs/LTSX-NEXT.md#模块-api-的管理与调用)
- [直接调用、Service 与 Event](docs/LTSX-NEXT.md#模块间通信)
- [机械动力与 Create-Fly](docs/LTSX-NEXT.md#机械动力与-create-fly)
- [模块开发规范](docs/LTSX-NEXT.md#模块开发规范)
- [原版机制与 Mixin](docs/LTSX-NEXT.md#原版机制与-mixin)

## 第一阶段

通过 Assistant、Probe 和测试方块验证服务绑定、事件广播、跨模块继承与分端加载。玩家直接调用 Assistant 和通过 Probe 转调同一自由文本广播，均检查 `ltsx.assistant.broadcast`。机械动力单独验收，第一阶段无需安装 Create-Fly。

- [11 组 ltsxcore API](docs/LTSX-NEXT.md#第一阶段-api-清单)
- [权限与广播](docs/LTSX-NEXT.md#权限与广播)
- [实施路线](docs/LTSX-NEXT.md#实施路线与验收)
- [第一阶段验收标准](docs/LTSX-NEXT.md#第一阶段验收标准)
