# LTSX NEXT

面向 Minecraft Java 版 **1.21.1** 的 Fabric 模组开发框架与玩法模组。开发分支为 `next`，目标环境为 Java 21、Fabric Loader 和 Fabric API。

项目从零设计，目前处于方案阶段。此分支仅包含文档，尚无可构建或运行的实现。

## 设计文档

- [LTSX NEXT 总体方案](docs/LTSX-NEXT.md)
- [Fabric 平台与工程结构](docs/LTSX-NEXT.md#fabric-平台与工程结构)
- [模块开发规范](docs/LTSX-NEXT.md#模块开发规范)
- [第三方模组集成](docs/LTSX-NEXT.md#第三方模组集成)
- [模块间通信](docs/LTSX-NEXT.md#模块间通信)
- [实施路线与验收](docs/LTSX-NEXT.md#实施路线与验收)

第一项验收是在 Fabric 专用服务器和单人游戏中加载独立的 Assistant 模组，让玩家与控制台都能执行 `/ltsx assistant status`。这条路径不依赖外部玩法模组。
