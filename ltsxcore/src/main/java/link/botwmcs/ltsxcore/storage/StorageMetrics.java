package link.botwmcs.ltsxcore.storage;

import link.botwmcs.ltsxcore.api.management.Counter;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;
import link.botwmcs.ltsxcore.api.storage.StorageResult.Status;

final class StorageMetrics {
    private final ModuleManagement reports;
    private final int count;
    private final Counter definitions, initialized, updates, migrations, elapsed;
    private final Counter decodeErrors, encodeErrors, migrationErrors, invalidValues;

    StorageMetrics(ModuleManagement reports, StorageScope scope, int count) {
        this.reports = reports;
        this.count = count;
        String prefix = "storage." + scope.key + ".";
        definitions = reports.counter(prefix + "registered", "项", "本服已登记定义");
        initialized = reports.counter(prefix + "initializations_total", "次", "首次创建");
        updates = reports.counter(prefix + "updates_total", "次", "内存修改与移除");
        migrations = reports.counter(prefix + "migrations_total", "次", "迁移成功");
        elapsed = reports.counter(prefix + "migration_nanos_total", "ns", "迁移累计耗时");
        decodeErrors = reports.counter(prefix + "decode_errors_total", "次", "读取与解码失败");
        encodeErrors = reports.counter(prefix + "encode_errors_total", "次", "编码失败");
        migrationErrors = reports.counter(prefix + "migration_errors_total", "次", "迁移失败");
        invalidValues = reports.counter(prefix + "invalid_total", "次", "业务校验失败");
    }

    void start() { reports.add(definitions, count); }
    void initialized() { reports.add(initialized, 1); }
    void updated() { reports.add(updates, 1); }
    void migrated(long nanos, boolean success) {
        reports.add(elapsed, Math.max(0, nanos));
        reports.add(success ? migrations : migrationErrors, 1);
    }

    void failed(Status status) {
        switch (status) {
            case DECODE_FAILED, CORRUPT, NEWER_VERSION -> reports.add(decodeErrors, 1);
            case ENCODE_FAILED -> reports.add(encodeErrors, 1);
            case INVALID_VALUE -> reports.add(invalidValues, 1);
            default -> { }
        }
    }
}
