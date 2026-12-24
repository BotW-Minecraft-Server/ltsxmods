# LTSX NEXT 业务模块

设计或修改对外接口时，遵循[公共 API 设计规范](../docs/LTSX-API-DESIGN.md)，用[变更与验收清单](../docs/LTSX-API-DESIGN.md#变更与验收清单)核对提供方与调用方。

**从步骤 5 升级时请重新编译所有使用方。** 权限、聊天和客户端注册已调整，旧静态入口已移除。参阅[入口迁移对照](../docs/LTSXCORE-P1.md#入口迁移对照)和[客户端接入](#客户端接入)。

## 创建模块

核心允许零业务模块启动。以下以 `logica` 为例，需要开发该模块时再在根目录分别执行两条命令。

```sh
./gradlew createModule -Pmodule=logica -PmoduleName="Logica"
./gradlew :modules:logica:build
```

生成器使用 [templates/module](../templates/module/) 中以 `.template` 结尾的文件。生成的代码归新模块所有，后续修改模板不会覆盖已有模块。可选的显示名称支持中文和空格。

模块的 Java 包名统一为 `link.botwmcs.<modId>`。上例生成在 `modules/logica/`，Fabric 模组 ID 为 `logica`，公共代码使用 `link.botwmcs.logica`，客户端入口使用 `link.botwmcs.logica.client`。

| 文件或目录 | 职责 |
|---|---|
| `build.gradle.kts` | 根工程统一应用 Loom、Java 25、Fabric API 和核心工程依赖。其他业务依赖写在此处 |
| `src/main/java/link/botwmcs/logica/LogicaMod.java` | Fabric `main` 入口。按游戏要求注册方块、物品和其他公共内容 |
| `src/main/java/link/botwmcs/logica/LogicaModule.java` | 唯一的 `ltsx:module` 公共入口。通过 `registration.lifecycle(LogicaRuntime::new)` 声明工厂 |
| `src/main/java/link/botwmcs/logica/LogicaRuntime.java` | 每次开服创建的运行对象，持有本服业务状态 |
| `src/client/java/link/botwmcs/logica/client/LogicaClient.java` | Fabric `client` 入口。渲染和界面留在本源码集 |
| `src/main/resources/fabric.mod.json` | 定义入口、模组身份和运行前置。版本由根工程处理资源时填入 |

## 客户端接入

客户端模块保留 Fabric 的 `client` 入口。生成的模板已经在 `onInitializeClient()` 中调用 [LtsxClient.register](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/module/LtsxClient.java)。每个模组只调用一次。将以下各节需要的登记语句放进**同一个回调**，也可把登记对象同步传给辅助方法。

```java
import link.botwmcs.ltsxcore.client.api.module.LtsxClient;

@Override
public void onInitializeClient() {
    LtsxClient.register(LogicaMod.MOD_ID, registration -> {
        registration.chat().registerCard(Cards.TASK, ProgressCard::new);
        registration.chat().registerSuggestion(LogicaSuggestions.COMMANDS);
        registration.networking().receive(Messages.REPLY, (runtime, requestId) -> {
            // 使用本次接收所属的连接。先核对请求和界面，再更新显示。
            runtime.chat().addMessage(Component.literal("已收到应答 " + requestId));
        });
    });
}
```

上例组合了后文的消息、卡片和补全定义。旧版客户端入口已移除，升级时请按[迁移对照](../docs/LTSXCORE-P1.md#入口迁移对照)修改调用并重新编译。按需引入这些类型和 `net.minecraft.network.chat.Component`。仅在 `src/client` 引用客户端 API。

| 入口 | 何时使用 |
|---|---|
| [ClientRegistration](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/module/ClientRegistration.java) | 仅本模块初始化回调内可写。子入口也不能保存。卡片与通道的命名空间必须匹配模组 ID。客户端启动完成后冻结 |
| [ClientRuntime](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/module/ClientRuntime.java) | 客户端线程用 `LtsxClient.current()` 取得当前 Play 会话，无连接时为空。S2C 处理器直接收到此次分发的上下文 |
| `runtime.chat()`、`runtime.networking()` | 本次连接的本地消息和网络收发。断线或重新配置使 `isCurrent()` 返回假，旧通道发送返回 `DISCONNECTED`，旧聊天入口抛出 `IllegalStateException` |
| `LtsxClient.chat()` | GUI 就绪时可在未联网状态使用。游戏中与当前会话共享历史。GUI 不可用、跨会话或非客户端线程使用会抛出 `IllegalStateException` |

渲染器、补全、监听和接收器只登记一次，重连时无需再次登记。延迟回调先核对原 `runtime.isCurrent()`，不要重新查找新连接来完成旧请求。注册用的模组 ID 与本地消息归属只供客户端校验和展示。

## 网络通信

在 [公共侧](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/networking/) 声明 Play 消息。以下给 Logica 增加一对请求和应答，回传整数用于识别本次请求。Configuration 阶段由核心核对发行与必要协议，业务模块无需自己握手。

```java
package link.botwmcs.logica;

import link.botwmcs.ltsxcore.api.networking.*;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import static link.botwmcs.ltsxcore.api.networking.NetworkMessage.Direction.*;

public final class Messages {
    public static final NetworkMessage<Integer> REQUEST = new NetworkMessage<>(
            Identifier.fromNamespaceAndPath("logica", "request"), C2S, 1,
            new NetworkLimits(4, 8), ByteBufCodecs.INT);
    public static final NetworkMessage<Integer> REPLY = new NetworkMessage<>(
            Identifier.fromNamespaceAndPath("logica", "reply"), S2C, 1,
            new NetworkLimits(4, 8), ByteBufCodecs.INT);
}
```

在 `LogicaModule.register(registration)` 里声明一次，命名空间必须和入口所属模组一致。每条消息按方向和 ID 唯一。两端使用相同定义，运行时复用原声明对象。修改编码、解释或字段顺序时增加消息版本号。摘要覆盖方向、ID、版本与限额，无法自动识别 codec 内部实现变更。

```java
registration.networking().register(Messages.REQUEST);
registration.networking().register(Messages.REPLY);
registration.lifecycle(LogicaRuntime::new);
```

在本服 `LogicaRuntime.onStart(server, runtime)` 里为每个 C2S 消息绑定一个接收器。服务器按实际连接认人。受保护操作应提前登记权限节点，在提交前用 `runtime.permissions().check(context.action(), node)` 复核。同步转调传递原始 `action()`。不要保存发起者、玩家或缓冲区供异步使用。

```java
var network = runtime.networking();
network.receive(Messages.REQUEST, (context, requestId) -> {
    var result = network.send(context.player(), Messages.REPLY, requestId);
    // SENT 仅表示已交给本地连接。失败时按业务规则决定如何处理。
});
```

在[客户端注册回调](#客户端接入)中通过 [ClientNetworkRegistration](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/networking/ClientNetworkRegistration.java) 为每个 S2C 声明绑定一个处理器。必须复用公共侧声明的消息对象。重复、错向或未声明的绑定会被拒绝，必要接收器遗漏会阻止客户端启动。

```java
registration.networking().receive(Messages.REPLY, (runtime, requestId) -> {
    // 在客户端线程核对当前界面、会话和请求 ID 后更新显示。
});
```

玩家点击时在客户端线程执行 `LtsxClient.current().ifPresent(runtime -> runtime.networking().send(Messages.REQUEST, 7))`。需要反馈时检查发送结果，单独处理未连接的情况。服务端也可使用 `NetworkTarget.selected(players)`、`all(server)`、`level(level)`、`around(level, center, radius)`、`tracking(entity)` 或 `tracking(level, chunkPos)`。在服务器线程选取并立即投递，批量发送返回每个玩家 UUID 对应的结果。

| 约束 | 行为 |
|---|---|
| 发送 | 仅在运行期、所属线程使用已声明方向。客户端可能返回 `SENT`、`DISCONNECTED`、`UNSUPPORTED` 或 `INVALID_CONTENT`。服务端还可能返回 `NOT_RUNNING` 或 `RATE_LIMITED`。方向错误、越权或错误线程属于编程错误 |
| 编解码 | `NetworkLimits(maxBytes, perWindow)` 限制编码字节与每连接每 20 服务器 tick 的尝试数。C2S 最多 32,767 B，S2C 最多 1 MiB。集合、字符串和嵌套内容还要自行限制。解码必须消费完全部字节 |
| 预算 | 每连接每 20 tick 上行 1 MiB、下行 8 MiB，单通道最多 4,096 次。Netty 待交付上限为 1,024 条、8 MiB。非法超长帧或待交付超额可中断连接 |
| 统计 | 查看 `METRICS` 中本模块的 `network.play.c2s.logica:request.messages` 等。直接调用 Fabric 的原生包不自动计入。详情见 [P1 网络专项验收](../docs/LTSXCORE-P1.md#networking-专项验收) |

## 服务端聊天投递

模块在 `src/main` 通过 [ModuleChat](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/chat/ModuleChat.java) 向一名在线玩家发送可修改的消息。使用 `ltsx:module` 入口，在本次开服的 `onStart` 取得 `runtime.chat()`。等所有模块就绪后，在所属服务器线程投递。

```java
chat.sendMessage(player, Component.literal("欢迎回来"));
chat.sendMessage(player, ChatType.bind(ChatType.CHAT, sender),
        LtsxChatFormatting.parse("&4&i&6&n任务完成"));

var result = chat.sendCard(player, Cards.TASK, "已收集 3/5");
if (result instanceof ChatSendResult.Sent sent) {
    SentChatHandle handle = sent.handle();
    // 在本次连接的后续业务回调中调用
    handle.replaceCard(Cards.TASK, "已收集 4/5");
}
```

`Sent` 表示已交给网络层。可把句柄保存在本服的任务实例里，用 `replace` 切换为组件或富文本、`replaceCard` 更新整个卡片、`remove` 删除。用 `status()` 观察客户端回执。发送失败会返回 `ChatSendResult.Failure`，分为未运行、已断线、通道不可用、限流和内容错误。不可直接保存 `ServerPlayer` 等待后续操作。

### 定义能交互的卡片

**公共侧** 在模块命名空间内定义状态与操作类型。示例用受限字符串传状态，布尔值表示是否展开详情。只需展示时可使用两个参数的 `create(id, dataCodec)` 和 `chat.registerCard(definition)`。卡片标识选择数据和渲染器，聊天装饰仍使用原版 `ChatType.Bound`。

```java
public final class Cards {
    public static final ChatCardDefinition<String, Boolean> TASK = ChatCardDefinition.create(
            Identifier.fromNamespaceAndPath("logica", "task"),
            ByteBufCodecs.stringUtf8(80), ByteBufCodecs.BOOL);
}
```

**服务端** 在模块生命周期对象中用 `onAction` 一次登记交互卡片和处理器。使用方从 `link.botwmcs.ltsxcore.api.chat` 导入类型。

```java
private ModuleChat chat;

@Override
public void onStart(MinecraftServer server, ModuleRuntime runtime) {
    chat = runtime.chat();
    chat.onAction(Cards.TASK, (context, expand) -> {
        if (expand) {
            context.handle().replace(Component.literal("收集苹果 · " + context.data()));
        } else {
            context.handle().remove();
        }
    });
}
```

`context.action()` 是核心按实际连接签发的本次操作身份，`context.player()` 是当前连接的真实玩家，`context.data()` 来自服务端已发送的状态快照。操作参数来自客户端。涉及奖励、交易等操作时，模块还需复核当前任务、权限与幂等条件，提交成功后再更新显示。每个版本的操作只分发一次，允许重试时应主动发送新版本。客户端状态和回执均不能作为业务授权或支付凭据。

受保护的卡片操作与命令、网络请求共用业务方法。在回调内原样传递 `context.action()`，最终提供方用 `runtime.permissions().check(action, node)` 或 `checkPolicy` 复核。客户端传入的 `expand` 等值仅是业务参数。服务端可保留消息句柄，不能在同步回调结束后重放操作身份。

**客户端** 在[同一个注册回调](#客户端接入)中调用 `registration.chat().registerCard(Cards.TASK, ProgressCard::new)`，只在 `src/client` 引用 `link.botwmcs.ltsxcore.client.api.chat`。同一标识只注册一次。工厂每次根据完整数据构造新卡片。

```java
final class ProgressCard extends CardChatLine {
    private final String progress;

    ProgressCard(String progress) {
        this.progress = progress;
    }

    @Override public Component content() {
        return Component.literal(progress);
    }

    @Override protected int getHeight(ChatLayoutContext context) {
        return 18;
    }

    @Override protected void renderCard(ChatRenderContext c) {
        c.graphics().fill(0, 0, c.width(), c.height(), c.tint(0xFF19344A));
        c.text().accept(5, 5, content().getVisualOrderText());
    }

    @Override public boolean mouseClicked(ChatClickContext c) {
        return c.event().button() == 0 && c.sendAction(Cards.TASK, true);
    }
}
```

### 消息归属与有效期

| 入口 | 逻辑行归属 `ChatLineHandle.moduleId()` | 原版来源与行为 |
| --- | --- | --- |
| MC 原版接收 | `ltsxcore` | 保留玩家、服务端系统或客户端系统来源、签名与标签。通过 `registration.chat().onReceived(listener)` 通知，不重新发包 |
| 本地 `ClientChat` | 默认 `ltsxcore`，可用 `addLine("logica", line)` 标注 | 客户端系统消息。标注只供展示 |
| 服务端 `runtime.chat()` | 来自该运行时所属模块 | 服务端系统消息，按原版可见性过滤。仅这一路有跨端 ID 和操作能力 |

- 归属跟随逻辑行，替换显示不会改变归属。客户端用 `messageId()` 区分跨端消息，用 `revision()` 读取已应用版本。普通本地 ID 不用于网络。服务端只接受当前连接、当前版本的回执和操作。
- 新增及重写后为 `PENDING`。客户端报告已加入历史后为 `DISPLAYED`，不代表玩家已阅读。过滤或渲染失败为 `REJECTED`。主动删除为 `REMOVED`，清空、淘汰与超时为 `EXPIRED`，断线与停服为 `DISCONNECTED`。终态不可重写，重新登录后由业务自行决定是否另发。
- 每连接最多保有 100 条，等待回执 600 tick，确认后保有 12,000 tick，按 20 tick 清理。每 20 tick 允许 64 次投递或重写尝试、16 次操作请求和 256 次回执。正文不超过 64 KiB，富文本不超过 256 个片段，单张卡片状态不超过 32 KiB，操作不超过 1 KiB。模块的 StreamCodec 也应约束嵌套数据、字符串和集合大小。

## 客户端聊天

[公共侧富文本](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/chat/)位于 `link.botwmcs.ltsxcore.api.chat`。模块可直接构造原版 `Component` 或带背景的 `LtsxChatText`。消息行、卡片、句柄和交互回调位于 [`link.botwmcs.ltsxcore.client.api.chat`](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/)，仅在模块的 `src/client` 使用。原先引用 `client.gui.components.chat` 的模块将消息行相关导入切换到 `client.api.chat`。

### 添加与修改消息

进入游戏后，在客户端线程用 [LtsxClient.chat()](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/ClientChat.java) 取得聊天栏。示例中的 `player` 为当前客户端玩家。

```java
var chat = LtsxClient.chat();
var label = LtsxChatText.builder()
        .background(ChatFormatting.DARK_RED).color(0xFFAA00).underlined()
        .append(Component.literal("提示")).reset().append(" 请稍候").build();
var handle = chat.addMessage(label);
handle.replace(Component.literal("处理完成"));

var type = ChatType.bind(ChatType.CHAT, player);
var message = chat.addMessage(type, Component.literal("你好"));
message.replace(ComponentChatLine.of(type, LtsxChatFormatting.parse("你好，&6世界&r (已修改)")));
```

- `addMessage` 接受 `Component` 或 `LtsxChatText`。省略类型时直接显示给定内容。需要原版装饰时传入当前会话的 `ChatType.Bound`，例如 `ChatType.CHAT`、`ChatType.SAY_COMMAND`，带目标的类型可用 `withTargetName`。已经装饰过的组件直接传入即可。
- `addLine` 接受带点击处理的 `ComponentChatLine`、`CardChatLine` 或模块自己的 `ChatLine` 实现。所有本地新增内容以客户端系统消息接受可见性过滤，原版类型只决定展示格式。API 不向服务器发送文字、签名或卡片。需要原版组件时在公共侧调用 `label.toComponent()` 或 `label.toComponent(type)`，扩展背景仅在 LTSX 布局中显示。
- [ChatLineHandle](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/ChatLineHandle.java) 支持 `current()`、`replace`、`update`、`remove()` 和 `invalidateLayout()`。替换整条内容时保留 ID、位置和初始时间。`chat.scrollTo(handle.id())` 定位消息，`chat.scrollToBottom()` 返回底部。被过滤拒绝或已清空、删除、淘汰、断线的句柄失效，写入返回 `false`。
- 在注册回调中调用 `registration.chat().onReceived((original, handle) -> { ... })` 订阅一次，即可取得通过过滤的原版 `GuiMessage` 和对应句柄。模块可用 `handle.replace(new TaskCard())` 把自己识别的消息换成卡片。原始消息只读，不能仅凭玩家输入的文字执行受保护操作。本地新增与替换不会再次触发事件。

### 交互卡片

在 `src/client` 引入 `link.botwmcs.ltsxcore.client.api.chat.*` 和 `net.minecraft.network.chat.Component`。下面的卡片用 `LtsxClient.chat().addLine(new TaskCard())` 添加，点击“详情”后原位切换为文字。

```java
final class TaskCard extends CardChatLine {
    @Override
    public Component content() {
        return Component.literal("任务进度 3/5");
    }

    @Override
    protected int getHeight(ChatLayoutContext context) {
        return 22;
    }

    @Override
    protected void renderCard(ChatRenderContext c) {
        int right = Math.min(c.width(), 156);
        c.graphics().fill(0, 0, right, 22, c.tint(0xFF19344A));
        c.text().accept(5, 7, content().getVisualOrderText());
        c.graphics().fill(right - 34, 3, right - 3, 19, c.tint(0xFF28765F));
        c.text().accept(right - 29, 7, Component.literal("详情").getVisualOrderText());
    }

    @Override
    public boolean mouseClicked(ChatClickContext c) {
        int right = Math.min(c.width(), 156);
        if (c.event().button() != 0 || c.x() < right - 34 || c.x() >= right - 3
                || c.y() < 3 || c.y() >= 19) return false;
        return c.handle().replace(Component.literal("还需要收集 2 个苹果"));
    }
}
```

`content()` 可为过滤器提供文字摘要。绘制和点击坐标以卡片左上角为原点。`text()` 已应用文字透明度，图形颜色用 `tint` 跟随 HUD 淡出。绘制对象仅在当前回调有效。高度改变后调用句柄的 `invalidateLayout()`，替换时自动重排。原版控件与文字事件优先处理点击。客户端点击只表示操作意图，实际业务由所属模块在服务端复核。

### 输入与富文本预览

普通聊天里输入 `&` 后，用方向键选择、Tab 确认，或直接点击。Esc 关闭列表，Tab 可重新调出。关闭自动建议时使用 Tab。选择 `&#` 后继续输入六位十六进制数字，提示中的下划线不会写进正文。`&4&i&6&n文字&r` 显示深红底、金色下划线文字，随后重置。`&&` 显示单个 `&`。输入或粘贴的 `§` 会在普通聊天中转成 `&`。

输入框保留源码。预览从输入框上沿滑出，移除有效格式后缩回。纯黑底和聊天单行等宽等高，跟随聊天缩放和行距，聊天记录保留原版背景透明度。关闭聊天颜色会同时关闭格式码候选、高亮和预览。命令沿用原版逻辑。发送和历史记录保留格式码，接收端只自动解析可识别的普通玩家正文。需要在其他编辑器同步显示时，可用 `LtsxChatFormatting.parseInput(source)` 取得解析结果和源码范围，`visibleOffset(cursor)` 将源码中的 UTF-16 光标位置换算成可见文字偏移。

### 注册聊天补全

[公共补全接口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/chat/)和[客户端注册与图标](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/)都随 `ltsxcore.jar` 交付。模块在 Gradle 和 `fabric.mod.json` 的 `depends` 中直接声明 `ltsxcore`。工程模板已包含这项依赖。

**在 `src/main` 定义匹配规则。** 以下示例让 Logica 在消息开头匹配 `!`，在当前词开头匹配 `:`。两个提供者也可以分属不同模块。

```java
package link.botwmcs.logica;

import java.util.List;
import link.botwmcs.ltsxcore.api.chat.ChatCandidate;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionProvider;
import net.minecraft.network.chat.Component;

public final class LogicaSuggestions {
    public static final ChatSuggestionProvider COMMANDS = input -> {
        String prefix = input.beforeCursor();
        if (!prefix.startsWith("!")) return List.of();
        if (prefix.equals("!home ")) return List.of(new ChatCandidate(input.cursor(), "spawn"));
        return List.of("!help", "!home").stream()
                .filter(command -> command.startsWith(prefix))
                .map(command -> new ChatCandidate(0, command))
                .toList();
    };

    public static final ChatSuggestionProvider EMOJI = input -> {
        String word = input.word();
        if (!word.startsWith(":")) return List.of();
        int start = input.wordStart();
        return List.of(
                new ChatCandidate(start, "❤", Component.literal(":heart:"), Component.literal("插入爱心")),
                new ChatCandidate(start, "👋", Component.literal(":wave:"), Component.literal("插入挥手表情"))
        ).stream().filter(item -> item.label().getString().startsWith(word)).toList();
    };
}
```

**在[客户端注册回调](#客户端接入)中登记。** 通过 [ClientChatRegistration](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/chat/ClientChatRegistration.java) 添加提供者与可选图标。同一模块重复登记同一个提供者或原版消息监听器对象会被拒绝。不同提供者可匹配同一前缀。内置 `&` 候选走相同的注册入口。

```java
registration.chat().registerSuggestion(LogicaSuggestions.COMMANDS);
registration.chat().registerSuggestion(LogicaSuggestions.EMOJI, (item, graphics, font, x, y) ->
        graphics.text(font, item.replacement(), x + 4, y, 0xFFFF4444));
```

- `ChatSuggestionContext` 提供完整源码 `text()`、光标左侧文本 `beforeCursor()`、当前词 `word()` 与起点 `wordStart()`。`canCompleteFormatting()` 仅表示此处能否补全格式前缀。
- `ChatCandidate(start, replacement)` 替换 `[start, cursor)`，位置使用 Java 字符串的 UTF-16 下标。传 `cursor` 可在光标处插入。标签、悬停说明和 20 × 9 像素图标只用于展示。上例在“你好 :wa”后按 Tab 得到“你好 👋”。
- 多个提供者命中时取离光标最近的起点，同范围按注册顺序合并，相同替换文本保留第一项。越界、拆开代理对、超长、无变化或会把消息改成 `/` 命令的候选会被忽略。无候选时保留原版玩家名补全。
- 只查询允许发送的普通消息。原版 `/` 命令和非空选区不触发。关闭聊天颜色只停用内置格式化功能。沿用原版自动建议设置、Tab 和鼠标操作。Core 只填写输入框，`!` 命令的解释、授权和执行由业务模块负责。
- 提供者和图标回调在客户端进程内有效，勿捕获单次会话对象。提供者在客户端线程同步读取本地数据，勿记录或上传未发送的文本。候选组件交出后只读，绘制对象仅在当前帧的回调中使用。

### 复用滑动动画

从 `link.botwmcs.ltsxcore.client.api.animation` 导入。每个控件持有一个 [SlideAnimate](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/animation/SlideAnimate.java)。构造参数为展开、收起的毫秒数，每帧调用一次 `update` 得到 0 到 1 的可见比例。方向改变时从当前位置反向移动，`clear()` 立即复位。使用自定义时钟时可传入 `update(open, nowMillis)`。

```java
private final SlideAnimate slide = new SlideAnimate(150, 110);

private float slideTop(float bottom, float height, boolean open) {
    return bottom - height * slide.update(open);
}
```

## 接入生命周期

参考[核心接口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/module/)和[生成模板](../templates/module/src/main/java/link/botwmcs/@moduleId@/)。入口只在进程初始化时声明一次工厂。工厂每次返回新的运行对象。不要把服务器、玩家或管理器放进静态字段。仅注册原生内容的模块可省略 `ltsx:module` 及其声明类和运行类。

| 回调 | 本服对象的职责 |
|---|---|
| `onStart(server, runtime)` | 获取资源，绑定存档键，按需登记共享对象。用 `runtime.moduleId()` 标识模块，`runtime.serverId()` 区分不同开服 |
| `onReady()` | 所有模块的 `onStart` 成功后绑定必需服务、建立本服监听。等所有模块就绪后，`runtime.isRunning()` 才返回 `true` |
| `onStopping()` | 正常停服时停止发布事件，完成需要在线世界的收尾。此时 `isRunning()` 已返回 `false`，Storage 句柄已失效 |
| `onStop()` | 释放本模块创建的资源，清除本服引用。即使只完成部分初始化或跳过 `onStopping` 也应安全执行 |

## 数据归属与计划中的扩展

当前可用的 [Database API](../docs/LTSXCORE-P1.md#database-api-与共享-sqlite) 通过 `runtime.database()` 管理模块表、授权和事务。需要对外查询的余额、批量统计、方块变更日志和反作弊记录适合放入数据库。服务登记不会授予表权限。

### 原版对象存档

[Storage API](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/storage/) 用原版保存游戏状态。模块在 `register` 声明，捕获类型化的键。每次开服在自己的 `onStart` 绑定，等所有模块就绪后再在服务器线程访问。无需建表，也无需单独写文件。

| `registration.storage()` 的方法 | `runtime.storage().bind(key)` 的返回类型 | 操作时传入的目标 |
|---|---|---|
| `global` | `GlobalStorage<T>` | 当前 `MinecraftServer`，整份存档共享 |
| `dimension` | `DimensionStorage<T>` | 当前 `ServerLevel`，主世界、下界等各有一份 |
| `player` | `PlayerStorage<T>` | 在线的 `ServerPlayer`，重生、重连后重新取人 |
| `chunk` | `ChunkStorage<T>` | 已加载的 `LevelChunk` |
| `entity` | `EntityStorage<T>` | 当前已加载的非玩家 `Entity` |
| `blockEntity` | `BlockEntityStorage<T>` | 已加载区块中仍在原位的 `BlockEntity` |

下面用一个整数记录玩家专精等级。假定 v1 的字段名为 `rank`，v2 改为 `level`。`logica:mastery` 是模块自己的稳定 ID。把两个类分别放进示例模块的同名文件。已有入口时，合并到已有的 `register` 和生命周期工厂中。

```java
package link.botwmcs.logica;

import com.mojang.serialization.Codec;
import link.botwmcs.ltsxcore.api.module.LtsxModule;
import link.botwmcs.ltsxcore.api.module.ModuleRegistration;
import link.botwmcs.ltsxcore.api.storage.PlayerDeathPolicy;
import link.botwmcs.ltsxcore.api.storage.StorageDefinition;
import net.minecraft.resources.Identifier;

public final class LogicaModule implements LtsxModule {
    @Override public void register(ModuleRegistration registration) {
        var definition = StorageDefinition.builder(
                Identifier.parse("logica:mastery"), Codec.INT.fieldOf("level").codec())
            .version(2)
            .defaults(() -> 0)
            .validate(level -> level >= 0)
            .deathPolicy(PlayerDeathPolicy.KEEP)
            .migration((from, to, data) -> {
                if (from != 1 || to != 2) throw new IllegalArgumentException();
                data.putInt("level", data.getInt("rank").orElseThrow());
                data.remove("rank");
                return data;
            }).build();
        var key = registration.storage().player(definition);
        registration.lifecycle(() -> new LogicaRuntime(key));
    }
}
```

```java
package link.botwmcs.logica;

import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import link.botwmcs.ltsxcore.api.storage.PlayerStorage;
import link.botwmcs.ltsxcore.api.storage.StorageKey;
import link.botwmcs.ltsxcore.api.storage.StorageResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class LogicaRuntime implements ModuleLifecycle {
    private final StorageKey<PlayerStorage<Integer>> key;
    private PlayerStorage<Integer> mastery;

    LogicaRuntime(StorageKey<PlayerStorage<Integer>> key) { this.key = key; }

    @Override public void onStart(MinecraftServer server, ModuleRuntime runtime) {
        mastery = runtime.storage().bind(key);
    }

    // 只由本模块在完成身份、权限与业务检查后调用。
    StorageResult<Integer> advance(ServerPlayer player) {
        var current = mastery.getOrCreate(player);
        if (!current.successful()) return current;
        return mastery.update(player, Math::incrementExact);
    }
}
```

- **读取与创建。** `find` 缺失时返回 `MISSING`。`has` 和 `remove` 仅在确认缺失时成功返回 `false`。`getOrCreate` 仅在缺失时调用默认工厂。`set` 可创建或替换，`update` 只修改已有值。先看 `successful()` 再读 `value()`。成功仅说明内存已生效，写盘随原版保存。查询旧记录可能触发迁移。
- **生命周期。** 玩家死亡默认 `CLEAR`，需要继承时明确选 `KEEP`。跨维度和正常重连保留两类记录。旧对象、已卸载对象及已停止的服返回 `UNAVAILABLE`。活动期跨线程访问会抛出 `IllegalStateException`。同模块回调内再次访问返回 `BUSY`。不得缓存跨服句柄。
- **版本。** 每个作用域内的资源 ID 唯一，命名空间必须等于模块 ID。版本从正整数开始。预期需要迁移时让业务 `Codec` 编码成 `CompoundTag`，标量可像示例一样用 `fieldOf` 包装。Core 只将独立的业务副本交给迁移器。确有历史无版本存档时，可实现 `StorageMigration.recognizesUnversioned` 严格识别完整旧结构，再按来源版本 0 转换。缺省拒绝。迁移、校验和更新回调都应无外部副作用。
- **故障。** 校验、回调、版本、迁移及编解码失败时，按 [StorageResult.Status](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/storage/StorageResult.java) 降级。不能用默认值覆盖原件。版本升级和迁移样本由模块维护，详见[数据版本与迁移职责](../docs/LTSX-API-DESIGN.md#数据版本与迁移职责)。
- **统计。** `/ltsx core metrics module logica` 可查本服读数。每个有声明的作用域占用 9 个模块指标，计入现有 128 项限额。将 `storage.<作用域>.` 下的名字留给 Core。更新和数据库请求分别统计。

例如 LogicB 要增加玩家专精时，按[共享本服实例](#共享本服实例)绑定 Logica 的 `MasteryService`，将本次有效操作交给它复核。Logica 通过 Storage 修改玩家状态，可独立向数据库写入排行榜副本。排行榜写入失败不改变玩家存档。跨维度记录须区分实际维度实例，不能只凭同名 ID 恢复旧数据。

### 饰品接入

只依赖 Core 的[公共接口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/accessory/)与[客户端接口](../ltsxcore/src/client/java/link/botwmcs/ltsxcore/client/api/accessory/)。发行包已包含 Trinkets Updated。模块不要再安装另一个 Trinkets 实现、重复登记后端回调或保存第二份装备。

#### 声明槽位和物品

下面是隔离模块 `logica` 的完整 `ltsx:module` 入口。普通物品先在原版注册表登记，再声明饰品。物品 ID 归当前模块。声明阶段不要读取物品默认栈，26.1 此时可能尚未绑定组件。

```java
package link.botwmcs.logica;

import link.botwmcs.ltsxcore.api.accessory.*;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.module.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;

public final class RingModule implements LtsxModule {
    public static final Item LIFE = registerItem();

    private static Item registerItem() {
        var id = Identifier.fromNamespaceAndPath("logica", "life");
        var key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
                new Item(new Item.Properties().setId(key).stacksTo(1)));
    }

    @Override public void register(ModuleRegistration registration) {
        var accessories = registration.accessories();
        accessories.registerSlot(SlotDefinition.builder(AccessorySlots.RING)
                .capacity(2).entity(EntityType.PLAYER).entity(EntityType.WOLF)
                .cosmetic(true).build());
        accessories.register(AccessoryDefinition.builder(LIFE)
                .slot(AccessorySlots.RING)
                .attribute(Attributes.MAX_HEALTH, 4, AttributeModifier.Operation.ADD_VALUE)
                .build());
        registration.lifecycle(Rings::new);
    }

    static final class Rings implements ModuleLifecycle {
        private ModuleAccessories accessories;

        @Override public void onStart(net.minecraft.server.MinecraftServer server, ModuleRuntime runtime) {
            accessories = runtime.accessories();
        }

        AccessoryResult wear(ActionContext action, ServerPlayer actor, int inventoryIndex) {
            var source = accessories.source(actor, inventoryIndex);
            return accessories.quickEquip(action, actor, source);
        }

        @Override public void onStop() { accessories = null; }
    }
}
```

- **布局只声明一次。** 标准引用 `RING`、`NECKLACE`、`BRACELET`、`BELT` 和 `BACK` 不自动分配容量。另一个模块只需为自己的物品调用 `.slot(AccessorySlots.RING)`。自定义组用 `registerGroup`，自定义槽位用 `.group(groupId)`。引用其他业务模块的自定义键时，在 Gradle 和 `fabric.mod.json` 同时声明直接依赖。修改布局要重启，先安排已有物品的去向。
- **权限与真实来源。** 在已授权的同步命令或网络处理器中原样传递 `ActionContext`。`source` 接收服务器主背包索引 0–35。给宠物换装时，操作者仍提供背包，佩戴者须为同维度、8 格内且归该玩家控制的 `OwnableEntity`。`.permission(node)` 复核已声明的玩家节点。`canEquip` 和 `canUnequip` 只作预检。`replace`、`unequip` 和 `damage` 使用 `find` 返回的当前快照。失败时重新查询，不按旧快照补发。
- **行为与事件。** 用 `.behavior(runtime -> …)` 创建本服实例。`canApplyEffects` 和穿脱条件应为纯判断，`.tickInterval(20)` 只向生效位置派发持续行为。监听 `AccessoryEvents` 的 `EQUIPPED`、`UNEQUIPPED`、`BROKEN` 和 `ACTIVATION_CHANGED` 时按实际服务器区分本服状态。存档恢复不触发穿戴奖励。属性按实际位置叠加。
- **同款换件。** 原生菜单或 `replace` 确认用 B 换下 A 时，即使两件的物品 ID 和组件完全相同，也依次执行 `onUnequip(A)`、`UNEQUIPPED(A)`、`onEquip(B)`、`EQUIPPED(B)`，各一次。功能位和外观位独立处理。原地改耐久、改名或重建容器不触发穿脱。只切换生效状态时发 `ACTIVATION_CHANGED`。需要按件处理的逻辑从回调的 `context.stack()` 读取该件数据，详见[换件回归](../docs/LTSXCORE-P1.md#同款饰品换件回归)。
- **容量与存档。** 业务授权后用 `addSlotModifier(player, AccessorySlots.RING, Identifier.parse("logica:rebirth"), 1)` 设置来源，用 `removeSlotModifier` 撤销。基础数量与增量合计上限为 256。重复设置同一来源只更新该项。Trinkets 先恢复容量再读物品。永久解锁进度由模块用 Storage 保存，重登、重生后按进度核对来源。满背包、禁止卸下或非玩家无接收位置时拒绝缩容。
- **界面与外观。** 默认沿用 Trinkets 背包界面。`cosmetic(true)` 还要求服务器 `config/trinkets.json` 的 `gameplay.cosmetic_slots` 为 `true`。允许隐藏模型时同时开启 `gameplay.equipment_hiding`。这两项默认关闭，Core 尊重现有配置。已在用的外观位置须先腾空再关闭。外观只覆盖显示，不参与属性计算。

#### 客户端挂点

将下列类放入 `src/client/java` 并登记为该模块唯一的客户端入口。已有 `LtsxClient.register` 时合并到原回调内。示例用左臂挂点绘制原版物品模型，物品资源由模块提供。

```java
package link.botwmcs.logica.client;

import link.botwmcs.logica.RingModule;
import link.botwmcs.ltsxcore.client.api.accessory.AccessoryAnchor;
import link.botwmcs.ltsxcore.client.api.accessory.AccessoryRenderer;
import link.botwmcs.ltsxcore.client.api.module.LtsxClient;
import net.fabricmc.api.ClientModInitializer;

public final class RingClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        LtsxClient.register("logica", registration ->
                registration.accessories().registerRenderer(RingModule.LIFE,
                        AccessoryRenderer.item(AccessoryAnchor.LEFT_ARM)));
    }
}
```

使用 `LtsxClient.current()` 的 `accessories()` 查询该连接同步的佩戴、生效与可见状态。渲染时挂点已跟随模型姿态，缺少部位会跳过绘制。不要缓存实体、矩阵或缓冲区。高级模型和预览留给 [Hwei](../docs/HWEI-DESIGN.md#饰品渲染分工)。服务端用 `/ltsx core metrics module logica` 核对 `accessory.*` 指标，参见[步骤 6.2 验证记录](../docs/LTSXCORE-P1.md#步骤-62-验证记录)。

### 后续扩展

步骤 6.3–6.4 仍在计划中。

| 业务需求 | 拟采用的接口和责任 |
|---|---|
| 定义矿物、结构、群系、地形或完整生成器 | [WorldGen](../docs/LTSXCORE-P1.md#步骤-63-worldgen-生成框架) 在创建世界前收集定义，生成期间不查询业务服务或数据库 |
| 定义或操作多个维度 | [Dimension](../docs/LTSXCORE-P1.md#步骤-64-dimension-多世界管理器) 分开处理固定声明和运行期实例。传送前等待就绪，卸载后释放引用 |


## 声明命令与权限

### 查询本服运行状态

本机专服控制台、RCON 和拥有 `ltsx.core.inspect` 的玩家可用以下[内置命令](../docs/LTSXCORE-P1.md#四条管理查询)。示例中的 `logica` 换成实际安装的模组 ID。业务模块无需注册查询命令。

```text
/ltsx core status
/ltsx core modules module logica
/ltsx core services module logica
/ltsx core metrics module ltsxcore page 2
```

三个列表都可省略筛选，直接指定 `page 2` 或查看第一页。服务按提供方筛选。玩家可悬停查看完整发行标识、模块依赖与耗时、服务类型和采样时间。控制台以纯文本输出。每页最多 20 项，核对多页时请检查开服标识和快照版本。检查权不授予业务操作，授权、重连和成功重载后命令树按当前来源刷新。

### 声明业务命令

每条面向玩家的 LTSX 命令必须指定权限节点。模块通过[权限 API](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/permission/)登记节点，使用[命令 API](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/command/)声明路径。只有 `ltsxcore` 对接 LuckPerms（LP），模块不直接依赖 LP。

| `CommandPolicy` 工厂方法 | 玩家 | 本机专服控制台和 RCON | 命令方块、命令方块矿车、自动函数 | 可编入函数 |
|---|---|---|---|---|
| `player(node)` | 查 LP | 拒绝 | 拒绝 | 否 |
| `playerAndConsole(node)` | 查 LP | 允许 | 拒绝 | 否 |
| `console()` | 拒绝 | 允许 | 拒绝 | 否 |
| `playerAndNative(node, level)` | 查 LP | 查原生等级 | 查原生等级 | 编译等级达标时 |
| `nativeOnly(level)` | 拒绝 | 查原生等级 | 查原生等级 | 编译等级达标时 |

从 P0 步骤 6.5 起，原有的 `console()` 和 `playerAndConsole(node)` 同时允许 RCON。使用 `net.minecraft.server.permissions.PermissionLevel` 指定原生最低等级。例如 `GAMEMASTERS` 为 2，`ADMINS` 为 3，`OWNERS` 为 4。默认命令方块及自动函数为 2，本机专服控制台与 RCON 为 4。

在模块的 `register` 回调中只调用一次 `registration.lifecycle(...)`。以下用 `/ltsx assistant status` 演示同时允许玩家和原生来源的查询。

```java
String statusNode = "ltsx.assistant.status";
registration.permissions().register(statusNode, "查询本服在线人数");
var commands = registration.lifecycle(AssistantRuntime::new);
var policy = CommandPolicy.playerAndNative(statusNode, PermissionLevel.GAMEMASTERS);
commands.command("status", policy, (literal, context, binder) ->
        literal.executes(binder.bind(AssistantRuntime::status)));
```

在 `AssistantRuntime` 中实现处理器。`server` 是该实例在 `onStart` 保存的本服对象。

```java
int status(CommandContext<CommandSourceStack> command, ActionContext action) {
    int online = server.getPlayerList().getPlayerCount();
    command.getSource().sendSuccess(() -> Component.literal("当前在线 " + online + " 人"), false);
    return 1;
}
```

声明期 `registration.permissions()` 只提供 `PermissionRegistration.register`。运行期 `runtime.permissions()` 返回 `ModulePermissions`，只提供 `check` 和 `checkPolicy`。登记节点不会为任何人授权。如希望所有普通玩家都能查询状态，由运维在本机专服控制台给 LP 的 `default` 组授予该节点。

```text
lp group default permission set ltsx.assistant.status true
```

- 只登记自己模块的节点，格式为 `ltsx.<modId>.<action>`，可按层级继续细分，例如 `ltsx.logica.rune.give`。每段匹配 `[a-z][a-z0-9_]*`，节点说明不能为空。同一动作的其他入口直接引用提供方声明的节点。重复登记、越权登记、玩家命令引用未声明节点都会导致注册失败。
- 核心提供 `/ltsx <modId>`，保留 `/ltsx core`。声明的路径只填一个匹配 `[a-z][a-z0-9_-]*` 的字面量。重复路径会让注册失败。
- 构树时直接使用 Brigadier 的 `then`、`Commands.argument`、`suggests`。每个 `executes` 都使用当前路径的 `binder.bind(...)`。不要覆盖路径的 `requires`、重定向、跨次保存节点或绑定器。重载时构树可能在工作线程执行，不能访问本服对象。
- 帮助、补全和执行使用同一策略。核心重新核对真实发起者。玩家还需通过会话和 LP 检查。未定义、明确拒绝和查询不可用均拒绝执行，OP 无额外豁免。来源不明时拒绝。
- `sendSuccess(..., false)` 只回执给来源。处理器返回原生结果，成功查询即使在线人数为零也返回 1。

### 方块与数据包

在命令方块或 `.mcfunction` 文件中可以直接写 `ltsx assistant status`。函数编译时按 `function-permission-level`（默认 2）筛选原生策略。玩家经 `/function` 调用此查询仍须拥有 `ltsx.assistant.status`，也不能执行 `nativeOnly`。自动执行的 `load`、`tick` 及调度到期的函数使用 `FUNCTION` 来源。不要在脚本中直接写仅玩家可用的自由广播命令。

非玩家的入口和实际执行栈均须达到最低等级。在 26.1 中，两种控制台直接执行命令时为等级 4，手动调用 `/function` 时函数内为等级 2。即使提高编译等级，要求 `ADMINS` 的命令在这类函数中仍不能执行。需要把嵌套命令结果传回命令方块时，在函数中使用 `return run`。

固定命令方块的 `action.blockPosition()` 提供原始维度和坐标。经过 `/execute as`、`positioned` 或 `in` 仍使用原始身份，不能用当前执行位置反推方块。矿车来源为 `COMMAND_BLOCK_MINECART`，没有固定方块坐标。详见[原生来源与函数](../docs/LTSXCORE-P0.md#原生来源与函数)。

### 业务执行点复核

运行中在所属服务器线程使用 `runtime.permissions()`。查询某位在线玩家的权限时使用 `check(player, node)`。执行受保护操作时，把处理器收到的 `ActionContext` 原样传到最终业务方法。网络与交互卡片回调都从 `context.action()` 取得该身份。仅允许玩家执行的操作，如自由广播，在提交前再次核对同一节点。

```java
var result = runtime.permissions().check(action, "ltsx.assistant.broadcast");
if (!result.allowed()) return 0;
```

支持多种来源的业务在提交前复核完整策略。由业务提供方定义并复用该操作的 `policy`，调用方只传入原始操作和业务参数。

```java
if (!runtime.permissions().checkPolicy(action, policy).allowed()) return 0;
```

只有 `ALLOW` 放行。通过 `result.status()` 区分明确拒绝、未定义和不可用，详见[四态判定](../docs/LTSXCORE-P0.md#ltsxperm)。切换执行实体不会改变发起者。不能用目标玩家对象、`action.playerId()` 或预检结果代替本次操作身份。同步回调结束、换线程、重连或替换玩家实体后，旧操作失效。跨模块转调沿用本次操作和原节点，不另设调用权限。

## 共享本服实例

每次开服只有一张表。`runtime.services()` 返回绑定当前模块身份的 [ServiceRegistry](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/service/ServiceRegistry.java)。只有需要共享的实例才登记，模块私有对象照常自行管理。

例如一个模块在自己的 `onStart` 中创建并登记热力服务。

```java
this.heat = new HeatManager(server, runtime);
runtime.services().register(HeatService.class, heat);
```

另一个模块在 `onStart` 保存自己的 `runtime`，在自己的 `onReady` 中绑定同一对象。

```java
this.heat = runtime.services().require(HeatService.class);
```

- 在所属服务器线程执行。登记和绑定仅在对应回调内开放。不能借用其他模块的注册表入口。
- 按精确类型匹配。可以用接口或具体类登记。按 `HeatService.class` 登记后，只能用这个键绑定。重复绑定返回同一对象。
- 缺少服务、重复登记、类型不符或启动期间越阶段访问会触发整次启动回滚。调整模块发现顺序无法解决缺少服务的问题。
- 正常运行时直接使用保存的字段。提供方在业务入口检查本次 `runtime.isRunning()`、目标服务器和线程。停服或启动回滚时，消费方释放引用，提供方在 `onStop` 关闭自己创建的资源。

## 通知其他模块

需要返回值的操作直接调用已绑定的服务。业务提交后需要通知订阅方时，由提供方发布原生 Fabric Event。以[隔离工程的广播验收](../docs/LTSXCORE-P0.md#广播与事件验证记录)为例，转调方把本次 `ActionContext` 原样交给广播服务，服务复核权限并返回实际投递数。监听器只消费完成通知，不再转发正文。[步骤 6 双人实测](../docs/LTSXCORE-P1.md#步骤-6-验证记录)对照了收件人、服务返回值、事件和指标，也覆盖重连后仅部分收件人有效的情况。

- 每次开服由服务创建新的事件。消费方在 `onReady` 绑定并订阅一次，重复取得同一服务无需重复注册。停服或绑定失败时释放引用。
- 在所属服务器线程提交后同步通知。用两参数的 `EventFactory.createArrayBacked` 在调用器内逐个捕获并记录普通监听异常。单个监听器失败也不能改变已提交的结果。
- 进程级平台回调只注册一次。回调可能来自其他线程，例如 `ServerPlayConnectionEvents.DISCONNECT`。修改本服状态前通过 `server.execute` 回到服务器线程，再确认服务器与原连接仍匹配。

## 依赖与运行

按功能组织业务包和可选的 `api/`、`mixin/`。例如以后另一个模块使用 `logica` 时，在其 `dependencies` 中加入 `implementation(project(":modules:logica"))`，同时在 `fabric.mod.json` 的 `depends` 里声明 `"logica": "=${version}"`。不要将其他模块的类复制进自己的 JAR。

只有客户端需要其他模块的渲染类型时，将对方的客户端输出加入本模块的 `clientImplementation`。例如一个模块继承 LogicC 的公共方块，同时使用其 `client/api/` 中的渲染类型，可以这样配置。

```kotlin
dependencies {
    implementation(project(":modules:logicc"))
    add("clientImplementation", rootProject.project(":modules:logicc")
        .extensions.getByType<SourceSetContainer>()["client"].output)
}
```

在 `fabric.mod.json` 的 `depends` 同步声明 `"logicc": "=${version}"`。渲染引用只放在 `src/client/`。普通公共依赖仅需第一行。即使能编译，公共代码的返回值、泛型或初始化逻辑引用客户端类型也会被 `:distribution:checkMods` 拒绝。

调用其他模块时，若所用类型声明或成员签名还暴露另一个上游模块的类型，也要直接声明该上游。仅在方法体内部使用的类型或其他未使用方法独有的类型无需额外声明。工程依赖形成环时，Gradle 会报告完整路径。具体故障与正常用法见[发行回归 M6、M7、M9、M10](../docs/LTSXCORE-P0-ACCEPTANCE.md)。

每个模块在自身 `build/libs/` 下产出一个 JAR。在根目录使用 `./gradlew build` 验证组合，使用 `./gradlew runServer`、`./gradlew runClient` 启动双端。所有模块共用根目录下的 `run/server/` 和 `run/client/`。根工程自动加载已发现的模块并将其加入两端装配，无需手动复制 JAR。核心验收用的临时模块只在仓库外的隔离工程中生成。
