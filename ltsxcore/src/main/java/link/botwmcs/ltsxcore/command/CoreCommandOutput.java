package link.botwmcs.ltsxcore.command;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import link.botwmcs.ltsxcore.api.management.Health;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import static net.minecraft.ChatFormatting.*;
import static link.botwmcs.ltsxcore.api.management.SnapshotView.*;

/** 只格式化已授权的结果。各字段用字面组件拼接，不解析数据中的格式码或命令。 */
public final class CoreCommandOutput {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
            .withZone(ZoneId.systemDefault());
    private static final String RULE = "========================";

    private final MutableComponent output = Component.empty();
    private final boolean player;
    private final SnapshotResult.Metadata metadata;
    private String metricOwner;

    private CoreCommandOutput(SnapshotResult.Metadata metadata, boolean player) {
        this.metadata = metadata;
        this.player = player;
    }

    public static Component error(SnapshotResult.Failure failure) {
        return text(switch (failure) {
            case DENIED -> "无权查询本服管理信息";
            case UNAVAILABLE -> "管理快照暂不可用";
            case INVALID_SCOPE -> "无效的查询范围";
            case UNKNOWN_MODULE -> "未找到指定模块";
            case INVALID_PAGE -> "页码超出范围";
        }, RED);
    }

    public static Component format(SnapshotResult.Success result, boolean player) {
        var out = new CoreCommandOutput(result.metadata(), player);
        switch (result.view()) {
            case Overview overview -> out.status(overview);
            case Modules modules -> out.list("模块目录", "modules", modules.page(), out::module);
            case Services services -> out.list("服务注册表", "services", services.page(), out::service);
            case Metrics metrics -> out.list("运行指标", "metrics", metrics.page(), out::metric);
        }
        return out.output;
    }

    private static MutableComponent text(String value, ChatFormatting color) {
        return Component.literal(value).withStyle(color);
    }

    private void line(Component value) {
        if (!output.getSiblings().isEmpty()) output.append("\n");
        output.append(value);
    }

    private void field(String name, String value, ChatFormatting color) {
        line(Component.empty().append(name + "：").append(text(value, color)));
    }

    private void detail(MutableComponent label, String information) {
        if (player) {
            label.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(information))));
        }
        line(label);
        if (!player) line(text(information, GRAY));
    }

    private void header(String title) {
        var last = metadata.lastPublication();
        detail(text("LTSX Core - " + title, WHITE), "本服标识：" + metadata.serverId()
                + "\n生成时间：" + TIME.format(metadata.generatedAt()) + " · v" + metadata.version()
                + "\n最近发布：" + last.outcome() + " · " + metadata.age().toMillis() + " ms 前生成");
        line(text(RULE, WHITE));
        if (last.outcome() != SnapshotResult.Outcome.SUCCESS) {
            line(text("发布异常 " + last.outcome() + " · 当前展示最近成功版本", RED));
        }
        if (metadata.expired()) line(text("快照已过期 · " + metadata.age().toSeconds() + " 秒前生成", YELLOW));
    }

    private static ChatFormatting color(Health health) {
        return switch (health) {
            case HEALTHY -> DARK_GREEN;
            case DEGRADED -> YELLOW;
            case FAILED -> RED;
            case UNKNOWN -> GRAY;
        };
    }

    private static String label(Health health) {
        return switch (health) {
            case HEALTHY -> "正常";
            case DEGRADED -> "降级";
            case FAILED -> "故障";
            case UNKNOWN -> "未知";
        };
    }

    private void status(Overview view) {
        header("服务器状态");
        String release = metadata.releaseId();
        if (player && release.length() > 16) {
            line(Component.empty().append("发行版本：").append(text(release.substring(0, 16) + "…", YELLOW)
                    .withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(Component.literal(release))))));
        } else field("发行版本", release, YELLOW);
        Duration time = view.uptime();
        field("运行时间", time.toDays() + "天 " + time.toHoursPart() + "小时 " + time.toMinutesPart() + "分钟", YELLOW);
        field("在线玩家", Integer.toString(view.online()), YELLOW);
        field("模块数量", Integer.toString(view.modules()), YELLOW);
        var summary = Component.empty().append("模块健康：");
        for (var health : new Health[]{Health.HEALTHY, Health.DEGRADED, Health.FAILED, Health.UNKNOWN}) {
            summary.append(text(view.health().getOrDefault(health, 0) + " " + label(health) + " ", color(health)));
        }
        line(summary.append(text(view.unmanaged() + " 未接入", GRAY)));
        field("服务数量", Integer.toString(view.services()), YELLOW);
        field("绑定关系", Integer.toString(view.bindings()), YELLOW);
        field("数据库状态", view.database().name(), switch (view.database()) {
            case ACTIVE -> DARK_GREEN;
            case DISABLED, IDLE -> GRAY;
            case CONFIG_ERROR, UNAVAILABLE -> RED;
        });
        if (!metadata.expired() && metadata.lastPublication().outcome() == SnapshotResult.Outcome.SUCCESS) {
            field("快照状态", "正常", DARK_GREEN);
        }
        line(text(RULE, WHITE));
        line(Component.literal(TIME.format(metadata.generatedAt()) + " · v" + metadata.version()));
    }

    private <T> void list(String title, String path, Page<T> page, Consumer<T> row) {
        header(title);
        page.moduleId().ifPresent(id -> field("筛选模块", id, YELLOW));
        if (page.rows().isEmpty()) line(text("暂无记录", GRAY));
        for (int i = 0; i < page.rows().size(); i++) {
            if (i != 0) line(Component.empty());
            row.accept(page.rows().get(i));
        }
        line(text(RULE, WHITE));
        int pages = Math.max(1, Math.ceilDiv(page.total(), SnapshotScope.PAGE_SIZE));
        int current = page.number();
        String prefix = "/ltsx core " + path + page.moduleId().map(id -> " module " + id).orElse("") + " page ";
        var footer = Component.empty();
        if (current > 1) footer.append(navigation("上一页", prefix + (current - 1))).append(" ");
        footer.append("第 " + current + " / " + pages + " 页 · 共 " + page.total() + " 项 · v" + metadata.version());
        if (current < pages) footer.append(" ").append(navigation("下一页", prefix + (current + 1)));
        line(footer);
    }

    private Component navigation(String name, String command) {
        if (!player) return Component.literal("[" + name + " " + command + "]");
        return text("[" + name + "]", YELLOW).withStyle(style -> style
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }

    private static MutableComponent bullet(String name, ChatFormatting color) {
        return Component.empty().append(text("● ", color)).append(name);
    }

    private void module(ModuleInfo row) {
        var health = row.health().orElse(Health.UNKNOWN);
        var name = bullet(row.id(), health == Health.HEALTHY ? GREEN : color(health))
                .append(" - ").append(text(row.version(), YELLOW));
        String kind = switch (row.kind()) {
            case CORE -> "核心";
            case MANAGED -> "托管模块";
            case NATIVE -> "原生模组";
        };
        String info = row.name() + " · " + kind + "\n直接依赖：" + joined(row.dependencies())
                + row.startupTime().map(t -> "\n" + (row.kind() == ModuleKind.CORE ? "准备" : "启动")
                        + "耗时：" + t.toNanos() / 1000 + " μs").orElse("")
                + row.readyTime().map(t -> "\n就绪耗时：" + t.toNanos() / 1000 + " μs").orElse("");
        detail(name, info);
        line(Component.empty().append("运行状态：")
                .append(text(row.lifecycle(), "RUNNING".equals(row.lifecycle()) ? DARK_GREEN : GRAY))
                .append(" ｜ ").append(text(row.health().map(CoreCommandOutput::label).orElse("未接入管理"), color(health))));
        if (!row.reason().isEmpty()) field("原因", row.reason(), color(health));
    }

    private static String joined(List<String> ids) {
        return ids.isEmpty() ? "无" : String.join(", ", ids);
    }

    private void service(ServiceInfo row) {
        String type = row.typeName();
        detail(bullet(type.substring(type.lastIndexOf('.') + 1), GREEN), "类型：" + type);
        field("提供模块", row.providerId(), YELLOW);
        field("绑定模块", joined(row.boundModuleIds()), row.boundModuleIds().isEmpty() ? GRAY : YELLOW);
    }

    private void metric(Metric row) {
        if (!row.moduleId().equals(metricOwner)) {
            metricOwner = row.moduleId();
            line(text(metricOwner, YELLOW));
            line(Component.empty());
        }
        switch (row.value()) {
            case CounterValue counter -> {
                line(bullet(row.name(), counter.incomplete() ? YELLOW : GREEN));
                field(row.description(), counter.value() + " " + row.unit(), YELLOW);
                field("统计类型", counter.incomplete() ? "本服累计 · 结果可能不完整" : "本服累计",
                        counter.incomplete() ? YELLOW : GRAY);
            }
            case GaugeValue gauge -> {
                var sample = gauge.lastSuccess();
                boolean expired = sample.map(Sample::expired).orElse(false);
                line(bullet(row.name(), gauge.failed() ? RED : expired ? YELLOW : sample.isEmpty() ? GRAY : GREEN));
                if (sample.isEmpty()) {
                    field(row.description() + "（" + row.unit() + "）", "暂无样本", GRAY);
                    field("采样状态", gauge.failed() ? "采样失败" : "未采样", gauge.failed() ? RED : GRAY);
                    return;
                }
                var last = sample.get();
                String value = Double.toString(last.value());
                if (value.endsWith(".0")) value = value.substring(0, value.length() - 2);
                field(row.description(), (gauge.failed() ? "上次有效值 " : "") + value + " " + row.unit(), YELLOW);
                var status = Component.empty().append("采样状态：");
                if (gauge.failed()) status.append(text("采样失败", RED));
                if (expired) status.append(text(gauge.failed() ? " · 已过期" : "已过期", YELLOW));
                if (!expired && !gauge.failed()) status.append(text("正常", DARK_GREEN));
                status.append(" ｜ ").append(text(last.age().toMillis() + " ms 前", GRAY));
                detail(status, "最后有效采样：" + TIME.format(last.time()));
            }
        }
    }
}
