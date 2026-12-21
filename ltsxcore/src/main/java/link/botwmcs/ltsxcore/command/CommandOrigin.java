package link.botwmcs.ltsxcore.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.ActionContext.Source;
import link.botwmcs.ltsxcore.api.command.CommandBuild;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.permission.PermissionResult;
import link.botwmcs.ltsxcore.module.RunningModule;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import link.botwmcs.ltsxcore.permission.PermissionSession.Check;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerFunctionManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.level.BaseCommandBlock;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.CommandBlockEntity;

import java.util.Optional;
import java.util.UUID;

/** 在原生入口记录发起者。/execute 可以改变执行实体、坐标、维度，但不能替换发起者。 */
public final class CommandOrigin {
    private static final StackWalker CALLER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final ScopedValue<CommandOrigin> CURRENT = ScopedValue.newInstance();
    private static final ScopedValue<Call> CALL = ScopedValue.newInstance();

    private final CommandSource source;
    private final ServerPlayer player;
    private final ServerGamePacketListenerImpl connection;
    private final NativeOrigin nativeOrigin;

    CommandOrigin(CommandSource source, ServerPlayer player, ServerGamePacketListenerImpl connection) {
        this.source = source;
        this.player = player;
        this.connection = connection;
        this.nativeOrigin = null;
    }

    private CommandOrigin(CommandSource source, NativeOrigin origin) {
        this.source = source;
        this.player = null;
        this.connection = null;
        this.nativeOrigin = origin;
    }

    public static void fromPlayer(ServerGamePacketListenerImpl connection, Runnable action) {
        // Mixin 的方法被合并到原生入口类。其他模块不能拿任意在线连接替换发起者。
        if (CALLER.getCallerClass() != ServerGamePacketListenerImpl.class) {
            throw new IllegalStateException("Player command outside packet handler");
        }
        ServerPlayer player = connection.player;
        new CommandOrigin(player.commandSource(), player, connection).run(action);
    }

    public static void fromConsole(MinecraftServer server, CommandSource sender, CommandSourceStack stack, Runnable action) {
        if (CALLER.getCallerClass() != server.getClass() || !server.isDedicatedServer()) {
            throw new IllegalStateException("Console command outside dedicated server");
        }
        var kind = sender == server ? Source.LOCAL_CONSOLE : Source.RCON;
        new CommandOrigin(sender, new NativeOrigin(kind, stack, null, null)).run(action);
    }

    public static void fromBlock(BaseCommandBlock block, CommandSource sender, CommandSourceStack stack, Runnable action) {
        if (CALLER.getCallerClass() != BaseCommandBlock.class) {
            throw new IllegalStateException("Command outside command block dispatch");
        }
        // 不从最终执行位置反推方块。关闭输出跟踪时，多个方块共用 CommandSource.NULL。
        boolean minecart = stack.getEntity() instanceof MinecartCommandBlock;
        var pos = minecart ? null : GlobalPos.of(stack.getLevel().dimension(), BlockPos.containing(stack.getPosition()));
        var kind = minecart ? Source.COMMAND_BLOCK_MINECART : Source.COMMAND_BLOCK;
        new CommandOrigin(sender, new NativeOrigin(kind, stack, block, pos)).run(action);
    }

    public static void fromFunction(CommandSourceStack stack, Runnable action) {
        if (CALLER.getCallerClass() != ServerFunctionManager.class) {
            throw new IllegalStateException("Function outside server function manager");
        }
        // load、tick、schedule 由 getGameLoopSender() 提供等级 2 的服务器栈。
        // 手动 /function 由原命令队列展开，保留外层玩家、控制台或方块身份。
        if (stack.getEntity() == null && stack.permissions() == LevelBasedPermissionSet.GAMEMASTER
                && stack.withSource(stack.getServer()) == stack) {
            new CommandOrigin(stack.getServer(), new NativeOrigin(Source.FUNCTION, stack, null, null)).run(action);
        } else {
            action.run();
        }
    }

    void run(Runnable action) {
        ScopedValue.where(CURRENT, this).run(action);
    }

    static CommandOrigin current() {
        return CURRENT.isBound() ? CURRENT.get() : null;
    }

    // 26.1 的 withEntity 保留原始来源，withSource 仅在来源对象相同时返回原栈。
    boolean matches(CommandSourceStack stack) {
        return stack.withSource(source) == stack;
    }

    static boolean visible(CommandSourceStack stack, CommandPolicy policy, PermissionSession session) {
        var origin = current();
        if (origin != null && origin.matches(stack)) {
            return session.recordDecision(Check.VISIBILITY, origin.check(stack, policy, session)).allowed();
        }

        // 玩家解析和下发命令树可早于执行入口。仅预检原生的玩家来源，不签发身份。
        var player = stack.getPlayer();
        return player != null && stack.withSource(player.commandSource()) == stack
                && session.recordDecision(Check.VISIBILITY, checkPlayer(player, policy, session)).allowed();
    }

    private static PermissionResult checkPlayer(ServerPlayer player, CommandPolicy policy, PermissionSession session) {
        return policy.playerNode().map(node -> session.evaluatePlayer(player, node)).orElse(PermissionResult.DENY);
    }

    private PermissionResult check(CommandSourceStack stack, CommandPolicy policy, PermissionSession session) {
        if (nativeOrigin != null) return nativeOrigin.check(stack, policy);
        if (player == null || player.connection != connection) return PermissionResult.INVALID_ACTOR;
        return checkPlayer(player, policy, session);
    }

    static <M extends ModuleLifecycle> int invoke(String id, CommandPolicy policy, RunningModule target,
            CommandBuild.Handler<M> handler, CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var stack = context.getSource();
        var origin = current();
        if (origin == null || !origin.matches(stack)) return 0;
        var decision = origin.check(stack, policy, target.session());
        if (!target.session().recordDecision(Check.OPERATION, decision).allowed()) return 0;
        var login = target.session().login(origin.player);
        if (origin.player != null && login == null) return 0;
        var action = origin.player == null
                ? new Actor(origin.nativeOrigin.kind, id, Optional.empty(), Optional.ofNullable(origin.nativeOrigin.position))
                : new Actor(Source.PLAYER, id, Optional.of(origin.player.getUUID()), Optional.empty());
        // 工厂与处理器由同一次 lifecycle<M> 绑定，id 只来自冻结声明。
        @SuppressWarnings("unchecked")
        var module = (M) target.instance();
        var call = new Call(origin, stack, target.session(), login, action);
        return ScopedValue.where(CALL, call).call(() -> handler.run(module, context, action));
    }

    /** 只接受本次处理器签发的同一对象。嵌套调用和异常退出由 ScopedValue 恢复外层作用域。 */
    private static Call activeCall(ActionContext action, PermissionSession session) {
        if (!CALL.isBound()) return null;
        var call = CALL.get();
        if (call.action != action || call.origin != current() || call.session != session
                || !session.activeOn(call.stack.getServer())) return null;
        if (call.login != null && session.login(call.origin.player) != call.login) return null;
        return call;
    }

    public static ServerPlayer activePlayer(ActionContext action, PermissionSession session) {
        var call = activeCall(action, session);
        return call == null ? null : call.origin.player;
    }

    public static PermissionResult checkPolicy(ActionContext action, CommandPolicy policy,
                                               PermissionSession session) {
        var call = activeCall(action, session);
        if (call == null) return PermissionResult.INVALID_ACTOR;
        return call.origin.check(call.stack, policy, session);
    }

    private record NativeOrigin(Source kind, CommandSourceStack initial, BaseCommandBlock block, GlobalPos position) {
        PermissionResult check(CommandSourceStack stack, CommandPolicy policy) {
            if (initial.getServer() != stack.getServer()) return PermissionResult.INVALID_ACTOR;
            if (policy.nativeLevel().isEmpty()) {
                boolean console = kind == Source.LOCAL_CONSOLE || kind == Source.RCON;
                return console && policy.allowsConsole() ? PermissionResult.ALLOW : PermissionResult.DENY;
            }
            // 不允许原生等级的策略已经拒绝方块和矿车，无需读取区块。
            if (!validBlock()) return PermissionResult.INVALID_ACTOR;
            // 26.1 中控制台调用 /function 会降低当前栈的等级。原始来源和执行栈都须达标。
            return policy.allowsNative(initial.permissions()) && policy.allowsNative(stack.permissions())
                    ? PermissionResult.ALLOW : PermissionResult.DENY;
        }

        private boolean validBlock() {
            if (block == null) return true;
            if (!block.isValid()) return false;
            if (kind == Source.COMMAND_BLOCK_MINECART) {
                return initial.getEntity() instanceof MinecartCommandBlock cart && cart.getCommandBlock() == block;
            }
            var pos = ChunkPos.containing(position.pos());
            var chunk = initial.getLevel().getChunkSource().getChunkNow(pos.x(), pos.z());
            return chunk != null && chunk.getBlockEntity(position.pos()) instanceof CommandBlockEntity entity
                    && entity.getCommandBlock() == block;
        }
    }

    private record Call(CommandOrigin origin, CommandSourceStack stack, PermissionSession session,
                        PermissionSession.Login login, Actor action) {}
    private record Actor(Source source, String moduleId, Optional<UUID> playerId, Optional<GlobalPos> blockPosition)
            implements ActionContext {}
}
