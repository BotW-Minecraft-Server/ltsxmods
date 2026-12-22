package link.botwmcs.ltsxcore.api.permission;

/** 仅在本模块的声明回调内登记权限节点。登记不会授予任何玩家或组权限。 */
@FunctionalInterface
public interface PermissionRegistration {
    void register(String node, String description);
}
