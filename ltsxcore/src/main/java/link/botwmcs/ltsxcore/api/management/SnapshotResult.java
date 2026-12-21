package link.botwmcs.ltsxcore.api.management;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** 拒绝时不携带版本、目录、页数或发布状态。只有成功读取才返回所请求的一个视图。 */
public sealed interface SnapshotResult {
    enum Failure implements SnapshotResult { DENIED, UNAVAILABLE, INVALID_SCOPE, UNKNOWN_MODULE, INVALID_PAGE }

    enum Outcome { SUCCESS, ENTRY_LIMIT, TIME_LIMIT, FAILED }

    /** 最近一次发布尝试，独立于最近成功版本。 */
    record Publication(Outcome outcome, int processed, int skipped, Duration elapsed, long consecutiveFailures) {}

    record Metadata(UUID serverId, String releaseId, long version, Instant generatedAt, Duration age,
                    boolean expired, Publication lastPublication) {}

    record Success(Metadata metadata, SnapshotView view) implements SnapshotResult {}
}
