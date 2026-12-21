package link.botwmcs.ltsxcore.management;

import link.botwmcs.ltsxcore.api.management.Counter;
import link.botwmcs.ltsxcore.api.management.Gauge;
import link.botwmcs.ltsxcore.api.management.Health;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.management.ReportResult;
import link.botwmcs.ltsxcore.management.ModuleReport.CounterValue;
import link.botwmcs.ltsxcore.management.ModuleReport.Definition;
import link.botwmcs.ltsxcore.management.ModuleReport.GaugeValue;
import link.botwmcs.ltsxcore.management.ModuleReport.Sample;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

import static link.botwmcs.ltsxcore.api.management.ReportResult.*;

/** 一次开服的模块上报。只有服务器线程能访问可变读数。 */
public final class ManagementSession implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/management");
    private static final int MAX_METRICS = 128;
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*");
    private static final Pattern UNIT = Pattern.compile("[\\p{L}\\p{N}%°/_-]+");
    private static final Pattern TEXT = Pattern.compile("[\\p{L}\\p{N} _(),，。（）-]+");

    private enum Phase { DECLARING, BINDING, RUNNING, CLOSED }

    // 空令牌不引用会话和读数。只以对象身份查表，不执行调用方的 equals 或 hashCode。
    private static final class CounterKey implements Counter {}
    private static final class GaugeKey implements Gauge {}

    private static final class Count {
        final Definition definition;
        long value;
        boolean incomplete;

        Count(Definition definition) {
            this.definition = definition;
        }
    }

    private static final class Current {
        final Definition definition;
        Sample lastSuccess;
        boolean failed;

        Current(Definition definition) {
            this.definition = definition;
        }
    }

    private final UUID serverId;
    private final Clock clock;
    private final LongSupplier nanos;
    private final Map<String, View> modules = new TreeMap<>();
    private volatile Thread owner = Thread.currentThread();
    private volatile Phase phase = Phase.DECLARING;
    private View callback;
    private int metricCount;

    public ManagementSession(UUID serverId) {
        this(serverId, Clock.systemUTC(), System::nanoTime);
    }

    ManagementSession(UUID serverId, Clock clock, LongSupplier nanos) {
        this.serverId = serverId;
        this.clock = clock;
        this.nanos = nanos;
    }

    public void onStart(String moduleId, Consumer<ModuleManagement> action) {
        require(Phase.DECLARING);
        var view = new View(moduleId);
        if (modules.putIfAbsent(moduleId, view) != null) throw new IllegalStateException("Duplicate management owner");
        invoke(view, () -> action.accept(view));
    }

    public void freeze() {
        require(Phase.DECLARING);
        metricCount = modules.values().stream().mapToInt(view -> view.names.size()).sum();
        phase = Phase.BINDING;
    }

    public void onReady(String moduleId, Runnable action) {
        require(Phase.BINDING);
        var view = modules.get(moduleId);
        if (view == null) throw new IllegalStateException("Missing management owner");
        invoke(view, action);
    }

    private void invoke(View view, Runnable action) {
        callback = view;
        try {
            action.run();
        } finally {
            callback = null;
        }
    }

    private void require(Phase expected) {
        if (Thread.currentThread() != owner || phase != expected || callback != null) {
            throw new IllegalStateException("Invalid management phase on server " + serverId);
        }
    }

    public void start() {
        require(Phase.BINDING);
        phase = Phase.RUNNING;
    }

    public int moduleCount() {
        require(Phase.RUNNING);
        return modules.size();
    }

    public int metricCount() {
        require(Phase.RUNNING);
        return metricCount;
    }

    /** 只供核心汇总。复制时不采样，不更新任何时间。 */
    public List<ModuleReport> reports() {
        require(Phase.RUNNING);
        return modules.values().stream().map(View::report).toList();
    }

    /** 逐模块复制，便于核心在两个模块之间检查发布预算。 */
    public void forEachReport(Consumer<ModuleReport> accept) {
        require(Phase.RUNNING);
        modules.values().forEach(view -> accept.accept(view.report()));
    }

    @Override
    public void close() {
        if (phase == Phase.CLOSED) return;
        if (Thread.currentThread() != owner) throw new IllegalStateException("Management closed off server thread");
        phase = Phase.CLOSED;
        callback = null;
        modules.values().forEach(View::clear);
        modules.clear();
        metricCount = 0;
        owner = null;
    }

    private static boolean valid(String value, int limit, Pattern pattern) {
        return value != null && value.length() <= 2 * limit && value.codePointCount(0, value.length()) <= limit
                && !value.isBlank() && value.equals(value.strip()) && pattern.matcher(value).matches();
    }

    private final class View implements ModuleManagement {
        private final String moduleId;
        private final Set<String> names = new HashSet<>();
        private final Map<Counter, Count> counters = new IdentityHashMap<>();
        private final Map<Gauge, Current> gauges = new IdentityHashMap<>();
        private final Set<String> diagnostics = ConcurrentHashMap.newKeySet();
        private Health health = Health.UNKNOWN;
        private String reason = "";

        View(String moduleId) {
            this.moduleId = moduleId;
        }

        private ReportResult access(boolean allowStartup) {
            if (phase == Phase.CLOSED) return INACTIVE;
            if (Thread.currentThread() != owner) return WRONG_THREAD;
            if (phase == Phase.RUNNING) return APPLIED;
            if (!allowStartup || callback == null) return WRONG_PHASE;
            return callback == this ? APPLIED : WRONG_MODULE;
        }

        @Override
        public ReportResult health(Health state, String reason) {
            var result = access(true);
            if (result != APPLIED) return reject(result);
            if (state == null || reason == null || !reason.isEmpty() && !valid(reason, 96, TEXT)) {
                return reject(INVALID_HEALTH);
            }
            health = state;
            this.reason = reason;
            return APPLIED;
        }

        @Override
        public Counter counter(String name, String unit, String description) {
            var count = new Count(declare(name, unit, description));
            var key = new CounterKey();
            counters.put(key, count);
            return key;
        }

        @Override
        public Gauge gauge(String name, String unit, String description) {
            var current = new Current(declare(name, unit, description));
            var key = new GaugeKey();
            gauges.put(key, current);
            return key;
        }

        private Definition declare(String name, String unit, String description) {
            var result = access(true);
            if (result == APPLIED && phase != Phase.DECLARING) result = WRONG_PHASE;
            if (result != APPLIED) {
                reject(result);
                throw new IllegalStateException(moduleId + ": metric declaration " + result);
            }
            if (!valid(name, 64, NAME)) throw invalid("INVALID_NAME");
            if (!valid(unit, 16, UNIT)) throw invalid("INVALID_UNIT");
            if (!valid(description, 96, TEXT)) throw invalid("INVALID_DESCRIPTION");
            if (names.contains(name)) throw invalid("DUPLICATE_METRIC");
            if (names.size() >= MAX_METRICS) throw invalid("METRIC_LIMIT");
            names.add(name);
            return new Definition(name, unit, description);
        }

        private IllegalArgumentException invalid(String code) {
            diagnose(code);
            return new IllegalArgumentException(moduleId + ": metric declaration " + code);
        }

        @Override
        public ReportResult add(Counter counter, long delta) {
            var result = access(false);
            if (result != APPLIED) return reject(result);
            var count = counters.get(counter);
            if (count == null) return reject(FOREIGN_HANDLE);
            if (delta < 0 || delta > Long.MAX_VALUE - count.value) {
                count.incomplete = true;
                return reject(delta < 0 ? NEGATIVE_DELTA : OVERFLOW);
            }
            count.value += delta;
            return APPLIED;
        }

        @Override
        public ReportResult set(Gauge gauge, double value) {
            var result = access(false);
            if (result != APPLIED) return reject(result);
            var current = gauges.get(gauge);
            if (current == null) return reject(FOREIGN_HANDLE);
            if (!Double.isFinite(value)) {
                current.failed = true;
                return reject(NON_FINITE);
            }
            try {
                current.lastSuccess = new Sample(value, clock.instant(), nanos.getAsLong());
                current.failed = false;
                return APPLIED;
            } catch (RuntimeException failure) {
                current.failed = true;
                return reject(CLOCK_FAILURE);
            }
        }

        @Override
        public ReportResult unavailable(Gauge gauge) {
            var result = access(false);
            if (result != APPLIED) return reject(result);
            var current = gauges.get(gauge);
            if (current == null) return reject(FOREIGN_HANDLE);
            current.failed = true;
            return APPLIED;
        }

        private ReportResult reject(ReportResult result) {
            diagnose(result.name());
            return result;
        }

        // 每个入口、每类拒绝只记一次。日志故障不能阻断业务，未经校验的文本和句柄不进入日志。
        private void diagnose(String code) {
            if (!diagnostics.add(code)) return;
            var active = Thread.currentThread() == owner ? callback : null;
            try {
                LOGGER.warn("Server {} management owner={} phase={} callback={} rejected={}",
                        serverId, moduleId, phase, active == null ? "-" : active.moduleId, code);
            } catch (RuntimeException ignored) {
                // 仍由调用方取得拒绝原因。
            }
        }

        ModuleReport report() {
            var readings = new ArrayList<ModuleReport.Reading>(names.size());
            counters.values().forEach(item -> readings.add(new CounterValue(item.definition, item.value, item.incomplete)));
            gauges.values().forEach(item -> readings.add(new GaugeValue(item.definition,
                    Optional.ofNullable(item.lastSuccess), item.failed)));
            readings.sort(Comparator.comparing(item -> item.definition().name()));
            return new ModuleReport(moduleId, health, reason, readings);
        }

        void clear() {
            names.clear();
            counters.clear();
            gauges.clear();
            reason = "";
            health = Health.UNKNOWN;
        }
    }
}
