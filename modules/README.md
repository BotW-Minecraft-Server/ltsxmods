# LTSX NEXT 业务模块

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

## 接入生命周期

参考[核心接口](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/module/)和[生成模板](../templates/module/src/main/java/link/botwmcs/@moduleId@/)。入口只在进程初始化时声明一次工厂。工厂每次返回新的运行对象。不要把服务器、玩家或管理器放进静态字段。仅注册原生内容的模块可省略 `ltsx:module` 及其声明类和运行类。

| 回调 | 本服对象的职责 |
|---|---|
| `onStart(server, runtime)` | 获取资源，按需登记共享对象。用 `runtime.moduleId()` 标识模块，`runtime.serverId()` 区分不同开服 |
| `onReady()` | 所有模块的 `onStart` 成功后绑定必需服务、建立本服监听。等所有模块就绪后，`runtime.isRunning()` 才返回 `true` |
| `onStopping()` | 正常停服时停止发布事件，完成需要在线世界的收尾。此时 `isRunning()` 已返回 `false` |
| `onStop()` | 释放本模块创建的资源，清除本服引用。即使只完成部分初始化或跳过 `onStopping` 也应安全执行 |

## 声明命令与权限

每条面向玩家的 LTSX 命令必须指定权限节点。模块通过[权限 API](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/permission/)登记节点，使用[命令 API](../ltsxcore/src/main/java/link/botwmcs/ltsxcore/api/command/)声明路径。只有 `ltsxcore` 对接 LuckPerms（LP），模块不直接依赖 LP。

| `CommandPolicy` 工厂方法 | 玩家 | 本机专服控制台和 RCON | 命令方块、命令方块矿车、自动函数 | 可编入函数 |
|---|---|---|---|---|
| `player(node)` | 查 LP | 拒绝 | 拒绝 | 否 |
| `playerAndConsole(node)` | 查 LP | 允许 | 拒绝 | 否 |
| `console()` | 拒绝 | 允许 | 拒绝 | 否 |
| `playerAndNative(node, level)` | 查 LP | 查原生等级 | 查原生等级 | 编译等级达标时 |
| `nativeOnly(level)` | 拒绝 | 查原生等级 | 查原生等级 | 编译等级达标时 |

从步骤 6.5 起，原有的 `console()` 和 `playerAndConsole(node)` 同时允许 RCON。使用 `net.minecraft.server.permissions.PermissionLevel` 指定原生最低等级。例如 `GAMEMASTERS` 为 2，`ADMINS` 为 3，`OWNERS` 为 4。默认命令方块及自动函数为 2，本机专服控制台与 RCON 为 4。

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

登记节点不会为任何人授权。如希望所有普通玩家都能查询状态，由运维在本机专服控制台给 LP 的 `default` 组授予该节点。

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

运行中在所属服务器线程使用 `runtime.permissions()`。查询某位在线玩家的权限时使用 `check(player, node)`。执行受保护操作时，把处理器收到的 `ActionContext` 原样传到最终业务方法。仅允许玩家执行的操作，如自由广播，在提交前再次核对同一节点。

```java
var result = runtime.permissions().check(action, "ltsx.assistant.broadcast");
if (!result.allowed()) return 0;
```

支持多种来源的业务在提交前复核完整策略。由业务提供方定义并复用该操作的 `policy`，调用方只传入原始操作和业务参数。

```java
if (!runtime.permissions().checkPolicy(action, policy).allowed()) return 0;
```

只有 `ALLOW` 放行。通过 `result.status()` 区分明确拒绝、未定义和不可用，详见[四态判定](../docs/LTSXCORE-P0.md#ltsxperm)。切换执行实体不会改变发起者。不能用目标玩家对象、`action.playerId()` 或预检结果代替本次操作身份。命令结束、换线程、重连或替换玩家实体后，旧操作失效。跨模块转调沿用本次操作和原节点，不另设调用权限。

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

需要返回值的操作直接调用已绑定的服务。业务提交后需要通知订阅方时，由提供方发布原生 Fabric Event。以[隔离工程的广播验收](../docs/LTSXCORE-P0.md#广播与事件验证记录)为例，转调方把本次 `ActionContext` 原样交给广播服务，服务复核权限并返回实际投递数。监听器只消费完成通知，不再转发正文。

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
