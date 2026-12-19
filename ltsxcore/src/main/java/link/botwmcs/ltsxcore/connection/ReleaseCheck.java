package link.botwmcs.ltsxcore.connection;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 单次配置任务的状态。网络线程只提交一次应答，服务器线程检查结果。 */
final class ReleaseCheck {
    enum Result { WAITING, MATCHED, WRONG_REQUEST, WRONG_RELEASE, TIMED_OUT }

    static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);

    private final UUID requestId = UUID.randomUUID();
    private final String expectedRelease;
    private final long startedAt;
    private Result result = Result.WAITING;

    ReleaseCheck(String expectedRelease, long startedAt) {
        this.expectedRelease = expectedRelease;
        this.startedAt = startedAt;
    }

    UUID requestId() {
        return requestId;
    }

    synchronized void reply(UUID requestId, String releaseId, long now) {
        if (result(now) != Result.WAITING) {
            return;
        }
        if (!this.requestId.equals(requestId)) {
            result = Result.WRONG_REQUEST;
        } else {
            result = expectedRelease.equals(releaseId) ? Result.MATCHED : Result.WRONG_RELEASE;
        }
    }

    synchronized Result result(long now) {
        if (result == Result.WAITING && now - startedAt >= TIMEOUT_NANOS) {
            result = Result.TIMED_OUT;
        }
        return result;
    }
}
