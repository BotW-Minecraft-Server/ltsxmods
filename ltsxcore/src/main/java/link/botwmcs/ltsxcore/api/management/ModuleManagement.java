package link.botwmcs.ltsxcore.api.management;

/**
 * 本服、本模块的上报入口。仅在服务器线程使用，禁止转交给其他模块。
 * 声明仅限自己的 onStart。名称为点分小写标识，同模块内唯一，最多 128 项。
 * 声明错误抛出 IllegalArgumentException，阶段或归属错误抛出 IllegalStateException。
 * 运行期更新返回结果，失败无需重做业务。说明和原因只能使用可公开的短句或固定码。
 */
public interface ModuleManagement {
    /** 自己的 onStart、onReady 及运行期可用。初始 UNKNOWN，没有补充说明时传空串。 */
    ReportResult health(Health state, String reason);

    default Counter counter(String name, String unit) {
        return counter(name, unit, "累计值");
    }

    Counter counter(String name, String unit, String description);

    default Gauge gauge(String name, String unit) {
        return gauge(name, unit, "当前值");
    }

    Gauge gauge(String name, String unit, String description);

    /** 仅运行期。初值为 0，负增量和溢出保留原值并标记本服累计不完整。 */
    ReportResult add(Counter counter, long delta);

    /** 仅运行期。有限值刷新读数与采样时间，非有限值标记采样失败。 */
    ReportResult set(Gauge gauge, double value);

    /** 仅运行期。报告采样失败，保留上次有效样本。成功标记返回 APPLIED。 */
    ReportResult unavailable(Gauge gauge);
}
