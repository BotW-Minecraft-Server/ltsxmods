package link.botwmcs.ltsxcore.management;

import link.botwmcs.ltsxcore.api.management.Health;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 核心汇总用的值副本，不包含模块、更新句柄或回调。 */
public record ModuleReport(String moduleId, Health health, String reason, List<Reading> metrics) {
    public ModuleReport {
        metrics = List.copyOf(metrics);
    }

    public record Definition(String name, String unit, String description) {}

    public sealed interface Reading permits CounterValue, GaugeValue {
        Definition definition();
    }

    public record CounterValue(Definition definition, long value, boolean incomplete) implements Reading {}

    /** 单调时间用于计算年龄，墙钟时间只用于展示。 */
    public record Sample(double value, Instant time, long nanos) {}

    public record GaugeValue(Definition definition, Optional<Sample> lastSuccess, boolean failed) implements Reading {}
}
