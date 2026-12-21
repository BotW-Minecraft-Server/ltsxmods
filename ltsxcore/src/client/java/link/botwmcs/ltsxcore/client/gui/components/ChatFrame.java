package link.botwmcs.ltsxcore.client.gui.components;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.ArrayList;
import java.util.List;
import link.botwmcs.ltsxcore.client.api.chat.ChatClickContext;
import link.botwmcs.ltsxcore.client.api.chat.ChatRenderContext;
import link.botwmcs.ltsxcore.client.chat.ClientChatSession;
import link.botwmcs.ltsxcore.client.mixin.ChatComponentAccess;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.ChatComponent.DisplayMode;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

/** Geometry shared by HUD drawing, vanilla text picking and local card clicks. */
final class ChatFrame {
    private static final int LEFT = -4;
    private static final int RIGHT_PADDING = 8;

    private static int contentWidth(int chatWidth, float scale) {
        return Mth.ceil(chatWidth / scale);
    }

    static float backgroundWidth(int chatWidth, float scale) {
        return (contentWidth(chatWidth, scale) + RIGHT_PADDING - LEFT) * scale;
    }

    private record Visible(ChatHistory.Placed row, int y, float fade) {
        int end() { return y + row.layout().height(); }
    }
    private record Prompt(int y, int height, int textY, float opacity, FormattedCharSequence text) {}

    private final List<Visible> visible = new ArrayList<>();
    private final List<Prompt> prompts = new ArrayList<>();
    private final float scale;
    private final int width;
    private final int bottom;
    private final int top;
    private final int total;
    private final int offset;
    private final boolean focused;
    private final boolean unread;
    private final ChatHistory.Metrics metrics;

    ChatFrame(float scale, int chatWidth, int screenHeight, int viewport, ChatHistory.Metrics metrics,
              ChatHistory history, List<ChatHistory.Placed> rows, DisplayMode mode, int ticks, long queued) {
        this.metrics = metrics;
        this.scale = scale;
        width = contentWidth(chatWidth, scale);
        bottom = Mth.floor((screenHeight - 40) / scale);
        top = bottom - viewport;
        total = history.totalHeight();
        offset = history.offset();
        unread = history.unread();
        focused = mode.foreground;
        int firstY = bottom;
        for (var row : rows) {
            int y = bottom + offset - row.top();
            if (y >= bottom) continue;
            if (y + row.layout().height() <= top) break;
            float fade = focused ? 1 : Mth.clamp((200 - (ticks - row.time())) / 20.0F, 0, 1);
            if (fade <= 0) break;
            visible.add(new Visible(row, y, fade * fade));
            firstY = Math.max(y, top);
        }
        if (queued > 0) {
            var text = Component.translatable("chat.queue", queued).setStyle(ChatComponentAccess.queueStyle());
            prompts.add(new Prompt(bottom, 9, bottom + 1, 0.5F, text.getVisualOrderText()));
        }
        if (mode.showRestrictedPrompt) {
            var text = ChatComponentAccess.restricted();
            var message = metrics.font().width(text) > width
                    ? ComponentRenderUtils.clipText(ChatComponentAccess.restrictedWithHover(), metrics.font(), width)
                    : text.getVisualOrderText();
            prompts.add(new Prompt(firstY - metrics.lineHeight(), metrics.lineHeight(),
                    firstY - metrics.baseline() - 1, 1, message));
        }
    }

    void draw(GuiGraphicsExtractor g, Font font, int mx, int my, boolean insertion, float opacity, float background) {
        if (visible.isEmpty() && prompts.isEmpty()) return;
        g.pose().pushMatrix();
        try {
            g.pose().scale(scale, scale).translate(4, 0);
            for (Visible v : visible) {
                g.fill(LEFT, Math.max(top, v.y), width + RIGHT_PADDING, Math.min(bottom, v.end()),
                        ARGB.black(background * v.fade));
                g.pose().pushMatrix();
                g.pose().translate(0, v.y);
                g.enableScissor(0, Math.max(0, top - v.y), width + 4, Math.min(bottom, v.end()) - v.y);
                try {
                    v.row.layout().renderBackground(g, opacity * v.fade);
                } catch (RuntimeException failure) {
                    ClientChatSession.rejected(v.row.handle(), failure);
                } finally {
                    g.disableScissor();
                    g.pose().popMatrix();
                }
            }
            for (Visible v : visible.reversed()) drawLine(g, font, v, mx, my, insertion, opacity * v.fade);
            for (var prompt : prompts) {
                boolean queue = prompt.y == bottom;
                g.fill(-2, prompt.y, width + (queue ? 4 : 8), prompt.y + prompt.height, ARGB.black(background));
                var text = g.textRenderer(effects());
                text.defaultParameters(text.defaultParameters().withOpacity(opacity * prompt.opacity));
                text.accept(0, prompt.textY, prompt.text);
            }
            int height = bottom - top;
            if (focused && total > height) {
                int y = bottom - (int) ((long) offset * height / total);
                int size = Math.max(1, height * height / total);
                g.fill(width + 4, y - size, width + 6, y, ARGB.color(96, unread ? 0xCC3333 : 0x3333AA));
                g.fill(width + 5, y - size, width + 6, y, ARGB.color(96, 0xCCCCCC));
            }
        } finally {
            g.pose().popMatrix();
        }
    }

    private HoveredTextEffects effects() {
        return focused ? HoveredTextEffects.TOOLTIP_AND_CURSOR : HoveredTextEffects.NONE;
    }

    private void drawLine(GuiGraphicsExtractor g, Font font, Visible v, int mx, int my, boolean insertion, float opacity) {
        int x = Mth.floor(mx / scale) - 4;
        int y = Mth.floor(my / scale) - v.y;
        int height = v.row.layout().height();
        boolean inside = focused && my / scale >= top && my / scale < bottom && y >= 0 && y < height;
        g.pose().pushMatrix();
        g.pose().translate(0, v.y);
        // Underlines, shadow and italic glyphs extend outside vanilla's 9px advance.
        // A fully visible text entry must have the same ink bounds as an unmodified chat.
        boolean clip = !v.row.text() || v.y < top || v.end() > bottom;
        if (clip) {
            g.enableScissor(v.row.text() ? -4 : 0, Math.max(0, top - v.y),
                    v.row.text() ? width + 8 : metrics.width(), Math.min(height, bottom - v.y));
        }
        boolean[] overText = {false};
        try {
            var text = g.textRenderer(effects(), style -> {
                overText[0] = true;
                if (insertion && style.getInsertion() != null) g.requestCursor(CursorTypes.POINTING_HAND);
            });
            text.defaultParameters(text.defaultParameters().withOpacity(opacity));
            v.row.layout().render(new ChatRenderContext(g, font, text, v.row.handle(), metrics.width(), height,
                    inside ? x : -1, inside ? y : -1, v.fade, opacity, focused));
        } catch (RuntimeException failure) {
            ClientChatSession.rejected(v.row.handle(), failure);
            return;
        } finally {
            if (clip) g.disableScissor();
            g.pose().popMatrix();
        }
        var tag = v.row.tag();
        if (tag == null) return;
        g.fill(-4, Math.max(top, v.y), -2, Math.min(bottom, v.end()), ARGB.color(opacity, tag.indicatorColor()));
        if (inside && x >= -4 && x < -2 && tag.text() != null) {
            g.setTooltipForNextFrame(font, font.split(tag.text(), 210), mx, my);
        }
        if (focused && tag.icon() != null) {
            int left = v.row.layout().lastLineWidth() + 4;
            int iconY = height - metrics.baseline() + font.lineHeight - tag.icon().height - 1;
            boolean overIcon = inside && x >= left && x < left + tag.icon().width
                    && y >= iconY && y < iconY + tag.icon().height;
            if (overIcon && tag.text() != null) g.setTooltipForNextFrame(font, font.split(tag.text(), 210), mx, my);
            if ((overIcon || overText[0]) && v.end() <= bottom) tag.icon().extractRenderState(g, left, v.y + iconY);
        }
    }

    void capture(ActiveTextCollector output) {
        var original = output.defaultParameters();
        var pose = new Matrix3x2f(original.pose()).scale(scale).translate(4, 0);
        var view = original.withPose(pose);
        try {
            for (Visible v : visible) {
                var local = new Matrix3x2f(pose).translate(0, v.y);
                output.defaultParameters(view.withScissor(0, width + 4, Math.max(top, v.y), Math.min(bottom, v.end()))
                        .withPose(local));
                try {
                    v.row.layout().captureClickableText(output);
                } catch (RuntimeException failure) {
                    ClientChatSession.rejected(v.row.handle(), failure);
                }
            }
            output.defaultParameters(view);
            for (var prompt : prompts) output.accept(0, prompt.textY, prompt.text);
        } finally {
            output.defaultParameters(original);
        }
    }

    boolean click(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x() / scale - 4;
        double y = event.y() / scale;
        if (x < 0 || x >= metrics.width() || y < top || y >= bottom) return false;
        for (Visible v : visible) {
            if (y < v.y || y >= v.end()) continue;
            var handle = v.row.handle();
            var context = new ChatClickContext(handle, v.row.layout(), metrics.width(), x, y - v.y, event, doubleClick);
            try {
                return handle.current().map(line -> line.mouseClicked(context)).orElse(false);
            } catch (RuntimeException failure) {
                ClientChatSession.rejected(handle, failure);
                return true;
            }
        }
        return false;
    }
}
