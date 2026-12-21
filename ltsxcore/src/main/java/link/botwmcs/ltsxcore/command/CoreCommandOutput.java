package link.botwmcs.ltsxcore.command;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import link.botwmcs.ltsxcore.api.management.Health;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import net.minecraft.ChatFormatting;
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
        if (result.view() instanceof Overview overview) out.status(overview);
        else throw new IllegalArgumentException("Expected overview");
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
}
