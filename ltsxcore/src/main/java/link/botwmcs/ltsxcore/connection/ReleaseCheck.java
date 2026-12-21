package link.botwmcs.ltsxcore.connection;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 单次配置任务的状态。网络线程提交发行与协议应答，服务器线程检查结果。 */
final class ReleaseCheck {
    enum Result { WAITING, MATCHED, WRONG_REQUEST, WRONG_RELEASE, WRONG_PROTOCOL, TIMED_OUT }

    static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);

    private final UUID requestId = UUID.randomUUID();
    private final String expectedRelease;
    private final String expectedProtocol;
    private boolean releaseAccepted, protocolAccepted;
    private final long startedAt;
    private Result result = Result.WAITING;

    ReleaseCheck(String expectedRelease, String expectedProtocol, long startedAt) {
        this.expectedProtocol = expectedProtocol;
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
        } else if (!expectedRelease.equals(releaseId)) {
            result = Result.WRONG_RELEASE;
        } else {
            releaseAccepted = true;
            if (protocolAccepted) result = Result.MATCHED;
        }
    }

    synchronized void protocol(UUID requestId, String digest, long now) {
        if (result(now) != Result.WAITING) return;
        if (!this.requestId.equals(requestId)) result = Result.WRONG_REQUEST;
        else if (!expectedProtocol.equals(digest)) result = Result.WRONG_PROTOCOL;
        else {
            protocolAccepted = true;
            if (releaseAccepted) result = Result.MATCHED;
        }
    }

    synchronized Result result(long now) {
        if (result == Result.WAITING && now - startedAt >= TIMEOUT_NANOS) {
            result = Result.TIMED_OUT;
        }
        return result;
    }
}
