package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotResult.Failure;
import link.botwmcs.ltsxcore.api.management.SnapshotResult.Outcome;
import link.botwmcs.ltsxcore.api.management.SnapshotResult.Publication;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.permission.ModulePermissions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** 每服一份。只有服务器线程读写，成功版本和最近尝试的状态分别保存。 */
final class SnapshotPublisher implements AutoCloseable {
    static final String INSPECT_NODE = "ltsx.core.inspect";
    static final CommandPolicy INSPECT = CommandPolicy.playerAndConsole(INSPECT_NODE);
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/snapshot");
    private static final Pattern MODULE_ID = Pattern.compile("[a-z][a-z0-9_-]{0,63}");

    record Limits(int interval, int items, Duration initialBudget, Duration tickBudget,
                  Duration gaugeLifetime, Duration snapshotLifetime) {}

    private static final Limits DEFAULTS = new Limits(20, 8192, Duration.ofMillis(100),
            Duration.ofMillis(5), Duration.ofSeconds(10), Duration.ofSeconds(5));

    @FunctionalInterface
    interface Source {
        ServerSnapshot collect(Budget budget, Instant timestamp, long now, Duration uptime);
    }

    private record Version(long number, Instant generatedAt, long nanos, ServerSnapshot data) {}

    private final UUID serverId;
    private final Clock clock;
    private final LongSupplier nanos;
    private final Limits limits;
    private final long startedAt;
    private volatile Thread owner = Thread.currentThread();
    private String releaseId;
    private ModulePermissions permissions;
    private Source source;
    private int ticks;
    private Version current;
    private Publication last;

    SnapshotPublisher(UUID serverId) {
        this(serverId, Clock.systemUTC(), System::nanoTime, DEFAULTS);
    }

    SnapshotPublisher(UUID serverId, Clock clock, LongSupplier nanos, Limits limits) {
        this.serverId = serverId;
        this.clock = clock;
        this.nanos = nanos;
        this.limits = limits;
        startedAt = nanos.getAsLong();
    }

    void start(String releaseId, ModulePermissions permissions, Source source) {
        if (Thread.currentThread() != owner || this.source != null) throw new IllegalStateException("Invalid startup");
        this.releaseId = releaseId;
        this.permissions = permissions;
        this.source = source;
        publish(limits.initialBudget());
    }

    void tick() {
        if (source == null || ++ticks < limits.interval()) return;
        ticks = 0;
        publish(limits.tickBudget());
    }

    private void publish(Duration allowance) {
        var budget = new Budget(allowance.toNanos());
        long failures = last == null ? 0 : last.consecutiveFailures();
        try {
            budget.start = nanos.getAsLong();
            var time = clock.instant();
            var data = source.collect(budget, time, budget.start, Duration.ofNanos(budget.start - startedAt));
            var candidate = new Version(current == null ? 1 : Math.incrementExact(current.number()),
                    time, budget.start, Objects.requireNonNull(data));
            budget.complete();
            if (source == null) return;
            last = budget.report(Outcome.SUCCESS, 0);
            current = candidate;
        } catch (RuntimeException | LinkageError failure) {
            if (source == null) return;
            var outcome = failure instanceof Exceeded limit ? limit.outcome : Outcome.FAILED;
            last = budget.report(outcome, failures + 1);
        }
        logPublication(failures);
    }

    private void logPublication(long previousFailures) {
        try {
            boolean firstOrRecovered = last.outcome() == Outcome.SUCCESS
                    && (current.number() == 1 || previousFailures > 0);
            var log = last.consecutiveFailures() == 1 ? LOGGER.atWarn()
                    : firstOrRecovered ? LOGGER.atInfo() : LOGGER.atDebug();
            log.log("Server {} snapshot version={} outcome={} processed={} skipped={} elapsedUs={} consecutiveFailures={}",
                    serverId, current == null ? "none" : current.number(), last.outcome(), last.processed(),
                    last.skipped(), last.elapsed().toNanos() / 1000, last.consecutiveFailures());
        } catch (RuntimeException ignored) {
            // 日志故障不能改变已发布版本或打断业务 tick。
        }
    }

    SnapshotResult snapshot(ActionContext actor, SnapshotScope scope) {
        // 拒绝时连请求范围、快照是否存在以及最近的故障状态也不透露。
        if (Thread.currentThread() != owner || permissions == null || actor == null
                || !permissions.checkPolicy(actor, INSPECT).allowed()) return Failure.DENIED;
        if (scope == null || scope.view() == null || scope.moduleId() == null) return Failure.INVALID_SCOPE;
        if (scope.moduleId().isPresent() && !MODULE_ID.matcher(scope.moduleId().get()).matches()) {
            return Failure.INVALID_SCOPE;
        }
        if (scope.page() < 1) return Failure.INVALID_PAGE;
        if (scope.view() == SnapshotScope.View.OVERVIEW && (scope.moduleId().isPresent() || scope.page() != 1)) {
            return Failure.INVALID_SCOPE;
        }
        var version = current;
        if (version == null) return Failure.UNAVAILABLE;
        long now = nanos.getAsLong();
        var age = Duration.ofNanos(now - version.nanos());
        var metadata = new SnapshotResult.Metadata(serverId, releaseId, version.number(), version.generatedAt(),
                age, age.compareTo(limits.snapshotLifetime()) >= 0, last);
        return version.data().select(scope, metadata, now, limits.gaugeLifetime());
    }

    @Override
    public void close() {
        owner = null;
        source = null;
        permissions = null;
        current = null;
        last = null;
    }

    private static final class Exceeded extends RuntimeException {
        private final Outcome outcome;

        private Exceeded(Outcome outcome) {
            this.outcome = outcome;
        }
    }

    /** 在分配列表前核对条目上限，各阶段之间及替换版本前再次检查时限。 */
    final class Budget {
        private final long allowance;
        private long start;
        private long elapsed;
        private int planned;
        private int processed;

        private Budget(long allowance) {
            this.allowance = allowance;
        }

        void plan(int size) {
            planned = size;
            if (size < 0 || size > limits.items()) throw new Exceeded(Outcome.ENTRY_LIMIT);
            account(0);
        }

        void account(int count) {
            processed += count;
            elapsed = nanos.getAsLong() - start;
            if (elapsed >= allowance) throw new Exceeded(Outcome.TIME_LIMIT);
        }

        private void complete() {
            account(0);
            if (processed != planned) throw new IllegalStateException("Incomplete snapshot");
        }

        private Publication report(Outcome outcome, long failures) {
            if (outcome != Outcome.SUCCESS) {
                try {
                    elapsed = nanos.getAsLong() - start;
                } catch (RuntimeException ignored) {
                    // 计时器本身异常时沿用最后一次成功检查的耗时。
                }
            }
            return new Publication(outcome, processed, Math.max(0, planned - processed),
                    Duration.ofNanos(elapsed), failures);
        }
    }
}
