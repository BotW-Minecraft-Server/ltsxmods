package link.botwmcs.ltsxcore.api.command;

import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;

import java.util.Objects;
import java.util.Optional;

/** 玩家始终查已声明的 LP 节点。非玩家可单独开放给两种控制台，或按原生命令等级开放。 */
public final class CommandPolicy {
    private final Optional<String> playerNode;
    private final boolean allowsConsole;
    private final Permission.HasCommandLevel nativeRequirement;

    private CommandPolicy(Optional<String> playerNode, boolean allowsConsole, Permission.HasCommandLevel nativeRequirement) {
        this.playerNode = playerNode;
        this.allowsConsole = allowsConsole;
        this.nativeRequirement = nativeRequirement;
    }

    public static CommandPolicy player(String node) {
        return new CommandPolicy(required(node), false, null);
    }

    public static CommandPolicy playerAndConsole(String node) {
        return new CommandPolicy(required(node), true, null);
    }

    public static CommandPolicy console() {
        return new CommandPolicy(Optional.empty(), true, null);
    }

    /** 玩家查 node。控制台、命令方块、自动函数等非玩家来源检查 minimum。 */
    public static CommandPolicy playerAndNative(String node, PermissionLevel minimum) {
        return new CommandPolicy(required(node), true, requirement(minimum));
    }

    /** 仅允许达到指定原生等级的非玩家来源。玩家即使拥有 OP 也不能执行。 */
    public static CommandPolicy nativeOnly(PermissionLevel minimum) {
        return new CommandPolicy(Optional.empty(), true, requirement(minimum));
    }

    private static Permission.HasCommandLevel requirement(PermissionLevel level) {
        return new Permission.HasCommandLevel(Objects.requireNonNull(level, "Missing native permission level"));
    }

    private static Optional<String> required(String node) {
        if (node == null || node.isBlank()) throw new IllegalArgumentException("Missing player permission node");
        return Optional.of(node);
    }

    public Optional<String> playerNode() {
        return playerNode;
    }

    public boolean allowsConsole() {
        return allowsConsole;
    }

    public Optional<PermissionLevel> nativeLevel() {
        return Optional.ofNullable(nativeRequirement).map(Permission.HasCommandLevel::level);
    }

    /** 只测试原生等级，不能代替运行时来源校验或玩家授权。 */
    public boolean allowsNative(PermissionSet permissions) {
        return nativeRequirement != null && permissions.hasPermission(nativeRequirement);
    }
}
