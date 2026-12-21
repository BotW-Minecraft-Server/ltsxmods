package link.botwmcs.ltsxcore.api.management;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 本次授权范围内的只读值。年龄和过期标志以本次查询时刻为准。 */
public sealed interface SnapshotView {
    enum DatabaseState { CONFIG_ERROR, DISABLED, IDLE, ACTIVE, UNAVAILABLE }
    enum ModuleKind { CORE, MANAGED, NATIVE }

    record Overview(Duration uptime, int online, int modules, int unmanaged, Map<Health, Integer> health,
                    int services, int bindings, DatabaseState database) implements SnapshotView {
        public Overview {
            health = Map.copyOf(health);
        }
    }

    record Modules(Page<ModuleInfo> page) implements SnapshotView {}
    record Services(Page<ServiceInfo> page) implements SnapshotView {}
    record Metrics(Page<Metric> page) implements SnapshotView {}

    /** total 为筛选后、分页前的总行数。 */
    record Page<T>(Optional<String> moduleId, int number, int total, List<T> rows) {
        public Page {
            rows = List.copyOf(rows);
        }
    }

    /** 纯原生模组没有业务健康与回调耗时。核心的 startupTime 表示本服准备耗时。 */
    record ModuleInfo(String id, String name, String version, List<String> dependencies, ModuleKind kind,
                      String lifecycle, Optional<Duration> startupTime, Optional<Duration> readyTime,
                      Optional<Health> health, String reason) {
        public ModuleInfo {
            dependencies = List.copyOf(dependencies);
        }
    }

    record ServiceInfo(String typeName, String providerId, List<String> boundModuleIds) {
        public ServiceInfo {
            boundModuleIds = List.copyOf(boundModuleIds);
        }
    }

    record Metric(String moduleId, String name, String unit, String description, Value value) {}

    sealed interface Value permits CounterValue, GaugeValue {}
    record CounterValue(long value, boolean incomplete) implements Value {}

    /** failed 表示最近采样失败，旧值仅供辨认。空样本和有效的零值有不同的表示。 */
    record GaugeValue(Optional<Sample> lastSuccess, boolean failed) implements Value {}
    record Sample(double value, Instant time, Duration age, boolean expired) {}
}
