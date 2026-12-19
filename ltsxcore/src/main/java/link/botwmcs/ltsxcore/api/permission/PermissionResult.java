package link.botwmcs.ltsxcore.api.permission;

import java.util.Optional;

/** 只有 ALLOW 可以放行。UNDEFINED 是有效查询没有配置结果，UNAVAILABLE 表示无法完成查询。 */
public record PermissionResult(Status status, Optional<Reason> reason) {
    public enum Status { ALLOW, DENY, UNDEFINED, UNAVAILABLE }
    public enum Reason { INVALID_ACTOR, AUTH_UNAVAILABLE }

    public static final PermissionResult ALLOW = new PermissionResult(Status.ALLOW, Optional.empty());
    public static final PermissionResult DENY = new PermissionResult(Status.DENY, Optional.empty());
    public static final PermissionResult UNDEFINED = new PermissionResult(Status.UNDEFINED, Optional.empty());
    public static final PermissionResult INVALID_ACTOR =
            new PermissionResult(Status.UNAVAILABLE, Optional.of(Reason.INVALID_ACTOR));
    public static final PermissionResult AUTH_UNAVAILABLE =
            new PermissionResult(Status.UNAVAILABLE, Optional.of(Reason.AUTH_UNAVAILABLE));

    public PermissionResult {
        if (status == null || reason == null || (status == Status.UNAVAILABLE) != reason.isPresent()) {
            throw new IllegalArgumentException("Only UNAVAILABLE requires a reason");
        }
    }

    public boolean allowed() {
        return status == Status.ALLOW;
    }
}
