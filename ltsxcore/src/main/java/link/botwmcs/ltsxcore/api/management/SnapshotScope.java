package link.botwmcs.ltsxcore.api.management;

import java.util.Optional;

/** 固定视图。列表可按模块筛选，页码从 1 开始。概览只支持整服首页。 */
public record SnapshotScope(View view, Optional<String> moduleId, int page) {
    public enum View { OVERVIEW, MODULES, SERVICES, METRICS }
    public static final int PAGE_SIZE = 20;

    public SnapshotScope(View view) {
        this(view, Optional.empty(), 1);
    }
}
