package link.botwmcs.ltsxcore.client.chat;

import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import static link.botwmcs.ltsxcore.client.chat.Tui.*;

/** One indivisible chat row, with a fixed height even after the user responds. */
record RequestCard(Kind kind, Component title, Component detail, Response response) {
    enum Kind { TELEPORT, TRADE }
    enum Response { PENDING, ACCEPTED, DECLINED }

    static RequestCard teleport(String sender) {
        return new RequestCard(Kind.TELEPORT, Component.literal(sender + " 向您发起传送请求"),
                Component.empty(), Response.PENDING);
    }

    static RequestCard trade(String sender, String recipient, int amount) {
        return new RequestCard(Kind.TRADE, Component.literal(sender + " 向您请求交易"),
                Component.literal(sender + " -> " + recipient + " [" + amount + "$]"), Response.PENDING);
    }

    RequestCard answered(Response result) {
        return new RequestCard(kind, title, detail, result);
    }

    int height(int lineHeight) {
        // Keep the title and controls inside the visible bevel of each vanilla sprite.
        return kind == Kind.TRADE ? Math.max(45, 4 * lineHeight) : Math.max(36, 3 * lineHeight);
    }

    Rect draw(Tui ui, Rect band, Consumer<Response> answer) {
        boolean trade = kind == Kind.TRADE;
        Font font = ui.font;
        int textWidth = Math.max(font.width(title), font.width(detail));
        int width = Math.min(band.w() - 12, Math.max(168, textWidth + 26));
        Rect box = new Rect(band.x() + 4, band.y(), width, band.h());
        if (trade) VanillaPanel.trade(ui.g, box, ui.opacity());
        else VanillaPanel.popup(ui.g, box, ui.opacity());

        int cx = box.x() + box.w() / 2;
        int step = font.lineHeight + 2;
        int y = box.y() + (box.h() - step * (trade ? 3 : 2)) / 2;
        ui.g.text(font, title, cx - font.width(title) / 2, y, ui.tint(trade ? BLACK : WHITE), !trade);
        y += step;
        if (trade) {
            ui.g.text(font, detail, cx - font.width(detail) / 2, y, ui.tint(BLACK), false);
            y += step;
        }
        int cy = y + step / 2;
        String accept = trade ? "接受" : "确认";
        if (response == Response.PENDING) {
            int buttonWidth = Math.max(40, Math.max(ui.measure(accept), ui.measure("拒绝")) + 4);
            int gap = trade ? 24 : GAP;
            int left = cx - (2 * buttonWidth + gap) / 2;
            ui.badge(kind.name() + ".yes", left, cy, buttonWidth, accept, Badge.YES,
                    () -> answer.accept(Response.ACCEPTED));
            ui.badge(kind.name() + ".no", left + buttonWidth + gap, cy, buttonWidth, "拒绝", Badge.NO,
                    () -> answer.accept(Response.DECLINED));
        } else {
            boolean accepted = response == Response.ACCEPTED;
            String result = accepted ? "已" + accept : "已拒绝";
            int color = trade ? BLACK : (accepted ? Badge.YES : Badge.NO).fill();
            ui.g.text(font, result, cx - font.width(result) / 2, cy - font.lineHeight / 2, ui.tint(color), false);
        }
        return box;
    }
}
