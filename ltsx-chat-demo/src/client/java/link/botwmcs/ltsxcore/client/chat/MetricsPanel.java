package link.botwmcs.ltsxcore.client.chat;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.util.ARGB;
import static link.botwmcs.ltsxcore.client.chat.Tui.*;

final class MetricsPanel {
    private Metrics.Kind metric = Metrics.Kind.FPS;
    private boolean labels = true;
    private boolean chart = true;

    void draw(Tui ui, Rect panel, Metrics data) {
        panel.paint(ui.g, ARGB.black(0.8F));
        ui.g.fill(panel.x(), panel.y(), panel.right(), panel.y() + 1, DARK_GRAY);
        String unit = switch (metric) {
            case FPS -> "FPS";
            case HEAP -> "MiB";
            case TICK -> "ms/tick";
        };
        int x = panel.x() + 8;
        int top = panel.y() + 8;
        ui.label(x, top, switch (metric) {
            case FPS -> "客户端帧率";
            case HEAP -> "堆内存用量";
            case TICK -> "服务端每刻耗时";
        }, color(ChatFormatting.AQUA));
        String summary = data.summary();
        ui.label(panel.right() - 9 - ui.font.width(summary), top, summary, WHITE);
        if (data.samples.isEmpty()) return;
        int left = panel.x() + 34;
        int right = panel.right() - 9;
        int base = panel.end() - 19;
        int h = base - top - 23;
        if (h < 12) return;
        if (!chart) {
            ui.label(x, top + 20, "时间             帧率            堆内存          每刻耗时", GRAY);
            int i = 0;
            for (var it = data.samples.descendingIterator(); it.hasNext() && top + 44 + i * (ui.font.lineHeight + 2) < panel.end(); i++) {
                var s = it.next();
                int y = top + 34 + i * (ui.font.lineHeight + 2);
                ui.label(x, y, i == 0 ? "现在" : "-" + (i / 2.0) + "s", GRAY);
                ui.label(x + 68, y, s.fps() + " FPS", color(ChatFormatting.AQUA));
                ui.label(x + 139, y, s.heapMiB() + " MiB", WHITE);
                ui.label(x + 215, y, String.format(Locale.ROOT, "%.1f ms", s.mspt()), GOLD);
            }
            return;
        }
        double max = data.samples.stream().mapToDouble(s -> s.value(metric)).max().orElse(1);
        double step = metric == Metrics.Kind.FPS ? 10 : metric == Metrics.Kind.HEAP ? 128 : 1;
        double scale = Math.max(step, Math.ceil(max / step) * step);
        for (int i = 0; i <= 4; i++) {
            int y = base - i * h / 4;
            ui.g.fill(left, y, right, y + 1, i == 0 ? GRAY : DARK_GRAY);
            if (i % 2 == 0) {
                String n = Integer.toString((int)Math.round(scale * i / 4));
                ui.label(left - ui.font.width(n) - 5, y - 4, n, GRAY);
            }
        }
        int index = Metrics.CAPACITY - data.samples.size();
        String hovered = null;
        for (var s : data.samples) {
            int bx = left + index * (right - left) / Metrics.CAPACITY + 1;
            int end = left + (index + 1) * (right - left) / Metrics.CAPACITY - 1;
            int by = base - Math.max(1, (int)Math.round(s.value(metric) * h / scale));
            boolean hit = ui.mx >= bx && ui.mx < end && ui.my >= by && ui.my < base;
            ui.g.fill(bx, by, end, base, hit ? GOLD : ARGB.color(0.8F, color(ChatFormatting.DARK_AQUA)));
            ui.g.fill(bx, by, end, by + 1, hit ? WHITE : color(ChatFormatting.AQUA));
            if (hit || labels && index % 8 == 7) {
                String value = metric == Metrics.Kind.TICK
                        ? String.format(Locale.ROOT, "%.1f", s.mspt()) : Integer.toString((int)s.value(metric));
                if (hit) hovered = value + " " + unit;
                if (labels) ui.label(Math.min(bx - 1, right - ui.font.width(value)), by - 10, value, hit ? GOLD : WHITE);
            }
            index++;
        }
        ui.label(left, base + 5, "-16s", GRAY);
        ui.label(right - ui.font.width("现在"), base + 5, "现在", GRAY);
        String caption = hovered == null ? "每 0.5 秒采样一次" : hovered;
        ui.label((left + right - ui.font.width(caption)) / 2, base + 5, caption, hovered == null ? GRAY : GOLD);
    }

    void footer(Tui ui, Rect r, Runnable back) {
        int cy = r.y() + BAND / 2;
        int right = ui.rightButton(r.right() - 5, cy, "性能指标", false, () -> {
            metric = Metrics.Kind.values()[(metric.ordinal() + 1) % Metrics.Kind.values().length];
            chart = true;
        });
        right = ui.rightButton(right, cy, labels ? "隐藏数值" : "显示数值", labels, () -> labels = !labels);
        right = ui.rightButton(right, cy, chart ? "数值表" : "柱状图", false, () -> chart = !chart);
        right = ui.rightButton(right, cy, "返回", false, back);
        if (right > 88) ui.label(r.x() + 7, cy - 4, "LTSX 性能面板", WHITE);
    }
}
