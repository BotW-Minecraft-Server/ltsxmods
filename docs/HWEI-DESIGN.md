# Hwei 开发方案

**状态为设计草案，尚未实现。** Hwei 面向 Fabric 26.1 及后续逐版验证的版本。首个开发与验收基线跟随 [LTSX NEXT](../gradle.properties)，使用 Minecraft Java 26.1、Fabric Loader 0.19.5、Fabric API 0.145.1+26.1、Java 25 和官方名称。本文中的 Hwei 类型、Core 新入口、工程目录和测试任务均为拟议设计。现有 API 以[模块开发说明](../modules/README.md)为准。

**Hwei 定位为 LTSX 通用客户端表现框架。** 它为界面、HUD 和游戏世界中的实体提供可复用的绘制、模型与动画能力。业务模块决定呈现什么，Core 的客户端适配层把已同步的状态交给 Hwei。独立模组也可以直接使用 Hwei，无需连接 LTSX 服务器。

**首个交付目标仍是让模块用少量代码做出原版风格的弹窗。** 弹窗由代码绘制外框，允许原版输入框、Hwei 按钮和模块自绘控件共存。窗口缩窄时按钮换行，打开子弹窗再返回时保留输入和焦点，容器内确认操作不会关闭背包。随后扩展机械面板、HUD、联网 Menu、模型预览和实体挂载渲染。

| 开发时要回答的问题 | 方案 | 验收编号 |
|---|---|---|
| 谁拥有绘制、组件和业务状态 | [工程与架构](#工程与架构) · [公开入口](#公开入口) | B01–B03 |
| 如何在玩家身上和装备页展示同一件饰品 | [实体挂载与模型预览](#实体挂载与模型预览) · [饰品渲染分工](#饰品渲染分工) | T06–T07、X07 |
| 是否将 Hwei 编入 Core，何时向社区发布 | [工程与发行选择](#工程与发行选择) · [制品与依赖方向](#制品与依赖方向) | B01–B03、H8 |
| 如何画出可变尺寸的原版界面 | [Canvas 与像素模板](#canvas-与像素模板) · [Palette 通用配色](#palette-通用配色) | P01–P05、X01–X07 |
| 怎样接入原版按钮、输入框和第三方控件 | [布局与组件](#布局与组件) · [AbstractWidget 兼容](#abstractwidget-兼容) | W01–W08 |
| 弹窗如何返回、替换和关闭 | [Navigator 导航](#navigator-导航) · [弹窗完整示例](#弹窗完整示例) | N01–N08 |
| 如何复用模板与服务端数据 | [模板和游戏内组件](#模板和游戏内组件) · [LTSX 集成](#ltsx-集成) | T01–T07、M01–M06 |
| 何时可以发布 | [分阶段开发](#分阶段开发) · [像素级验收](#像素级验收) · [交付与证据](#交付与证据) | 各阶段关联用例 |

## 工程与架构

Hwei 继承 Fizzy 的组件化经验，独立设计 API 和实现。开发者可以按内容、像素、比例或锚点布局，物品格仅用于需要网格的区域。界面遵循 Minecraft 的像素轮廓、阶梯角、左上高光、右下暗边、原版字体和紧凑交互。机械面板借鉴机械动力的图标操作、滚轮数值、Shift 详情、分离背包与侧面模型展示。默认风格省去大圆角、模糊玻璃、浮动阴影和悬浮放大。

### 表现能力与边界

| 能力 | Hwei 提供 | 调用方提供 |
|---|---|---|
| GUI 与 HUD | 窗口、布局、输入、控件、导航和叠加层 | 页面内容、交互意图、可展示的本地状态 |
| Canvas | 二维绘制、图标、变换、裁切与层序 | 图案、尺寸和组件绘制逻辑 |
| Model | 模型定义、实例、局部变换和挂载绘制 | 模型资源、宿主提供的挂点变换、实例的使用期限 |
| Animation | 界面过渡、骨骼与动画播放、时钟和混合 | 动作选择及切换条件，例如飞行时展开翅膀 |
| Material | 纹理与材质引用、共享缓存、重载和释放 | 素材、材质参数和缺失时的外观选择 |
| Viewport | 局部相机、深度、裁切、旋转与缩放 | 预览对象和初始视角 |

以上能力由同一个客户端框架提供。Hwei 不判定装备是否合法，不修改槽位、物品或实体属性，不接管世界相机。基础饰品渲染见 [P1 步骤 6.2.7](LTSXCORE-P1.md#627-客户端模型同步与持久化)。

### 从模块到画面

```text
独立客户端模组 ──────────────┐
LTSX 业务模块 → Core 客户端适配 ─┴→ Hwei 的 Screen、容器浮层或 HUD
                                          ↓
                              Navigator 与当前组件树
                              布局、输入、状态、动画
                                          ↓
                       原版 Widget 桥接    自绘组件与图标
                              ↓           ↓
                              │       Painter + Palette
                              │           ↓
                              │         Canvas
                              └─────┬─────┘
                            GuiGraphicsExtractor
```

上图是界面路径。联网 Menu 通过 Core Networking 交换业务数据，Hwei 只接收可展示的状态并向调用方报告选择、确认或关闭。原版控件和自绘组件共享布局、裁切、层序和输入所有权。世界中的模型从实体渲染回调取得姿态，直接向当前场景提交绘制，不经过 Screen、Navigator 或 GUI 视口。

### 工程与发行选择

**建议 H0 起同仓独立开发，先随 LTSX 客户端集成发行。** 独立开发指独立编译、单独的客户端 JAR 和可脱离 Core 的消费测试。团队可以沿用同一仓库、同一构建命令和同一交付节奏。首期无需另建仓库、公开发布或承诺跨版本兼容。

| 方案 | 初期成本 | 后续演进与验证 |
|---|---|---|
| 同仓独立工程，先随 LTSX 交付 | H0 需处理客户端依赖、分端清单和最小消费样例 | 可用同一 JAR 验证独立与集成两种环境。发布社区版时主要补充兼容说明、使用文档和发布流程 |
| 先写入 Core 客户端源码，后续再拆 | 初期可沿用 Core 的构建与客户端入口，少维护一个制品 | 拆分时需迁移注册入口、资源命名空间、缓存和重载回调，清理对连接、聊天和装备类型的依赖。已有调用方可能需要改包名或重新编译 |

模型和动画同时用于界面与世界，资源的有效期又不同于服务器连接。尽早在没有 Core 的客户端验证这些能力，可以发现对会话和业务状态的隐式依赖。若近期只需要披风随人物姿态移动，可只交付 6.2.7 的原版渲染路径，通用框架按 H0–H8 独立推进。

若只打算验证一个 LTSX 专属页面，先在 Core 客户端做局部原型的成本更低。若以后决定从 Core 拆出通用框架，原型阶段就应隔离资源命名空间、模型注册和重载逻辑，通过适配层接收业务数据。这个方案仍需在拆分时补做独立消费测试和调用方迁移，因此不建议将整套 Hwei 放入 `ltsxcore.jar`。

**社区发行单独决策。** 收集实际调用方对独立复用、接入成本和 API 变化的反馈。出现明确的外部复用需求后，结合独立样例、资源授权、版本兼容测试和维护能力决定是否发布。优先发布同一份通过验证的 Hwei 制品，LTSX 适配与业务素材留在原工程。无社区发行需求时继续内部集成和独立加载测试。

### 制品与依赖方向

拟采用同仓独立工程 `:hwei`，模组 ID 为 `hwei`，只装在客户端。LTSX 专属的连接身份、业务协议和饰品适配留在 Core 侧。Hwei 基础制品不依赖 Core、Trinkets、Launcher、FizzyBubble、Create 或 GeckoLib。

| 交付位置 | 负责的能力 | 使用方 |
|---|---|---|
| `hwei/src/client/java/link/botwmcs/hwei/client/api/` | `Hwei` 入口和 `canvas`、`style`、`icon`、`layout`、`component`、`navigation`、`template`、`animation`、`hud`、`model`、`material`、`viewport` | 独立客户端模组、Core 的客户端适配和业务模块的客户端 |
| `hwei` 的客户端内部包 | 26.1 绘制后端、原版适配、输入路由、模型实例、材质缓存、资源重载与诊断 | 仅 Hwei 实现使用 |
| `ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/menu/` | 共享数据定义、协议声明、逐服处理、会话句柄与结果 | 业务模块公共入口和服务端运行对象 |
| `ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/hwei/` | 联网页面工厂、Play 会话、Chat 适配和 LTSX 专属样式 | 使用 Core 的客户端模块 |
| Core 客户端饰品适配 | 将 Accessory 的挂点、姿态和只读展示状态转换成 Hwei 的模型绘制输入。依赖两方的代码只在集成组合加载 | 使用高级饰品外观的客户端模块 |
| 业务模块 | 业务模型、权限、操作、专属组件、模型素材与动画选择 | 例如 Logica 的符文格、披风或 LogicB 的转速表 |

实施前核对[公共 API 规范](LTSX-API-DESIGN.md)和[构建与分端装配](LTSX-NEXT.md#构建与分端装配)。以下是 H0 需要处理的实际工程差异。

1. 当前 [settings.gradle.kts](../settings.gradle.kts) 只发现 Core、发行工程和业务模块。[根构建](../build.gradle.kts) 会给业务模块添加 Core 依赖。为 `:hwei` 单列客户端工程，禁止反向引入 Core，禁止加入 `ltsx:module` 逐服目录。各模组独立发 JAR，禁止复制或嵌套其他模组类。
2. 使用 Hwei 类型的工程必须显式声明客户端编译依赖。客户端专用模组在 `fabric.mod.json` 中声明 `environment=client` 和直接前置。双端模组的客户端依赖需逐端校验，不能让专服解析一个必须安装 Hwei 的无条件前置。H0 用最小消费工程验证元数据方案。若双端元数据不能表达该关系，将依赖 Hwei 的装配入口放入单独的客户端适配模组，由它显式 `depends` 两方，保留公共协议包与调用约定。选定方案后同步构建校验、模板和模块指南。
3. 当前 [distribution](../distribution/build.gradle.kts) 以专服文件生成模组记录。扩展为先收集两端制品并标明适用端，再分别生成文件清单。客户端专有 Hwei 参与共同发行标识的计算，专服清单和模组目录均不含它。验证零业务模块组合、缺件、错版、重复类、错误端引用和两端握手。
4. 独立加载测试只要求匹配的 MC、Loader 和 Fabric API。每次升级检查版本适配、分端、渲染和输入用例，通过后再声明兼容。Hwei 不接管全局聊天、字体或任意第三方 Screen。

### 从 Launcher 保留什么

以下参考固定于 [Launcher c53130a](https://github.com/BotW-Minecraft-Server/launcher/tree/c53130a6252349f8cd3ffceca657cf86ff28e92f)。它提供了设计样本和对照方法，不作为 Hwei 的运行时依赖。

| 原型 | Hwei 的取舍 |
|---|---|
| [FizzyGuiPainter](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/src/client/java/link/botwmcs/launcher/client/fizzy/util/FizzyGuiPainter.java) | 保留像素角色、非对称阶梯角、九宫格伸缩和凹凸面，拆开模板、配色与绘制后端 |
| [VanillaLikeAbstractButton](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/src/client/java/link/botwmcs/launcher/client/fizzy/widget/VanillaLikeAbstractButton.java) | 保留单色生成多状态、焦点反馈和自定义内容。提取通用 Palette |
| [Icon 与 IconPainter](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/docs/fizzy-icons.md) | 保留字符画、颜色校验、最近邻采样、PNG 导入导出和重载思路。原型已有的 190 个 Essential 来源图标不纳入 Hwei 内置库 |
| [MultiPurposePopup](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/docs/fizzy-popup.md) | 保留主窗和页脚分离、传入原版实例、分组换行和返回历史。用 Navigator 统一管理 |
| [ScrollElement](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/docs/scroll-element.md) 与 [双栏选择页](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/src/client/java/link/botwmcs/launcher/client/screen/popup/MuaAuthSelectorScreen.java) | 由布局器统一分栏、滚动条占位、裁切、焦点滚入和尺寸变化。页面只声明内容与操作 |
| [PlayerEntityElement](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/docs/player-entity-element.md) | 保留原版玩家预览与拖动旋转。区分共享资源、页面私有资源和视图实例 |

### 一帧如何工作

1. 客户端线程应用已确认的数据和输入事件。状态变化分别标记结构、布局、命中区域或绘制失效。仅颜色变化时保留布局。
2. 布局器从根向下传递尺寸约束，子节点测量，父节点安排最终边界。生成本帧不可变的边界、有效裁切、变换和层序。滚动或窗口变化后，下一次命中前完成必要重排。
3. 提取阶段从后向前遍历可见节点。Painter 使用局部 Canvas 画面板，组件绘制内容，原版控件走原生提取入口。浮层、拖拽物与 Tooltip 由宿主按层提交。只在层序和裁切语义不变时合并指令。
4. Minecraft 后端借用 `GuiGraphicsExtractor`，完成矩阵、裁切、图层与渲染状态提交。退出回调时恢复栈，禁止跨帧保存提取器和缓冲区。渲染阶段不得改树、发包或执行业务提交。
5. 后台工作只处理不可变数据，完成后切回客户端线程核对宿主、页面代次与连接。页面最终移除时取消订阅、动画和未完成的本地任务，释放自有资源。业务结果以服务端回执为准。

## 公开入口

以下为**拟议签名与 Java 用法**，用于评审调用成本，实施时在隔离消费工程编译。示例中 `Component` 指 Minecraft 的 `net.minecraft.network.chat.Component`，Hwei 节点称为 `HweiComponent`。`row`、`column`、`text`、`widget`、`button` 等为 `link.botwmcs.hwei.client.api.Hwei` 的静态工厂。生产文本使用可翻译组件，示例中的业务数据和服务由调用模块提供。

| 入口 | 时机与作用 | 错误与生命周期 |
|---|---|---|
| `Hwei.popup(title)`、`Hwei.grid54(title)`、`Hwei.screen(title)` | 构建模板，`build()` 只产生可复用的 `PageSpec`，工厂每次打开创建独立内容 | 不切屏。定义中不捕获上一次玩家、连接或已挂载控件 |
| `Hwei.navigator(host)` | 客户端线程取得当前宿主的根导航入口，可从本地菜单使用 | 宿主不可用时返回空的 `Optional<Navigator>`。事件中优先使用 `page.navigator()` |
| `Hwei.register(moduleId, callback)` | 独立模组在 Fabric 客户端初始化时登记命名图标、主题、HUD 工厂和模型定义等 | 限当前命名空间，回调结束后入口失效，客户端启动完成时冻结。重复 ID、越期登记报错 |
| `HweiComponent`、`Canvas`、`Palette` | 模块可直接组合、实例化组件，局部图案和控件无须登记。Context 只在当前回调有效 | 声明参数错误抛 `IllegalArgumentException`，错误线程、重复挂载等抛 `IllegalStateException` |
| `LtsxClient.register(id, reg -> …)` 中的 `reg.hwei()` | Core 客户端登记联网页面和 HUD 工厂，普通绘制无需连接 | 扩展[现有客户端入口](../modules/README.md#客户端接入)，复用一次登记和冻结流程 |
| `LtsxClient.current()` 取得的 `client.hwei()` | 当前 Play 连接的页面与 HUD 句柄 | 断线或重新配置使旧句柄失效，旧回调不得通过重新取 current 将结果转交新会话 |

## Canvas 与像素模板

### 绘制约定

以 GUI 像素为单位，原点在组件内容区左上，X 向右、Y 向下。公开的 `Bounds(x, y, width, height)` 采用半开区间，右边和下边不命中。只在后端换算成 `fill(left, top, right, bottom, argb)`。负尺寸拒绝，零尺寸跳过。布局吸附到整数 GUI 边界，像素图案保留源像素边界到最终光栅化，避免在非整数缩放时重复取整。

| 能力 | 代表操作 | 必须满足 |
|---|---|---|
| 像素与图形 | `pixel`、`rect`、`outline`、`line`、`pixelArc`、`path`、`gradient` | 默认像素边缘，曲线和仪表可显式选择平滑模式 |
| 局部绘制 | `translate`、`clip`、`opacity`、`transform` | 嵌套裁切取交集，作用域退出或抛错后恢复。原版控件的变换限制见 W07 |
| 图案与资源 | `pattern`、`tile`、`nineSlice`、`icon`、`sprite` | 支持代码色块、原生 GUI Sprite 和资源包。裸纹理标识与图集 Sprite 使用不同入口 |
| Minecraft 内容 | `text`、`item`、`itemDecorations`、`tooltip`、`model` | 复用字体、物品、附魔光效、耐久与原版悬浮提示。3D 由专用视口提交 |

### PixelPattern 和 NineSlice

`PixelPattern` 保存不可变的矩形字符阵列及字符到颜色角色或固定 ARGB 的映射。构造时复制数据，检查宽高、乘法溢出、等长行、透明字符和全部角色。错误需指明图案 ID、行列及缺少的符号。固定图标、九宫格、平铺材质、动画帧共用该定义。

下面是 Launcher 已核对的 26.1 原版容器外框模型。`.` 透明，`O` 轮廓，`H` 高光，`C` 主体，`S` 阴影。四角分别保留，镜像一个角会丢失像素差异。

```text
..OOOO...
.OHHHHO..
OHHHHHCO.
OHHHCCSSO
OHHCCCSSO
OHHCCSSSO
.OCSSSSSO
..OSSSSO.
...OOOO..
```

- 固定四个 4×4 角，横边只拉伸中间一列，竖边只拉伸中间一行，中心填充。宽度 `w` 不足 8 时，左侧取 `min(4, ceil(w/2))`，右侧取 `min(4, w-left)`。高度同理，从外沿保留角像素，不重叠、不越界。
- 通用 `NineSlice` 分别接受上下左右边距。对可平铺材质保留完整纹理周期，最后一段裁切。仪表和进度条先按全宽画形状，再按进度裁切，避免端帽随进度缩放。
- `PanelPainter`、`ButtonPainter`、`SlotPainter` 等只读样式和状态。原版外框、机械金属包边、铆钉、铭牌等由独立绘制器组合。轮廓形状、颜色和凹凸方向可以分别替换。

```java
// 模块定义一个可换色的小型十字标记。透明度归颜色角色管理。
private static final PixelPattern PLUS = PixelPattern.builder()
    .color('.', 0x00000000)
    .role('X', ColorRole.TEXT)
    .pixels("..X..", "..X..", "XXXXX", "..X..", "..X..")
    .build();

void drawMark(Canvas canvas, Bounds area, Palette palette) {
    canvas.nineSlice(Frames.VANILLA, area, palette);
    canvas.pattern(PLUS, area.x() + 5, area.y() + 5, palette);
}
```

### 图标与资源

内置图标按语义分组，先完成确认、取消、返回、清除、加减、过滤、排序、锁定、齿轮、输入、输出等。主规格为 16×16，放进 18×18 的紧凑按钮四周各留 1px。允许 8×8、12×12、24×24、非方形和模块自定义尺寸。图标本身没有点击行为，按钮提供可朗读名称和 Tooltip。

简单图案可预先合并同行同色区间，跳过透明段。重复图标可按定义、实际色板和资源代次共享最近邻纹理或图集。位置和临时透明度不进入缓存键。记录缓存大小，限制动态配色产生的变体。资源重载后重新解析，页面只归还自己的句柄，共享纹理由缓存统一释放。导入工具只处理自制或已确认可用的源图，保留原尺寸和 RGBA，输出可重复生成并记录来源。模块可通过命名空间提供自己的图标。

## Palette 通用配色

一个 Palette 可以同时交给窗口、按钮、选择项、滑块、进度条、图标和模块自绘组件。模块只给一种主色即可获得完整状态，也可以逐项覆盖。原版 `AbstractWidget` 默认保留自己的绘制与资源包，只有显式实现 Hwei 配色适配的控件才接受换色。

### 颜色、形状与状态

| 类型 | 表达内容 | 例子 |
|---|---|---|
| `Palette` | 不可变的颜色角色表和控件状态规则 | `Palettes.VANILLA`、`Palette.fromRgb(0x336699)` |
| `ColorRole` | `SURFACE`、`OUTLINE`、`HIGHLIGHT`、`SHADE`、`TEXT`、`TEXT_SHADOW`、`ACCENT`、`DISABLED_TEXT` | 同一齿轮图案按角色换成铜色或铁色 |
| `ControlState` | 可用、悬浮、键盘聚焦、按下、选中等独立标志 | 按下时保留焦点提示，选中时显示勾或指示灯 |
| `ResolvedColors` | 本次绘制解析出的完整 ARGB 色值 | 直接传入 Painter，避免每个控件自行计算 |
| `Material` 与 `Theme` | 材质描述纹理、接缝和铆钉。主题组合调色板、绘制器、边距、字体和动效 | `VANILLA`、`MECHANICAL`、`HWEI`，保留 Launcher 的深色、蓝色和绿色变体 |

`Palette.fromRgb(int)` 取低 24 位并补不透明 Alpha。`Palette.fromArgb(int)` 保留透明度。显式角色值为直通 Alpha 的 `0xAARRGGBB`。颜色计算在 8 位 RGB 通道上执行，状态变化不改变整体透明度。节点、父节点和颜色的 Alpha 相乘，最后一次四舍五入到 0–255。不得对整棵子树和叶子重复乘同一层透明度。

1. 从主题默认值、祖先到当前节点依次合并。`palette(p)` 替换继承色板，`p.with(role, argb)` 返回只覆盖该角色的新色板。节点内先选基础色板，再应用局部覆盖。同级同角色最后一次显式设置生效。子树退出后恢复父色板。缓存按角色表、状态、材质和主题代次区分。
2. 按钮类底色的优先级为 `DISABLED > PRESSED > HOVERED 或 FOCUSED > NORMAL`。按下仅在本控件拥有按压时成立。选中是另外一层标记，禁用后仍能辨认选中项。键盘焦点必须可见，不仅靠色相表达。
3. 单色按钮沿用 Launcher 的常态、悬浮、禁用算法。给定通道 `c`，常态取 `round(c × 0.75)`，悬浮或焦点取 `c`，禁用取 `round(c × 0.40)`。Hwei 新增按下态取 `round(c × 0.60)`，反转明暗并把内容下移 1px，命中框保持不动。非负数取整统一用 `floor(v + 0.5)`。
4. 常态和禁用轮廓为黑，悬浮、焦点和按下轮廓为白。单色按钮的左上亮边沿用该状态底色，右下阴影逐通道两次取 `floor(c × 0.7)`，阴影强度为 50%。文字按实际底色 `299R + 587G + 114B >= 150000` 选 `#111111`，否则选 `#E5E5E5`。禁用文字为 `#757575`。显式状态配色优先于自动派生。文字阴影默认 `#181818`，可以关闭。
5. 原版容器使用独立的精确色表。凸面主色 `#C6C6C6`、轮廓 `#000000`、高光 `#FFFFFF`、暗边 `#555555`、文字 `#404040`。凹面交换高光与暗边，主体逐通道取 `floor((3 × 原主体 + 原暗边) / 4)`，保留原主体 Alpha。槽位有自己的模板和色表，避免把窗口的厚边框套到 18px 的槽里。

```java
var brass = Palette.fromRgb(0xB58A42);
var controls = row(
    button(Component.translatable("gui.done"), this::apply),
    iconButton(Icons.FILTER, Component.translatable("logicb.filter"), this::openFilter),
    progressBar().value(machine::progress)
).palette(brass).gap(4);

// 页脚沿用铜色。单独覆盖标题文字，不影响按钮和进度条。
var footer = panel(controls).surface(SurfaceStyle.INSET).palette(brass);
var title = text(machine.name()).palette(brass.with(ColorRole.TEXT, 0xFF24190C));
```

首期内置精确原版色板和一套原创机械色板。后续的皮肤取色、资源纹理取色只生成新 Palette，来源不可用时选择显式回退色板。重载后刷新相应子树，不改写共享常量。自动取色不能改变原版精确对照测试的输入。

### 配色验收

| 编号 | 输入与操作 | 期望 |
|---|---|---|
| P01 | `fromRgb(0x336699)` 依次进入常态、悬浮、焦点、按下、禁用 | 底色依次为 `#264D73`、`#336699`、`#336699`、`#1F3D5C`、`#14293D`，轮廓黑、白、白、白、黑。取内部无覆盖像素核对 |
| P02 | 同时悬浮、按下、选中，再禁用。用键盘聚焦另一按钮 | 禁用优先，无按下回调，选中标记仍在。另一按钮可见焦点。`#969696` 悬浮文字深色，`#959595` 悬浮文字浅色 |
| P03 | 原版面板切换凸面、凹面、方角、阶梯角 | 凹面中心为 `#A9A9A9`，明暗互换，轮廓不变。切角不改变调色板 |
| P04 | 同一 Palette 用在按钮、滑块、进度条和角色图标。只覆盖其中一个子树，再切换主题 | 每个控件读取相同角色，覆盖范围正确，无兄弟节点串色。原生 Button 保留原生外观 |
| P05 | `fromArgb(0x80336699)` 加父层 0.5 透明度，切换状态并重载 | 无覆盖底色的有效 Alpha 为 64。调色变化不改透明度。重载不复用旧色板图标。对照原始 ARGB 和合成结果分别记录 |

## 布局与组件

`HweiComponent` 是可实例化、单处挂载的节点。模块可以写返回组件的组合函数，也可实现自定义节点。只有按 ID 查找的共享定义需要登记。组件不能保存某一帧的 Canvas、某次网络操作的身份或已过期的页面引用。

| 生命周期 | 责任 |
|---|---|
| `mount(context)` | 绑定宿主与稳定键，申请资源和订阅。重复挂载同一实例立即报错 |
| `measure(constraints)`、`layout(bounds)` | 测量首选尺寸并放置子节点。约束含最小和最大宽高，布局不绘图、不发事件 |
| `tick`、`input`、`draw` | 在游戏时钟更新、事件中改变状态、每帧提取绘制。绘制只读 |
| `suspend`、`resume` | 弹窗覆盖时停止输入与焦点，保留局部状态和仍需展示的资源。恢复前重新核对尺寸与会话 |
| `unmount`、`dispose` | 从树和宿主移除并解绑。最终销毁仅执行一次，释放自有资源。窗口重排不会触发最终销毁 |

- `Row`、`Column`、`Stack`、`Grid`、`ScrollView`、`Anchor` 为基础布局。尺寸支持固定像素、内容适配、填满、权重和上下界。权重分配后的余数按稳定顺序分给节点，保证合计宽高准确。`SlotGrid` 是固定格距的特例。
- `Padding` 可按可用尺寸动态求值并顺序嵌套。`FramePadding` 默认在短边保留至少 95% 的内容，四边取相等整数，再应用局部边距。过小的容器将内容缩至零。`offset` 只微调当前组件，绘制和命中同步移动，不挤动邻居。
- `ScrollView` 统一处理视口和滚动偏移，布局时预留滚动条宽度。嵌套时先给最内层，滚动到边界后剩余输入才交父层。列表按稳定键保留选择和焦点，隐藏项不占空间，长列表按可见区创建节点。
- `State<T>` 与 `computed` 绑定数据。值变化只刷新依赖节点。列表、表单切换或不同语言引发尺寸变化时重排。局部更新须保留未变节点的实例和输入状态。

下面的组件由模块提供，可同时放入机器面板和 HUD。`DrawContext` 已处理局部原点、裁切和父层透明度。

```java
final class HeatMeter extends CanvasComponent {
    private final IntSupplier percent;

    HeatMeter(IntSupplier percent) {
        super(54, 5); // 首选宽高
        this.percent = percent;
    }

    @Override protected void draw(DrawContext ctx) {
        int value = Math.clamp(percent.getAsInt(), 0, 100);
        int filled = ctx.width() * value / 100;
        ctx.canvas().rect(0, 0, ctx.width(), ctx.height(), ctx.colors().shade());
        ctx.canvas().rect(0, 0, filled, ctx.height(), ctx.colors().accent());
    }
}
```

## AbstractWidget 兼容

**目标是原对象接入、单次分发、原生行为保留。** 26.1 的 `AbstractWidget` 同时实现 `LayoutElement`、`Renderable`、`GuiEventListener` 和 `NarratableEntry`。其 `extractRenderState` 与 `updateNarration` 是最终方法。适配器组合现有实例，调用公开入口，不接管内部光标、文本编辑或朗读逻辑。

### 双向适配与所有权

| 拟议入口 | 约定 |
|---|---|
| `Hwei.widget(T widget)`，`T extends AbstractWidget` | 返回 `WidgetNode<T>`。`node.widget() == widget`。调用方持有原对象，Hwei 在挂载期间负责布局与分发，卸载时解除引用，不擅自关闭外部资源 |
| `Hwei.widget(Supplier<T> factory)` | 每个新挂载实例调用一次工厂。页面返回、窗口变化与重排复用实例。需释放资源时显式登记清理回调 |
| `Hwei.asWidget(HweiComponent node)` | 返回一个原版可登记的根控件，在普通 Screen 的 `init()` 中只调用一次 `addRenderableWidget`。桥接节点内部管理子树和焦点。由宿主在最终弃用时解除挂载 |
| `Hwei.drawable(Renderable view, …)` | 被动内容只占布局与绘制，不参与焦点和点击。仅实现 `LayoutElement` 或组合容器的第三方对象需另行适配，不假定它是 `AbstractWidget` |

**一个实例只能有一个事件所有者。** 同一对象不能同时加入两个布局位置、两个存活页面或同时加入原版 Screen 子列表与 Hwei 子树。挂载时用对象身份检查可见的重复登记，错误指出节点键与页面。外部仍持有另一宿主的控件需先从原宿主移除。业务代码可通过原实例更新 `active`、`visible`、消息和 Tooltip。隐藏或首选尺寸变化时触发重排。

例如在已有原版 Screen 中加入一个模块自绘仪表，宿主可复用同一个桥接对象。每轮原版控件列表重建只登记一次。下例的 `meter` 是页面字段，在宿主最终弃用时调用桥接对象的 `close()`，不在普通重排中关闭。

```java
// Hwei.asWidget 返回实现 AutoCloseable 的 WidgetBridge，继承 AbstractWidget。
if (meter == null) meter = Hwei.asWidget(new HeatMeter(machine::heatPercent));
meter.setPosition(12, 16);
addRenderableWidget(meter);
```

### 单次分发路径

1. **登记。** Hwei 宿主向 Screen 只登记一个活动根桥。子树中的原版控件由根桥管理。不要同时调用 `addRenderableWidget(child)` 和手动提取同一 child。根桥维护焦点路径，向 Screen 暴露当前活动的朗读项。被动装饰没有输入入口。
2. **放置。** 保留原始首选宽高。可伸缩控件通过原生位置和尺寸方法更新。固定尺寸或自定义高度控件尊重其自身约束，必要时裁切或滚动。外部传入的实例不因重排重新创建。重排后滚动偏移夹到有效范围。
3. **提取。** 原生控件使用最终屏幕 GUI 坐标，进入适配器时撤销已计算进坐标的局部平移。先设置有效裁切，再调用控件 `extractRenderState(graphics, mouseX, mouseY, partialTick)`。指针在裁切外或控件被遮挡时阻止虚假悬浮。Tooltip 由当前宿主在内容裁切结束后统一显示一次。退出时恢复矩阵与裁切。
4. **指针。** 按绘制逆序定位最上方可见目标，先检查有效裁切，再调用 `isMouseOver`。路由移动、按下、双击标志、拖动、释放和两轴滚动，遵守原方法的返回值。按下成功后按 `shouldTakeFocusAfterInteraction()` 处理焦点。拖动由捕获者持续接收，移出区域后释放一次。失焦、隐藏、移除、弹窗覆盖时取消捕获，后续释放不得落到下层。控件自行触发声音和业务回调。
5. **键盘和朗读。** 维护 `ComponentPath`，尊重原版 `nextFocusPath`、Tab 顺序组与方向键导航。先让焦点控件处理按键，未消费时再做页面导航。转交 `keyPressed`、`keyReleased`、`charTyped`、`preeditUpdated`，保留输入法候选、光标、选择、剪贴板及原生快捷键。焦点自动滚入可见区。原版 `updateNarration` 只由活动路径调用。禁用控件不激活，可按原版行为显示禁用提示。
6. **边界。** 首版交互式原生节点支持平移、布局缩放后的实际尺寸和矩形裁切。旋转、斜切或任意非整数矩阵缩放的祖先必须在挂载或变换设置时拒绝该组合，指出节点位置。需要旋转时只变换独立装饰层。纯 Hwei 节点的输入使用绘制变换的逆矩阵，不可逆时不命中。

### 原版控件验收

| 编号 | 操作 | 通过标准 |
|---|---|---|
| W01 | 同页混排原版 Button、Checkbox、EditBox、Hwei 图标按钮和自定义 `AbstractWidget`，分别鼠标和键盘激活 | 原实例身份保持。每次合法激活仅一次回调和原有声音，每帧每个可见节点仅提取一次，Tooltip 无重复 |
| W02 | 在 EditBox 输入中文，组合输入、选区复制粘贴、左右移动、Tab 切换，缩放再恢复 | 已提交文本、光标和选区按原生约定保留，预编辑提交不重复，不触发底层游戏快捷键 |
| W03 | 自定义控件与滚动条重叠，点击裁切外、边界像素和部分可见行，测试双击与横向滚动 | 滚动条优先，裁切外无悬浮和点击，右下边界排除，坐标与事件参数正确 |
| W04 | 拖动原版滑块越出控件后释放，再在拖动中弹窗、失焦或移除节点 | 正常释放恰好一次，取消后无残留捕获，底层不误触 |
| W05 | 隐藏、禁用、更改宽度，Tab、Shift+Tab、方向键、Enter、空格和朗读检查 | 跳过不可用项，装饰不占焦点，焦点可见且自动滚入。朗读只来自活动页面 |
| W06 | 重复挂载、卸载再挂载、连续 resize 和返回前页 | 重复挂载失败且不破坏旧树。原实例、工厂次数、监听器和显式释放次数可核对 |
| W07 | GUI Scale 改变、嵌套滚动、偏移、旋转父层 | 支持的组合显示与命中一致。超出兼容范围时明确报错，无视觉与点击错位 |
| W08 | 普通 Screen 仅登记一次 `asWidget`，让原生兄弟和 Hwei 子树互相切换焦点 | 两个方向都能进入和离开子树，无重复绘制或事件，关闭后不残留宿主引用 |

## Navigator 导航

Navigator 把“当前显示什么”和“返回时恢复什么”分开管理。一次导航会话有一个宿主、一个基础页和一条附加页面栈。基础页不计入深度，栈中每项有唯一 `PageHandle`、内容实例、焦点键、滚动位置、生命周期和资源作用域。相同 `PageSpec` 可以打开两次，每次取得不同句柄。

### 宿主与返回规则

- **普通页面。** 从已接入的 Screen 或 Hwei Screen 打开。优先在原宿主中叠加。对允许离开并返回的普通原版 Screen，可通过一个包装 Screen 承载整条栈。首次进入和最后返回才切换原版 Screen。父页能否安全继续绘制由宿主声明，已释放的页面不可强行重绘。无适配能力的宿主在打开前返回不可用。
- **真实容器。** 只使用 `AbstractContainerScreen` 同一实例内的模态层。需要宿主显式接入绘制和事件拦截。不能适配时拒绝打开。弹窗期间不调用 `setScreen`、`onClose` 或 `removed` 模拟导航。保留原菜单 ID、槽位及同步，阻断底层点击、拖拽、快捷键和 Tooltip。已有容器拖动或携带物品的冲突操作尚未结束时先拒绝打开，避免半次操作。
- **仅展示的 HUD 与聊天卡片。** 默认没有自己的导航栈。可交互入口向当前可用宿主申请打开，不能抢夺普通游戏输入。跨连接的页面必须绑定创建它的 ClientRuntime。

```java
// link.botwmcs.hwei.client.api.navigation
public interface Navigator {
    NavigationResult push(PageSpec page);
    NavigationResult replace(PageSpec page);
    NavigationResult back();
    NavigationResult closeAll();
    Optional<PageHandle> current();
    boolean canGoBack();
}
```

所有操作在客户端线程同步受理。`page.navigator()` 绑定具体页面代次，只有当前栈顶可以操作。根入口用于宿主发起的操作，异步回调保存页面句柄并在回到客户端线程后检查 `isCurrent()`。已过期的句柄不能通过重新查询当前页面获得新权限。

| 操作 | 行为 | 例子 |
|---|---|---|
| `push` | 先构造和测量新页面，成功后暂停旧顶，清除捕获并切换焦点 | 基础页 → A → B，B 为活动页 |
| `replace` | 仅替换并最终销毁当前栈顶，保留更早历史。空栈返回 `AT_ROOT` | A → B 替换为 A → C，返回到 A |
| `back` | 弹出一层，恢复原实例、尺寸、滚动、仍有效的焦点。最后一层返回基础页 | A → B → C 连续两次返回，恢复 A |
| `closeAll` | 自顶向下销毁整条附加栈，恢复基础页。空栈返回 `AT_ROOT` | 一次关闭所有弹窗，保留背包或原页面 |
| 宿主被替换、服务端关闭容器、连接失效 | 强制清空相关栈，取消订阅与输入。不得借返回流程重开过期宿主 | 断线后旧请求完成，不弹出旧确认页 |

**导航结果。** `APPLIED` 表示结构变更已提交。`current()` 在基础页返回空，`canGoBack()` 仅在当前入口有效且至少有一项可返回时为真。`AT_ROOT`、`STALE`、`BLOCKED`、`BUSY` 表示未改变栈，分别对应无可返回项、旧页面、宿主或关闭策略阻止、导航回调重入。页面工厂或测量失败返回 `FAILED`，清理临时资源并保留旧顶。页面退出的清理异常逐项隔离，已提交的替换不回滚。生命周期回调内的嵌套导航返回 `BUSY`。事件处理触发切换后以栈版本终止旧事件传播，不能让同一次点击进入新页面。绘制中调用导航属于编程错误。

**可见与可交互。** 全页覆盖时取最近的全页为背景。A、B、C 均为弹窗时仅画基础背景、一次遮罩和 C。历史弹窗不绘制、不朗读、不收输入。Esc 先给当前输入控件，再依次处理下拉层、顶层页面、基础页。开启外部点击关闭后，主窗与页脚外的点击仅返回一层。页脚留白属于窗内。禁用 Esc 或外部关闭时仍须提供显式返回路径。服务端强制关闭不受这些开关限制。

**页面资源。** 暂停页保留表单、选区、选中项和可恢复的子树。恢复前重新布局并将焦点滚入视口，焦点项消失时选择第一个有效目标。重复打开已销毁的视图必须创建新实例。区分临时遮挡、窗口 resize、宿主真正移除，最终销毁每项资源至多一次。对于暂停期间收到的有效 Menu 快照，更新会话数据，恢复时校验版本并刷新视图。

### 弹窗完整示例

下面以模块自己的筛选设置为例。`font`、`saveLocal`、`report` 来自调用页面，`report` 处理非成功结果。`PageSpec` 的内容和页脚工厂共享同一 `PageContext`，只在创建该页面时执行。弹窗标题用于朗读，示例显式画出标题。`back()` 取消确认，`closeAll()` 仅适合本例由筛选设置独占的附加栈。

```java
var filter = Hwei.popup(Component.translatable("logicb.filter"))
    .size(216, 100)
    .theme(Themes.VANILLA)
    .content(page -> {
        var query = new EditBox(font, 152, 20, Component.translatable("logicb.query"));
        var exact = Checkbox.builder(Component.translatable("logicb.exact"), font).build();
        var review = Button.builder(Component.translatable("logicb.review"), pressed -> {
            var confirm = Hwei.popup(Component.translatable("logicb.confirm"))
                .content(child -> text(Component.literal(query.getValue())))
                .footerLeft(child -> button(Component.translatable("gui.back"),
                    () -> report(child.navigator().back())))
                .footerRight(child -> button(Component.translatable("gui.done"), () -> {
                    saveLocal(query.getValue(), exact.selected());
                    report(child.navigator().closeAll());
                }))
                .build();
            report(page.navigator().push(confirm));
        }).width(80).build();
        return column(text(Component.translatable("logicb.filter")),
            widget(query), widget(exact), widget(review)).gap(4);
    })
    .footerSurface(SurfaceStyle.INSET)
    .footerRight(page -> button(Component.translatable("gui.cancel"),
        () -> report(page.navigator().back())))
    .build();

var nav = Hwei.navigator(host);
if (nav.isPresent()) report(nav.get().push(filter));
else showUnavailable();
```

`size` 指主窗首选尺寸。页脚单独测量，同宽紧贴下方，默认各边内距 8px、控件间距 6px。左、中、右组各自保序，先避让再换行。过高时页脚独立滚动，键盘焦点自动可见。无按钮时移除页脚并单独居中主窗。内容区紧张时滚动或重新分栏，不缩放原版字形或破坏固定角。

### 导航验收

| 编号 | 操作 | 通过标准 |
|---|---|---|
| N01 | 在基础页依次 push A、B、C 三个弹窗，用绘制计数器和截图检查 | 只有基础页与 C 绘制，遮罩一次，仅 C 接收事件和朗读 |
| N02 | A 中编辑、选择、滚动，打开 B，在 B 改变窗口大小，Esc 返回 | A 为同一实例，状态保留，焦点恢复并滚入可见区。无效焦点有回退 |
| N03 | A → B，replace C，尝试由 B 的旧句柄关闭，再 back | B 释放一次，旧调用返回 STALE，C 保持打开，返回到 A |
| N04 | 嵌套下拉、输入框和弹窗，测试 Esc 开关、外部关闭开关、页脚空白 | 每次至多消费一层，未穿透到基础页。遮罩不响应窗内留白点击 |
| N05 | closeAll 两次，重复打开同一声明，在生命周期回调中再次 push | 第一次逆序释放，第二次 AT_ROOT，新页面句柄独立，重入 BUSY |
| N06 | 弹窗创建失败、旧异步结果晚到、导航按钮连续点击 | 旧顶可继续使用，临时资源清零，无过期替换或一次点击触发两次操作 |
| N07 | 真实容器中打开、返回，尝试数字键换物、Shift 点击、拖拽和关闭背包。服务端再强制关窗 | 弹窗前后容器 ID 不变，底层无误操作。强制关闭后无弹窗和旧菜单恢复 |
| N08 | 宿主被外部 Screen 替换、断线、重新配置，然后恢复同名页面 | 旧栈清空，动画与监听停止，旧句柄无效，无焦点、遮罩或鼠标捕获残留 |

## 模板和游戏内组件

| 入口或组件族 | 约定 |
|---|---|
| `popup`、`confirm`、`input`、`selection` | 共用 Navigator 与页脚规则。确认、取消、外部关闭分开回调。确认可进入等待状态，取消不提交 |
| `grid54`、`pagedGrid` | 9 列 × 6 行的可视按钮，默认步长 18、图标 16、索引 0–53。数据量超过一页时用独立翻页区。空位不响应 |
| `container`、`menuSlot`、`playerInventory` | 绑定真实 `AbstractContainerMenu` 和原生 Slot 的位置与索引，保留原版容器事务和物品 Tooltip |
| `machine`、`detail`、`tabs`、`sidebar` | 由标题、主面板、组件行、操作托盘、可选背包和侧面预览组合。空间不足时将预览收进详情页，保持控件可达 |
| `button`、`iconButton`、`splitButton`、`toggle`、`scrollInput` | 滚轮微调、Shift 快调、键盘等价操作，达到边界时不重复回调。提示首行讲用途，按 Shift 展开解释 |
| `progressArrow`、`fluidTank`、`gauge`、`indicator`、`dial` | 数据由模块提供，控件知道数值范围、单位和显示方式。未知、不可用与零值分开显示 |
| `hud`、`toast`、`loading` | 复用组件树和 Painter。普通 HUD 被动显示，编辑模式才捕获鼠标，通知可独立撤销 |

**三种物品交互单独建模。** `ItemIcon` 只展示。`GhostSlot` 只设置筛选条件，点击发出业务意图，不挪动物品。`MenuSlot` 由真实容器处理点击、拖放、Shift 转移、数字键交换、丢弃和携带物。一个槽只能有一个交互所有者。Hwei 不维护镜像背包，不为同一次原版操作再发自定义物品移动包。真实槽位的交互几何以容器坐标为准，缩窄时只移动整块容器或重排周边装饰。

```java
// 客户端。展示的 54 个格子只发送选择意图，业务 ID 不等于可视位置。
var picker = Hwei.grid54(Component.translatable("logica.runes"))
    .cells(page -> runeEntries.stream().limit(54)
        .map(rune -> itemButton(rune.icon(), rune.name(), () -> select(rune.id())))
        .toList())
    .build();

// 模块组合机器面板。输入与输出均取已绑定的原版槽。
var crusher = Hwei.machine(Component.translatable("logicb.crusher"))
    .material(Materials.BRASS)
    .content(page -> row(menuSlot(input), progressArrow().value(machine::progress),
        menuSlot(output)).gap(12))
    .controls(page -> row(
        scrollInput().range(1, 64).step(1).shiftStep(8).onChange(this::editBatch),
        iconButton(Icons.FILTER, filterTitle, this::openFilter)))
    .playerInventory(inventorySlots)
    .build();
```

### 动画、HUD 与模型

- **动画。** 组件实例持有动画，支持补间、反向、中断续播，再增加弹簧、关键帧、串并行时间线。界面过渡用单调实时时钟，游戏冷却用游戏时钟，Gallery 与场景可使用手动时钟。暂停或退出按所属时钟处理。按下默认只移动内容 1px。可关闭非必要动效。现有 Core 的 `SlideAnimate` 在聊天回归通过前保持原样。
- **HUD。** 在 Fabric HUD 图层中用命名空间 ID 和相对原版锚点定位。明确是否跟随 F1、暂停和聊天界面隐藏。工厂登记一次，连接内的 HUD 实例随连接释放。同区元素按指定顺序与 ID 稳定排列，支持边缘避让。用户位置和缩放可由后续编辑器保存。
- **3D 视口。** 先提供 `ItemView`、`BlockView`、`PlayerView`、`EntityView`。独立 `ModelView` 接受渲染器、旋转、缩放和局部相机。优先复用原版预览，定制视口验证 Fabric `PictureInPictureRendererRegistry` 的状态提取、裁切、深度与图层。缺资源显示占位，可重新加载。
- **GeckoLib。** 可选客户端适配独立声明依赖，提供骨骼、动画播放与队列控制。基础签名不包含可选库类型。缺少此适配器仍可使用原版模型、物品渲染和预览。
- **预留 Camera 与 Scene。** 视口相机仅影响自己的区域。未来世界镜头由 Core 的 `CameraHandle` 管理占用、冲突、释放与恢复。Scene 复用手动时间线驱动镜头、HUD、字幕和模型。切换世界、断线、异常终止必须恢复视角。本计划不实现世界相机接管或剧情系统。

```java
// 独立模组在 onInitializeClient 中登记。每次挂载取新的 HUD 节点。
Hwei.register("logicb", registration -> registration.registerHud(
    Identifier.fromNamespaceAndPath("logicb", "heat"),
    hud -> hud.aboveHotbar().offset(0, -8).content(new HeatMeter(hudData::heatPercent))
));
```

### 实体挂载与模型预览

`ModelDefinition` 描述模型、材质和动画资源，按资源 ID 复用。`ModelInstance` 持有每次展示自己的姿态、骨骼、播放进度和动画队列。视口与世界可以使用同一份定义，分别创建实例。

| 展示位置 | 谁提供坐标与姿态 | 实例有效期 |
|---|---|---|
| 世界中的实体 | 宿主渲染器传入当前部位变换和绘制上下文，Hwei 在该坐标系中应用模型自身的偏移、旋转和缩放 | 每个实体的每个挂载位置独立持有实例。暂停绘制与卸下分开处理，换装、实体离开或切换世界时回收 |
| GUI 预览 | `ModelView` 用局部相机、裁切和深度绘制。旋转、缩放、试穿只作用于当前预览 | 每个视口独立持有实例。页面关闭时释放，其他视口和世界实例继续运行 |

例如同一件翅膀出现在两名玩家背上和一个装备预览窗口中，三处共享素材，各有一份播放状态。业务模块根据可见状态选择收起或展开，只有动作变化时才切换动画。拖动预览不会改变世界中的姿态。关闭窗口不影响任何玩家。

宿主负责通知卸载、换装和关闭。Hwei 回收实例，按资源重载批次刷新共享模型和材质，丢弃过期的加载结果。宿主与适配器都不得跨帧保存渲染上下文。缺失资源时预览可显示占位，世界中由调用方选择原版外观或跳过该次绘制，避免重复绘制和改变玩法状态。

## LTSX 集成

**边界。** Hwei 只管理本地界面和模型表现。Core 的 `MenuDefinition<D,A>` 表示一份跨端状态与一组操作，可用于普通面板或绑定真实容器的附加控制。业务模块决定授权、数据范围和提交时机。公共定义、Codec、网络注册和服务端回调不能加载任何客户端类。聊天卡片以 [CardChatLine](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/CardChatLine.java) 适配自绘组件，保留 Chat 的行高、淡出、裁切、点击优先级与版本校验。聊天 HUD 不取得输入焦点。

### 饰品渲染分工

[步骤 6.2.7](LTSXCORE-P1.md#627-客户端模型同步与持久化) 先在没有 Hwei 的组合里交付基础穿戴显示。Hwei 的 H8 再联验高级外观与预览。两次验收使用同一个 Accessory 渲染入口。

| 所有者 | 职责 |
|---|---|
| Trinkets 与 Core Accessory | Trinkets 管理真实装备、基础同步和原生界面。Accessory 保留 `registration.accessories().registerRenderer`，按当前佩戴者、槽位、外观和可见性选择绘制对象，提供已解析的身体挂点及原版基础渲染 |
| Core 客户端适配层 | 将 `AccessoryRenderContext` 的当帧信息转换为通用模型输入。每次为同一位置选择一条绘制路径，按连接、实体实例、槽位及索引区分展示实例，替换装备或连接失效时释放旧实例 |
| Hwei | 提供通用模型、动画、材质、局部变换、界面控件与预览。公共类型不引用 Accessory 或 Trinkets，也不读取玩家背包 |
| 业务模块 | 提供饰品物品、模型和材质资源、动作选择与装备页内容。需要自定义交互时，通过 Core 发送意图，由服务端重新检查身份、物品和装备条件 |

饰品渲染器在客户端初始化时登记一次。集成组合在绘制时选用 Hwei 的模型实现，基础组合继续使用原版路径。资源重载或重新连接只更新资源和实例。发行清单已要求安装 Hwei 时，缺件按装配错误处理，不能以外观降级绕过制品核验。

### 一份定义贯穿四个阶段

下例使用 Logica 的符文应用页。`RuneState`、`RuneAction`、`runeService` 与 `RunePage` 均为示例业务类型。两个 Codec 都要限制集合长度、字符串长度和嵌套规模。`MenuLimits` 分别接收上行、下行预算，数字仅作为该示例的初始参数。

```java
// src/main，link.botwmcs.ltsxcore.api.menu 与 api.networking
static final MenuDefinition<RuneState, RuneAction> RUNES = MenuDefinition.create(
    Identifier.fromNamespaceAndPath("logica", "runes"), 1,
    RuneState.CODEC, RuneAction.CODEC,
    new MenuLimits(new NetworkLimits(512, 8), new NetworkLimits(32_768, 8)));

// LtsxModule.register，公共声明。与原有 lifecycle 工厂在同一次回调登记。
registration.menus().register(RUNES);

// ModuleLifecycle.onStart，绑定这一轮开服的处理器。
runtime.menus().register(RUNES, (ctx, intent) -> {
    var result = runeService.apply(ctx.action(), ctx.player(), intent);
    if (result.denied()) {
        ctx.reject(MenuRejection.DENIED);
        return;
    }
    ctx.update(result.authorizedSnapshot());
});

// 服务器运行期。此处从受保护的命令或交互进入，业务服务先授权再生成快照。
runeService.view(action, player).ifPresent(state -> {
    var opened = runtime.menus().open(player, RUNES, state);
    handleOpenResult(opened);
});
```

```java
// src/client。加入模块现有 onInitializeClient 的唯一 LtsxClient.register 回调。
LtsxClient.register("logica", registration -> {
    registration.hwei().registerMenu(RUNES, RunePage::create);
});

// RunePage 内，menu 是本次打开的 ClientMenu<RuneState, RuneAction>。
var result = menu.send(new RuneAction.Equip(slotIndex, runeId));
if (result == NetworkSendResult.SENT) showPending();
else showSendFailure(result);
```

`RunePage.create` 从传入的 `ClientMenu` 读取初始快照，返回 `PageSpec`，订阅后续更新与拒绝结果。客户端工厂不缓存上一次打开的句柄。`MenuOpenResult` 区分已交给连接且获得 `MenuHandle`、发送失败与业务不可用。`SENT` 只表示已交给本地连接。服务端业务回执到达后才显示成功。处理器每次只允许一个终态答复，抛错或漏答要结束等待并记录原因，不能假设已提交的操作已回滚。

### 会话和协议

复用[现有 Networking](../modules/README.md#网络通信) 的方向、版本、命名空间、限流、线程、协议摘要和统计。`register(RUNES)` 在声明期展开固定的 `NetworkMessage` 对象，双端分别复用各自进程已登记的实例。路径取 `<moduleId>:menu/<path>/<operation>`，展开后校验长度与冲突。不得在每次打开时临时注册。收发器分别在客户端初始化和逐服 `onStart` 绑定，漏绑沿用现有启动检查。

| 方向与消息 | 最少字段 | 处理 |
|---|---|---|
| S2C `open` | sessionId、revision、授权快照，可选 containerId | 服务端创建唯一会话。客户端只接收当前连接的打开请求，真实容器需匹配当前 ID。无可用宿主时回复关闭原因 |
| C2S `action` | sessionId、已见 revision、requestId、类型化操作 | 服务端从 `NetworkContext` 取真实玩家、连接与 `ActionContext`。验证会话、版本、参数、目标与幂等条件，最终执行者在提交前复核权限 |
| S2C `update` | sessionId、revision、可选 requestId、完整快照 | 支持主动刷新和操作确认。按版本更新状态，按请求 ID 独立结束等待，旧数据不得覆盖新状态 |
| S2C `reject` | sessionId、requestId、拒绝类别 | 失权时清除受限数据并关闭。版本冲突在重新授权后刷新，错误消息不得带未授权快照 |
| C2S `refresh` | sessionId、已知 revision | 超时或有疑问时重新授权取数，先对账再允许后续写操作 |
| 双向 `close` | sessionId、原因 | 关闭幂等，释放对应页面和任务，收到关闭不回传循环。底层真实物品容器仍用原版协议关闭 |

首版使用全量快照，同会话同一时间最多一项写操作在途。每连接、每 Menu 定义只保留一个当前会话，新开使旧会话失效。服务端会话绑定本服、本模块、真实连接、玩家实例、业务目标和需要时的容器 ID。`revision` 表示状态版本，`requestId` 仅在该会话去重，握手不授予操作权限。重复请求不能重做副作用，跨会话的持久提交由业务服务提供业务幂等键。只在同步回调内原样传递 `ctx.action()`。

断线、重配置、换玩家实体、目标消失、超时回收和停服均使旧句柄失效。发送失败可立即解除本地等待。已发送后超时显示“结果待确认”，不得自动重发写入。失联时清除受限视图。异步结果在所属游戏线程重新核对会话与目标版本。服务端限制每条数据、每连接频率、并存会话和去重记录，保留按模块和操作分类的统计，不记录玩家输入或原始载荷。

## 分阶段开发

本计划独立于 [LTSX Core P1](LTSXCORE-P1.md)，不改变其现有范围与验收记录。按表中顺序交付。每阶段回归之前已通过的用例，依赖尚未实现的组合场景留到表中指定阶段。**H4 为第一个可演示版本，H7 为 LTSX 联机可用版本。** H8 验证通用模型和饰品联动，社区发布按[工程与发行选择](#工程与发行选择)另行评估。

| 阶段 | 实现与演示 | 本阶段出口 |
|---|---|---|
| H0 工程与基线 | 独立客户端工程、最小消费模组、两端装配试验、原版素材取样工具与空 Gallery | B01 的独立加载、B02 和 B03 的构建与装配。记录锁定版本和原版参考数据，确认客户端依赖表达方案 |
| H1 Canvas | 26.1 提取后端、像素、图形、文字物品、裁切、色块合并、PixelPattern 和 NineSlice | X01–X02。空白外框逐像素一致，小尺寸无越界 |
| H2 视觉基础 | Palette、凸凹面、按钮绘制器、代码图标、资源缓存与重载。Gallery 展示相同结构的原版和机械面板 | P01–P05、X03–X05。先用手动状态样例。复核 B03 重复与晚登记，H3 再用真实控件复查 |
| H3 组件与输入 | 组件树、布局、滚动、状态绑定、原版双向适配和自绘组件 | W01–W08、P01–P05。原版输入框和自绘行在同一页正常工作 |
| H4 首个完整弹窗 | Navigator、Popup、页脚、嵌套确认、普通宿主和 Gallery 交互预览 | N01–N06、N08 的本地宿主部分、T01、X06 与 B01 的弹窗部分。可用前文示例重现 |
| H5 游戏内模板 | Grid54、分页、筛选、真实容器适配、机械模板和图标控件 | T02–T04、N07、X06 其余部分。用隔离测试容器验证物品守恒 |
| H6 HUD 与动画 | HUD 层、Toast、动画时钟、时间线、Chat 卡片客户端适配 | T05、B01 全部、X07 的动画部分。断开后无残留显示或输入 |
| H7 联网 Menu | 声明展开、会话、回执、权限、管理统计，隔离模块演示符文选择与确认 | M01–M06、N08 全部、B01–B03。两个真实客户端与专服联验 |
| H8 模型与集成验证 | 共享模型与材质、实体挂载、独立视口、可选 GeckoLib 适配、资源销毁、Inspector、文档与独立样例 | B01 模型部分、T06–T07、X07 全部、全矩阵回归。用同一 Hwei JAR 分别验证独立客户端和 LTSX 集成组合 |

Gallery 从 H0 起逐步加入窗口、图标、状态矩阵和交互页面。Inspector 可显示节点键、布局框、有效裁切、悬浮目标、焦点路径、导航栈、绘制指令数、纹理占用和重排次数。Gallery、测试资源和故障注入放在隔离测试工程或独立开发源码集，不进入正式发行物。

## 像素级验收

**验收对象要先界定。** 原版精确模式对规定区域要求逐像素一致。机械样式及模块自有图案与人工确认的首版基准比对。真实文字、带光效物品、3D 模型和时间相关画面单列场景，不能用整屏相似度掩盖边框上的单个像素错误。

### 原版参考与现有证据

取固定版本客户端 JAR 中的 `assets/minecraft/textures/gui/container/generic_54.png`，使用左上角 176×222 有效区域。外框区域为 `x < 4`、`x >= 172`、`y < 4`、`y >= 218` 四者的并集。总数为 `176 × 222 − 168 × 214 = 3,120`。内部原有槽位和背包内容不属于空面板的对照区域。

编写方案时，已将本文中的 Launcher `c53130a` 阶梯角模板与原版 Palette 展开，与本地 26.1 原图外框对照，**3,120 个像素中差异为 0**。另将模板按 X01 的四种尺寸展开，与下文的独立采样公式逐像素核对，四组空面板数据差异均为 0。这两项只验证参考数据。Hwei 尚未实现，实际 Painter、GPU 和联机用例都待执行。

### 两条独立检查路径

**CPU 数据对照。** 测试从游戏资源读取原始 ARGB，记录 JAR 版本与资源摘要。使用独立的参考采样器，禁止让被测 Painter 同时生成期望图。对目标宽高 W、H 均不小于 8 的任意空面板，取源坐标如下。

```text
sx = x < 4 ? x : x >= W - 4 ? 176 - (W - x) : 88
sy = y < 4 ? y : y >= H - 4 ? 222 - (H - y) : 10
expected[x, y] = source[sx, sy]
```

将实际 Canvas 的矩形写入内存像素缓冲，同时统计每个像素的写入次数。检查位置、尺寸、颜色与透明度。面板透明区按没有覆盖处理，Alpha 为零时两边统一成透明黑。原始图标导入导出另做无损 ARGB 对照，保留全透明像素中的 RGB。多层叠加组件仅在规定为互斥的切片内检查重复覆盖。

**GPU 同帧对照。** 在隔离客户端同一帧中，将参考资源和 Hwei 结果放在相同背景的两个等尺寸区域。参考侧直接从原图按上述规则取样，禁止用 Hwei 的九宫格实现画两侧。用固定字体、语言、资源包、手动时钟和固定指针，排除光标闪烁、随机效果与调试文字。原生外框和图标分别在深浅两种实色底上比较，半透明误差不能被单一背景遮住。

1. 记录帧缓冲尺寸、GUI 尺寸、实际 GUI Scale、平台像素比、裁切边界与变换。依据实际变换计算两块区域的物理像素边界，统一取整。不得用向上取整后的 GUI 宽度反推缩放，也不能重复乘系统像素比。
2. 选相同像素相位、同尺寸的两个区域。按帧缓冲原始像素裁切，禁止二次缩放、模糊或有损压缩。默认帧缓冲按可见 RGB 比较，含 Alpha 的受控离屏目标另核 RGBA。
3. 逐通道比较，统计差异像素数、最大通道偏差、首个差异坐标和差异包围盒。精确项目要求尺寸相同、差异像素数和最大偏差均为 0。无截图、区域为空、裁切越界或参考缺失均不能记为通过。
4. 保存同帧原图、两侧裁切、差异图和机器可读报告。先人为改动一个角上的单像素，确认工具能报出差异坐标。任何基准变更都要保留旧基准、差异和原因，不在失败后自动接受新图。

### 固定矩阵

执行 GUI Scale 1、2、3、4 和自动模式，使用足够大的窗口以达到目标比例。至少包含一次奇数帧缓冲尺寸和一次 HiDPI 实机。记录实际生效比例，不能把平台钳制后的同一值重复计数。每组先用默认资源包，再用受控替换包验证原生资源路径。代码面板的固定色板不应受无关替换影响。

| 编号 | 输入与环境 | 检查与通过条件 |
|---|---|---|
| X01 | CPU 原版阶梯角，176×222、320×180、83×47、8×8 | 原尺寸外圈全部 3,120 像素一致。所有空面板按独立映射检查全图，差异 0 |
| X02 | CPU 宽高分别遍历 1–16，另测零尺寸和负尺寸。覆盖方角、阶梯角、凸面、凹面及半透明色板 | 切片不越界、不重复写入、无负面积。零尺寸无提交，负尺寸明确拒绝 |
| X03 | GPU 原版面板、18×18 槽、相邻 9×6 槽。按钮按其指定样式的独立参考图 | 固定区域差异 0。无裂缝、双重暗边或一像素偏移。Launcher RGB 按钮与自身规则比对，不与原版纹理按钮混用基准 |
| X04 | 代码图标与缓存纹理，同帧比较原尺寸、7×7 → 32×32、非方形 5×7 目标、半透明图标，执行资源重载 | 两条路径差异 0，重载前后相同输入差异 0，替换包只改变指定原生资源 |
| X05 | P01–P05 的状态样张，另测材质边角、凹槽和调色图标 | CPU 按数值表检查，GPU 按状态基准逐像素检查，未被覆盖的颜色角色不漂移 |
| X06 | 弹窗宽窄切换、页脚换行、滚动、嵌套遮罩、54 格面板及真实容器 | 静态区域差异 0。裁切外固定背景无变化，逐一点击边界内外像素，命中结果与可见范围相符 |
| X07 | 手动时钟固定起点、中点、终点和反向时刻。独立预览两份模型 | UI 锚点、进度终点和视口边界准确，固定 2D 区域差异 0。3D 单列检查视口外零写入、动画互不干扰和资源释放，不承诺跨 GPU 的模型像素完全相同 |

参考 [Launcher CPU 外框检查](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/src/launchTest/java/link/botwmcs/launcher/client/fizzy/util/FizzyGuiPainterTest.java)、[GPU 同帧对照](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/scripts/check-popup-captures.py)和[图标重载对照](https://github.com/BotW-Minecraft-Server/launcher/blob/c53130a/scripts/check-icon-captures.py)。测试现场从本机锁定版本提取原版参考资源，不把原版整张纹理作为 Hwei 内置素材发布。

## 交付与证据

### 工程和功能验收

| 编号 | 操作 | 通过标准 |
|---|---|---|
| B01 | 独立 Fabric 客户端只装平台依赖、Hwei 和最小消费模组 | H0 可独立加载并调用公开入口，H4 可打开弹窗，H6 可显示 HUD，H8 可在本地视口和测试实体上绘制同一模型。无 Core、Trinkets、Launcher、Fizzy、Create、GeckoLib 依赖，消费方没有导入内部实现 |
| B02 | 装配零业务模块的 LTSX 客户端和专服，核对两端文件、共同标识、握手与重启 | 专服不安装 Hwei，不加载客户端渲染类，无缺失类错误。客户端需要的制品完整，握手成功，两轮开服无旧会话 |
| B03 | 故意缺客户端前置、改版本、引入循环或重复类，把 Widget 放入公共签名，重复或晚登记 | 分别在构建、装配或初始化期拒绝并定位责任方。不会靠开发类路径掩盖缺件 |
| T01 | 用完整弹窗示例，混用原生和自绘节点。测试无页脚、分组溢出、中英文长文案、窗口缩小再恢复 | 主体可达，组内顺序稳定，按钮恢复首选宽度，无多余底板。通过 W01–W08 和 N01–N06 |
| T02 | 同页展示物品、筛选槽和分页按钮，点击第 0、53 格、空位与换页前的旧位置 | 只产生当前有效的选择意图，保持物品总量和实例数据，旧位置不操作旧数据 |
| T03 | 真实容器左右键、拖放、Shift、双击收集、数字键、携带物关闭、背包满和断线重开 | 结果与原版对照一致，服务端物品及其数据守恒，无重复发包、复制、吞物或幽灵物品 |
| T04 | 机器面板调整数值、Shift 快调、设置过滤、键盘等价操作，测试空、满、未知和禁用状态 | 变化一次只回调一次，范围端点不越界，Tooltip 与状态相符。替换主题无需修改业务 |
| T05 | HUD 与原版快捷栏、F1、聊天卡片同场，暂停、缩放、重载，再断线重连 | 绘制顺序稳定，被动 HUD 不抢输入。聊天补全优先，旧按钮不触发。时钟符合选定策略，旧实例清零 |
| T06 | 预览相同模型的两个独立动画，拖动、缩放、关闭、反复打开和重载。再移除可选适配器 | 共享资源不串动画，世界相机不变。缺适配器可降级。最终关闭后私有纹理、监听和任务回到基线 |
| T07 | 两名玩家佩戴同款饰品并打开预览。切换动作、隐藏外观、替换装备、关闭页面、重载资源、跨维度和重连。对照无 Hwei 的基础组合 | 挂点跟随姿态，同一视角下基础与高级渲染不会重复显示同一件饰品。三处动画互不干扰，资源故障不改变装备和属性，旧实例释放。基础组合仍通过 [TR5](LTSXCORE-P1.md#accessory-专项验收) |
| M01 | 两个模块声明同名不同命名空间 Menu，另测重复键、漏绑、错向、版本不一致 | 合法通道归属及指标分开，非法组合按 Networking 规则拒绝 |
| M02 | 两名玩家同时打开同一业务页，分别提交操作，尝试串用会话或伪造玩家字段 | 只改变真实连接被授权的目标。对方收不到受限数据或回执 |
| M03 | 连点、重放同一 requestId、提交旧 revision、乱序返回，关闭后重开 | 一次有效提交，旧状态不覆盖新状态，旧页消息不结束新页等待 |
| M04 | 打开后撤权、换实体、移除目标、关闭底层容器、重新配置或停服 | 服务端拒绝失效操作，客户端清理受限数据和栈，旧引用不能操作新会话 |
| M05 | 模拟超长、限流、断线、发送失败、处理异常及已提交但回执丢失 | 区分未发送和结果未知，停止无限等待，不自动重做写入。恢复后可按授权快照对账 |
| M06 | 从授权入口打开符文页，确认后切换 HUD、Chat 与页面，查询网络指标 | 同一业务来源和修订一致，统计归实际模块，不以按钮状态代替权限，不记录载荷内容 |

### 每轮交付

- [ ] 附代码修订、消费方修订、MC/Loader/Fabric API/JDK 版本、依赖与资源摘要、操作系统、显卡与驱动。对每个用例标明通过、失败、阻塞或未测，关联输入、期望、实测和证据。
- [ ] 分开记录构建与分端检查、无窗口单测、真实客户端、专服双客户端联机、独立加载和 LTSX 发行回归。记录实际命令与隔离目录。使用现有 `./gradlew check`、`./gradlew build` 的结果时注明是否已覆盖 Hwei 新任务。
- [ ] 建议将像素证据保存到 `build/reports/hwei/<版本>/<用例>/<环境>/`。包含 `reference.png`、`actual.png`、`diff.png`、`frame.png` 和 `result.json`。报告含用例、坐标、有效比例、资源包、预期与实际尺寸、比较像素数、差异数、最大通道差和首个差异。无窗口用例注明无实机帧。
- [ ] 在 Gallery 记录面板、满格列表与双模型场景的重排次数、帧耗时分布、绘制提交和资源水位。在同一设备与输入下对照，解释退化。空闲静态页面不能持续全树重排，反复开关页面后私有资源不得单调增长。
- [ ] 发布前重编译独立消费样例和隔离业务模块，更新公共 Javadoc、依赖说明、示例和模板。核对内置素材来源与版本范围，清除开发入口及测试资产。正式组合保留零业务模块能力。

本方案只规划后续交付。开发从 H0 的独立装配和 H1 的像素基线开始，首轮评审用 H4 的混合控件弹窗验证开发体验。
