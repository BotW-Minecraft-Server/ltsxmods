# LTSX 聊天界面演示

独立 Fabric 客户端工程，使用 Minecraft Java 版 26.1、Java 25、Fabric Loader 0.19.5 和 Fabric API 0.145.1+26.1。所有世界、选项和截图都放在本目录的 `run/`。首次运行会创建名为 `LTSX-Chat-Lab` 的创造模式单人世界，进入后会自动打开聊天。初次生成区块需要稍等片刻。

使用游戏默认窗口尺寸和自动 GUI 缩放。macOS 会根据显示器提供对应分辨率的渲染缓冲区。

本机可双击 `启动演示.command` 或在本目录执行 `./gradlew --offline runClient`。换机器且没有本地依赖缓存时，先用 `./gradlew runClient`。再次启动前请先关闭这个工程的游戏窗口。

## 体验路径

1. 按 T 打开聊天，直接输入文字并按回车。单人服务器会将消息发回客户端，关闭聊天后可以在左下角 HUD 看到自己的消息。
2. 输入 `/ltsx assistant requests` 并按回车，查看两张请求卡片。按 T 打开聊天处理请求，按 Esc 返回 HUD 查看处理结果。
3. 输入 `/ltsx assistant alerts`，查看系统状态、系统告警和玩家求救。在「系统」可单独查看前两条，在「群组」可查看队友的求救。「私人」只显示两种请求，「聊天」汇总全部消息。频道只影响展示，发送普通消息仍沿用原版目标。
4. 输入 `/lts`，按 Tab 补全成 `/ltsx`，再输入一个空格进入管理器。单独的 `/ltsx` 以及 `/ltsxabcdefg` 保持常规聊天。原版候选框可以覆盖聊天内容和按钮，按原版规则使用方向键、Tab 或鼠标。
5. 管理器中点「全部显示」可查看命令入口。点击快捷按钮只填入命令，按回车才会执行。点「系统性能」或输入 `/ltsx core metrics` 可以查看柱状图及帧率、堆内存、单人服务器每刻耗时。切换「局部显示」恢复可滚动的聊天区域。点「返回」回到管理器，清空输入回到常规聊天。

## 显示与交互

常规聊天没有顶栏。聊天区采用原版设置中的聚焦高度。进入管理器后，顶栏、聊天区和内容面板共享同一高度，顶边和底栏位置保持不变。默认高度为 180 个 GUI 像素，其中管理器顶栏占 17 个。底栏、顶栏和聊天区使用相同的原版文字背景透明度。输入框和命令建议由原版负责。

聊天区下沿始终距屏幕底边 40 个 GUI 像素，与原版 HUD 对齐。底栏从这个位置向下绘制，按钮和点击区域一起上移了 8 个 GUI 像素，输入框保持原位。打开聊天时，新增的历史记录只会在上方出现。普通文本、常亮高亮和突闪提醒共用同一个行高，默认均为 9 个 GUI 像素，改动原版行间距时一起调整。卡片保留各自的多行高度。

滚轮和触控板可平滑滚动，按住 Shift 可以细调。拖动右侧滑块可以直接定位。切换频道时分别保留阅读位置。底栏从左到右依次为雾蓝、鼠尾草绿、浅沙色、淡紫四个等宽按钮。

HUD 的按钮只显示外观。消息在 HUD 上显示 200 游戏刻，正常速度下约 10 秒，最后一秒淡出。空间不足时，较旧的卡片会整张移出。按 T 仍可查看、操作卡片和回看结果。

## 请求卡片

两张卡片都使用 [RequestCard](src/client/java/link/botwmcs/ltsxcore/client/chat/RequestCard.java) 绘制，随消息滚动，始终保留各自的九宫格底图，不参与高亮。处理后在原位显示结果，不能重复操作。传送和交易都只演示本地交互，不会移动玩家、物品或余额。

| 请求 | 原版九宫格精灵 | 内容与操作 |
| --- | --- | --- |
| 传送 | `minecraft:popup/background` | Hwei 向您发起传送请求，确认或拒绝 |
| 交易 | `minecraft:advancements/box_obtained`（sample5） | Hwei 向您请求交易，第二行显示 `Hwei -> 当前玩家名 [500$]`，接受或拒绝 |

[VanillaPanel](src/client/java/link/botwmcs/ltsxcore/client/chat/VanillaPanel.java) 直接使用游戏贴图及其九宫格元数据。项目不打包游戏贴图。

## 分级提醒

| 内容 | 频道 | 默认效果 |
| --- | --- | --- |
| 核心状态、北站信号设备上线 | 系统 | 青色 `&3` 常亮 |
| 北站备用电源剩余 10% | 系统 | 黄色 `&e`，闪白一次 |
| Kai 在北站矿井求救 | 群组 | 深红色 `&4`，闪白三次 |

`/ltsx core status` 显示当前聊天组件的加载状态。北站消息和 Kai 的求救是演示样例，普通聊天文字不会自动触发告警。

用 `/ltsx assistant flashes` 查看设置。后接两个数字，分别控制系统告警和玩家求救的突闪次数。设为 0 保留高亮底色，关闭突闪。`/ltsx assistant flashes 1 3` 恢复默认。执行 `/ltsx assistant alerts` 测试下一组提醒。设置保存在当前实例的 `run/config/ltsx-chat-demo.properties` 中。

## 实现范围

- [LtsxChatScreen](src/client/java/link/botwmcs/ltsxcore/client/chat/LtsxChatScreen.java) 分配可选的顶栏、聊天视口、内容面板、底栏和输入区域。原版负责输入、历史、草稿和命令建议。候选框尺寸不参与布局。
- [LtsxChatComponent](src/client/java/link/botwmcs/ltsxcore/client/chat/LtsxChatComponent.java) 是 Gui 持有的唯一聊天组件。它继承原版类型以兼容游戏调用，接收记录、换行、滚动、点击和渲染由它管理，原版接收列表没有第二份消息。聊天频道聚合全部消息，系统频道包含系统消息，群组和私人使用演示元数据。频道只过滤展示，不改变普通消息发送目标。
- [Tui](src/client/java/link/botwmcs/ltsxcore/client/chat/Tui.java) 使用原版文本和字体测量，以矩形绘制文字底色。普通聊天在绘制时移除文字颜色，保留原消息的悬停和点击行为。打开的聊天界面和 HUD 共享消息布局与绘制逻辑。HUD 使用每条消息的淡出透明度，禁用悬停和点击。示例请求使用本地按钮回调。
- [Badge](src/client/java/link/botwmcs/ltsxcore/client/chat/Badge.java) 依照 [BadgeComponentElement](https://github.com/BotW-Minecraft-Server/ltsxmods/blob/main/ltsxassistant-1.21.1/src/main/java/link/botwmcs/ltsxassistant/client/elements/BadgeComponentElement.java) 绘制四角留空的单像素边框、内填充和居中文字。它使用原版 Font、Component 和 GuiGraphicsExtractor，按钮使用自定义低饱和配色，确认和拒绝的底色分别为 `#9BC3A8` 和 `#D69B99`。提醒底色仍取自 ChatFormatting。无需 Fizzy。
- [ChatScroll](src/client/java/link/botwmcs/ltsxcore/client/chat/ChatScroll.java) 按频道记录滚动目标与当前位置，以 205 毫秒的三次缓出曲线滚动，保留触控板的小数位移。背景一次铺满视口，灰色滑块贴齐视口最右侧，宽 2 个 GUI 像素，包含 1 像素亮边。文字与按钮共用裁切和偏移。收到新消息时按实际换行高度补偿正在阅读的位置。
- [Highlight](src/client/java/link/botwmcs/ltsxcore/client/chat/Highlight.java) 可对每条消息指定颜色和次数。每次突闪先保持 55 毫秒纯白，之后白色覆盖层随时间指数衰减，185 毫秒后完全消失。相邻两次起闪间隔 450 毫秒。背景、文字和阴影一起显现。滚动、重排或切换频道均不会重置计时。
- [MetricsPanel](src/client/java/link/botwmcs/ltsxcore/client/chat/MetricsPanel.java) 是一个固定内容面板示例。正式接入 core 时需要确定模块注册接口、服务端频道标记、请求 ID 和权限校验。本项目没有生产权限、跨服通信或完整的第三方模组兼容性测试。

## 复验

执行 `./gradlew --offline build runClient -Pcapture`。进入演示世界后请等待约 65 秒。检查流程会调用实际界面的按键和鼠标处理函数并由 Minecraft 保存截图。自动发送两条中文消息和演示命令之前，检查程序会确认当前是未对局域网开放的本机单人世界。搜索 `run/logs/latest.log` 中的 `LTSX-Checks` 可查看结果，图片保存在 `run/screenshots/`。普通启动不会运行测试。若需测试通过后自动退出本次实例，可在上述命令前加 `LTSX_DEMO_EXIT_AFTER_CHECKS=1`。执行 `./gradlew --offline build` 可单独构建演示模组。

不要把演示模组装入常用游戏配置。它会直接替换聊天组件。Gradle 的 runClient 才会自动进入演示世界和加载样例。

[本次游戏内检查记录](evidence/checks.log) 保存了 81 步实测结果。测试时会临时切换聊天高度和文字背景透明度，结束后恢复原值。默认测试使用演示工程自带的聊天设置和原版资源包。可依次查看[消息回传](evidence/12-hud-chat.png)、[HUD 收到请求](evidence/13-hud-requests.png)、[再次发言](evidence/14-hud-reply.png)、[打开聊天](evidence/15-reopened.png)、[HUD 已确认](evidence/16-hud-answered.png)和[淡出后](evidence/17-hud-expired.png)。

切换输入状态时可依次查看 [HUD](evidence/18-hud-alerts.png)、[正在输入](evidence/23-typing.png)和[关闭输入框](evidence/24-hud-again.png)。检查程序会逐像素比对这三个画面中同一条普通消息的白色字形和下方三条 9 像素高亮，并核对交易卡片的边界。

可对照[常规聊天](evidence/01-chat.png)、[管理器](evidence/22-manager.png)、[原版补全](evidence/04-commands.png)、[HUD 提醒](evidence/18-hud-alerts.png)、[系统频道](evidence/19-system.png)和[群组求救](evidence/20-distress.png)。

其余截图包括[第一闪](evidence/00a-white.png)、[文字与阴影显现](evidence/00b-fade.png)、[第二闪](evidence/00c-second.png)、[第三闪](evidence/00d-third.png)、[最终底色](evidence/01-chat.png)、[滚动过程](evidence/07-scroll.png)和[半行按钮](evidence/08-partial.png)。[确认后的面板](evidence/09-confirmed.png)、[滚动时的半张面板](evidence/10-clipped-panel.png)和[拒绝后的面板](evidence/11-declined.png)分别展示了原位更新和裁切。检查还验证了不同突闪次数、滚动时的新消息补偿、轨迹反向、原版补全优先级及隐藏聊天时的行为。
