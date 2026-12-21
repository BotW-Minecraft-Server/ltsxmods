package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.management.Health;
import link.botwmcs.ltsxcore.api.management.SnapshotView.*;
import link.botwmcs.ltsxcore.api.permission.PermissionResult;
import link.botwmcs.ltsxcore.database.DatabaseManager;
import link.botwmcs.ltsxcore.management.ManagementSession;
import link.botwmcs.ltsxcore.management.ModuleReport;
import link.botwmcs.ltsxcore.module.ServerSnapshot.Measurement;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import link.botwmcs.ltsxcore.networking.NetworkMetrics;
import link.botwmcs.ltsxcore.service.ServiceTable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntSupplier;

/** 只在发布时使用的本服数据源，不保存在快照或查询结果中。 */
record SnapshotCollector(ModuleDirectory directory, ServiceTable services, ManagementSession reports,
                         PermissionSession permissions, DatabaseManager database, NetworkMetrics network, IntSupplier online)
        implements SnapshotPublisher.Source {
    private static final int CORE_METRICS = 6 + PermissionSession.Check.values().length
            * PermissionResult.Status.values().length;
    private static final int DATABASE_METRICS = 6;

    @Override
    public ServerSnapshot collect(SnapshotPublisher.Budget budget, Instant timestamp, long now, Duration uptime) {
        var state = database.state();
        boolean hasWorker = state == DatabaseState.ACTIVE || state == DatabaseState.UNAVAILABLE;
        int coreSize = CORE_METRICS + network.metricCount() + (hasWorker ? reports.moduleCount() * DATABASE_METRICS : 0);
        int serviceSize = services.descriptionSize();
        budget.plan(directory.size() + serviceSize + reports.metricCount() + coreSize);

        var bindings = services.descriptions().stream()
                .map(row -> new ServiceInfo(row.typeName(), row.providerId(), row.boundModuleIds()))
                .sorted(Comparator.comparing(ServiceInfo::providerId).thenComparing(ServiceInfo::typeName)).toList();
        int bound = bindings.stream().mapToInt(row -> row.boundModuleIds().size()).sum();
        budget.account(bindings.size() + bound);

        var modules = new ArrayList<ModuleInfo>();
        var metrics = new ArrayList<Measurement>();
        var health = new EnumMap<Health, Integer>(Health.class);
        int unmanaged = 0;
        var byId = new HashMap<String, ModuleReport>();
        reports.forEachReport(report -> {
            byId.put(report.moduleId(), report);
            for (var reading : report.metrics()) metrics.add(new Measurement(report.moduleId(), reading));
            budget.account(report.metrics().size());
        });
        for (var row : directory.descriptions()) {
            var mod = row.metadata();
            ModuleReport report = switch (mod.type()) {
                case CORE -> coreHealth(state);
                case NATIVE -> null;
                case MANAGED -> {
                    var own = byId.remove(mod.id());
                    if (own == null) throw new IllegalStateException("Missing module report");
                    if (hasWorker) addDatabase(metrics, mod.id(), database.stats(mod.id()), timestamp, now);
                    yield own;
                }
            };
            if (report == null) unmanaged++;
            else health.merge(report.health(), 1, Integer::sum);
            modules.add(new ModuleInfo(mod.id(), mod.name(), mod.version(), mod.dependencies(),
                    ModuleKind.valueOf(mod.type().name()), row.state().name(), row.startupTime(), row.readyTime(),
                    Optional.ofNullable(report).map(ModuleReport::health), report == null ? "" : report.reason()));
            budget.account(1);
        }
        if (!byId.isEmpty()) throw new IllegalStateException("Unknown module report");
        var overview = new Overview(uptime, online.getAsInt(), modules.size(), unmanaged, health,
                bindings.size(), bound, state);
        addCore(metrics, overview, timestamp, now);
        network.forEach((key, stats) -> {
            networkCounter(metrics, key, "messages", "条", "受理载荷", stats.messages());
            networkCounter(metrics, key, "bytes", "B", "受理载荷字节", stats.bytes());
            networkCounter(metrics, key, "rejected", "次", "拒绝或分发异常", stats.rejected());
            networkCounter(metrics, key, "limited", "次", "流量限制", stats.limited());
            networkCounter(metrics, key, "decode_failures", "次", "解码失败", stats.decodeFailures());
        });
        budget.account(metrics.size() - reports.metricCount());
        modules.sort(Comparator.comparing(ModuleInfo::id));
        metrics.sort(Comparator.comparing(Measurement::owner).thenComparing(m -> m.reading().definition().name()));
        return new ServerSnapshot(overview, modules, bindings, metrics);
    }

    private static ModuleReport coreHealth(DatabaseState state) {
        String reason = switch (state) {
            case CONFIG_ERROR -> "核心配置不可用";
            case UNAVAILABLE -> "数据库不可用";
            default -> "";
        };
        return new ModuleReport(LtsxCore.MOD_ID, reason.isEmpty() ? Health.HEALTHY : Health.DEGRADED, reason, List.of());
    }

    private void addCore(List<Measurement> metrics, Overview overview, Instant time, long now) {
        gauge(metrics, "server.uptime", "秒", "本服运行时长", overview.uptime().toMillis() / 1000.0, time, now);
        gauge(metrics, "server.online", "人", "在线玩家数", overview.online(), time, now);
        gauge(metrics, "server.modules", "个", "本服模块数", overview.modules(), time, now);
        gauge(metrics, "server.services", "项", "共享服务数", overview.services(), time, now);
        gauge(metrics, "server.bindings", "条", "服务绑定关系数", overview.bindings(), time, now);
        gauge(metrics, "database.active", "状态", "业务库已打开", overview.database() == DatabaseState.ACTIVE ? 1 : 0, time, now);
        for (var check : PermissionSession.Check.values()) {
            for (var status : PermissionResult.Status.values()) {
                var key = ("permissions." + check + "." + status).toLowerCase(Locale.ROOT);
                var stage = check == PermissionSession.Check.VISIBILITY ? "可见性预检" : "操作复核";
                counter(metrics, key, stage + " " + status, permissions.decisions(check, status));
            }
        }
    }

    private static void addDatabase(List<Measurement> metrics, String module, DatabaseManager.Stats stats,
                                    Instant time, long now) {
        String prefix = "database." + module + ".";
        counter(metrics, prefix + "submitted", "提交请求", stats.submitted());
        counter(metrics, prefix + "failures", "失败请求", stats.failures());
        counter(metrics, prefix + "timeouts", "超时请求", stats.timeouts());
        counter(metrics, prefix + "unknown", "结果未知", stats.unknown());
        gauge(metrics, prefix + "queued", "项", "等待执行的请求", stats.queued(), time, now);
        gauge(metrics, prefix + "outstanding", "项", "等待和执行中的请求", stats.outstanding(), time, now);
    }

    private static void networkCounter(List<Measurement> metrics, NetworkMetrics.Key key, String suffix,
                                       String unit, String description, long value) {
        var name = "network." + key.channel() + "." + suffix;
        var definition = new ModuleReport.Definition(name, unit, description);
        metrics.add(new Measurement(key.owner(), new ModuleReport.CounterValue(definition, value, false)));
    }

    private static void counter(List<Measurement> metrics, String name, String description, long value) {
        var definition = new ModuleReport.Definition(name, "次", description);
        metrics.add(new Measurement(LtsxCore.MOD_ID, new ModuleReport.CounterValue(definition, value, false)));
    }

    private static void gauge(List<Measurement> metrics, String name, String unit, String description,
                              double value, Instant time, long now) {
        var definition = new ModuleReport.Definition(name, unit, description);
        var sample = new ModuleReport.Sample(value, time, now);
        metrics.add(new Measurement(LtsxCore.MOD_ID, new ModuleReport.GaugeValue(definition, Optional.of(sample), false)));
    }
}
