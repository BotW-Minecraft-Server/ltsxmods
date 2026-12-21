package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.management.SnapshotView;
import link.botwmcs.ltsxcore.api.management.SnapshotView.*;
import link.botwmcs.ltsxcore.management.ModuleReport;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

/** 只保存不可变数据。单调时间留在内部，只在返回所选页时计算年龄。 */
record ServerSnapshot(Overview overview, List<ModuleInfo> modules, List<ServiceInfo> services,
                      List<Measurement> metrics) {
    ServerSnapshot {
        modules = List.copyOf(modules);
        services = List.copyOf(services);
        metrics = List.copyOf(metrics);
    }

    record Measurement(String owner, ModuleReport.Reading reading) {
        Metric present(long now, Duration lifetime) {
            var definition = reading.definition();
            Value value = switch (reading) {
                case ModuleReport.CounterValue c -> new CounterValue(c.value(), c.incomplete());
                case ModuleReport.GaugeValue g -> new GaugeValue(g.lastSuccess().map(sample -> {
                    var age = Duration.ofNanos(now - sample.nanos());
                    return new Sample(sample.value(), sample.time(), age, age.compareTo(lifetime) >= 0);
                }), g.failed());
            };
            return new Metric(owner, definition.name(), definition.unit(), definition.description(), value);
        }
    }

    SnapshotResult select(SnapshotScope scope, SnapshotResult.Metadata metadata, long now, Duration gaugeLifetime) {
        if (scope.moduleId().isPresent()) {
            var id = scope.moduleId().get();
            if (modules.stream().noneMatch(module -> module.id().equals(id))) return SnapshotResult.Failure.UNKNOWN_MODULE;
        }
        return switch (scope.view()) {
            case OVERVIEW -> new SnapshotResult.Success(metadata, overview);
            case MODULES -> page(scope, metadata, modules, ModuleInfo::id, Function.identity(), Modules::new);
            case SERVICES -> page(scope, metadata, services, ServiceInfo::providerId, Function.identity(), Services::new);
            case METRICS -> page(scope, metadata, metrics, Measurement::owner,
                    metric -> metric.present(now, gaugeLifetime), Metrics::new);
        };
    }

    private static <T, R> SnapshotResult page(SnapshotScope scope, SnapshotResult.Metadata metadata,
            List<T> sorted, Function<T, String> owner, Function<T, R> present, Function<Page<R>, SnapshotView> wrap) {
        var rows = scope.moduleId().map(id -> sorted.stream().filter(row -> id.equals(owner.apply(row))).toList())
                .orElse(sorted);
        long offset = (scope.page() - 1L) * SnapshotScope.PAGE_SIZE;
        if (offset > 0 && offset >= rows.size()) return SnapshotResult.Failure.INVALID_PAGE;
        int start = (int) offset;
        var selected = rows.subList(start, Math.min(start + SnapshotScope.PAGE_SIZE, rows.size()));
        var page = new Page<>(scope.moduleId(), scope.page(), rows.size(), selected.stream().map(present).toList());
        return new SnapshotResult.Success(metadata, wrap.apply(page));
    }
}
