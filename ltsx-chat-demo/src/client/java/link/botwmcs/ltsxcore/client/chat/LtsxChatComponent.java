package link.botwmcs.ltsxcore.client.chat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.joml.Matrix3x2f;

import static link.botwmcs.ltsxcore.client.chat.Tui.*;

/**
 * The single component held by Gui. The superclass provides the vanilla type contract,
 * sent-input history and drafts. This class owns received messages, layout and scrolling.
 */
public final class LtsxChatComponent extends ChatComponent {
    enum Channel {
        CHAT("聊天", Badge.SKY), GROUP("群组", Badge.SAGE),
        SYSTEM("系统", Badge.SAND), PRIVATE("私人", Badge.LILAC);
        final String label;
        final int accent;
        Channel(String label, int accent) { this.label = label; this.accent = accent; }
    }
    record Entry(GuiMessage message, Channel channel, Highlight highlight, RequestCard request) {}
    record Row(Entry owner, FormattedCharSequence text) {}
    record Placed(Row row, int x, int y) {}
    private static final int LIMIT = 300;
    private final Minecraft client;
    private final List<Entry> history = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Placed> visible = new ArrayList<>();
    private final List<MessageSignature> deletions = new ArrayList<>();
    private final EnumMap<Channel, ChatScroll> offsets = new EnumMap<>(Channel.class);
    private int contentHeight;
    private int measuredLineHeight;
    private float fraction;
    private double drawnOffset;
    private final Actions actions = new Actions();
    private Predicate<GuiMessage> allowed = message -> true;
    private Channel selected = Channel.CHAT;
    private Rect view = Rect.NONE;
    private Rect thumb = Rect.NONE;
    private final EnumMap<RequestCard.Kind, Rect> cards = new EnumMap<>(RequestCard.Kind.class);
    private int dragY = -1;
    private int wrapWidth = -1;
    private boolean dirty = true;

    public LtsxChatComponent(Minecraft client) {
        super(client);
        this.client = client;
    }

    Channel channel() { return selected; }
    private ChatScroll scroll() { return offsets.computeIfAbsent(selected, c -> new ChatScroll()); }
    double offset() { return scroll().target(); }
    double drawnOffset() { return drawnOffset; }
    Rect thumb() { return thumb; }
    Rect card(RequestCard.Kind kind) { return cards.getOrDefault(kind, Rect.NONE); }
    int count() { return history.size(); }
    long playerMessages(String text) {
        return history.stream().filter(e -> e.message.source() == GuiMessageSource.PLAYER
                && e.message.content().getString().contains(text)).count();
    }

    int backgroundColor() {
        return ARGB.black(client.options.textBackgroundOpacity().get().floatValue());
    }

    int panelWidth(int screenWidth) {
        int desired = getWidth(client.options.chatWidth().get()) + 12;
        return Math.min(screenWidth - 4, Math.max(272, desired));
    }
    Rect viewport() { return view; }
    Hit find(String id) { return actions.find(id); }

    void select(Channel channel) {
        selected = channel;
        release();
        invalidate();
    }

    private void invalidate() {
        dirty = true;
        actions.clear();
        visible.clear();
    }

    @Override public void setVisibleMessageFilter(Predicate<GuiMessage> filter) {
        allowed = filter;
        invalidate();
    }

    @Override public void addClientSystemMessage(Component text) {
        add(text, null, GuiMessageSource.SYSTEM_CLIENT, GuiMessageTag.systemSinglePlayer(), Channel.SYSTEM, Highlight.NONE, null);
    }

    @Override public void addServerSystemMessage(Component text) {
        add(text, null, GuiMessageSource.SYSTEM_SERVER, GuiMessageTag.systemSinglePlayer(), Channel.SYSTEM, Highlight.NONE, null);
    }

    @Override public void addPlayerMessage(Component text, MessageSignature signature, GuiMessageTag tag) {
        add(text, signature, GuiMessageSource.PLAYER, tag, Channel.CHAT, Highlight.NONE, null);
    }

    void addSample(Channel channel, Component text) {
        addSample(channel, text, Highlight.NONE);
    }

    void addSample(Channel channel, Component text, Highlight highlight) {
        add(text, null, GuiMessageSource.SYSTEM_CLIENT, null, channel, highlight, null);
    }

    void addRequest(RequestCard card) {
        add(card.title(), null, GuiMessageSource.SYSTEM_CLIENT, null, Channel.PRIVATE, Highlight.NONE, card);
    }

    private void add(Component text, MessageSignature signature, GuiMessageSource source,
                     GuiMessageTag tag, Channel channel, Highlight highlight, RequestCard request) {
        var message = new GuiMessage(client.gui.getGuiTicks(), text, signature, source, tag);
        if (!allowed.test(message)) return;
        Entry entry = new Entry(message, channel, highlight, request);
        history.add(entry);
        if (history.size() > LIMIT) {
            Entry removed = history.removeFirst();
            if (removed.message.signature() != null) deletions.remove(removed.message.signature());
        }
        if (wrapWidth > 0 && !offsets.isEmpty()) {
            int delta = wrap(entry, client.fontFilterFishy).stream().mapToInt(this::heightOf).sum();
            offsets.forEach((c, motion) -> {
                if (c == Channel.CHAT || c == channel) motion.added(delta);
            });
        }
        invalidate();
    }

    private void respond(Entry entry, RequestCard.Response result) {
        if (entry.request == null || entry.request.response() != RequestCard.Response.PENDING) return;
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i) != entry) continue;
            history.set(i, new Entry(entry.message, entry.channel, Highlight.NONE, entry.request.answered(result)));
            invalidate();
            return;
        }
    }

    @Override public void deleteMessage(MessageSignature signature) {
        if (signature != null && !deletions.contains(signature)) deletions.add(signature);
        tick();
    }

    @Override public void tick() {
        if (deletions.isEmpty()) return;
        int now = client.gui.getGuiTicks();
        deletions.removeIf(signature -> {
            for (int i = 0; i < history.size(); i++) {
                Entry entry = history.get(i);
                if (!signature.equals(entry.message.signature())) continue;
                if (now - entry.message.addedTime() < 60) return false;
                GuiMessage marker = new GuiMessage(entry.message.addedTime(),
                        Component.translatable("chat.deleted_marker").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC),
                        null, GuiMessageSource.SYSTEM_CLIENT, GuiMessageTag.system());
                history.set(i, new Entry(marker, entry.channel, Highlight.NONE, null));
                invalidate();
                break;
            }
            return true;
        });
    }

    @Override public void clearMessages(boolean clearHistory) {
        super.clearMessages(clearHistory); // flush queued messages and reset command history if requested
        history.clear();
        deletions.clear();
        offsets.clear();
        selected = Channel.CHAT;
        invalidate();
    }

    private static final class Saved extends State {
        final State vanilla;
        final List<Entry> entries;
        final List<MessageSignature> pending;
        final Channel channel;
        Saved(State vanilla, LtsxChatComponent owner) {
            super(List.of(), List.of(), List.of());
            this.vanilla = vanilla;
            entries = List.copyOf(owner.history);
            pending = List.copyOf(owner.deletions);
            channel = owner.selected;
        }
    }

    @Override public State storeState() { return new Saved(super.storeState(), this); }

    @Override public void restoreState(State state) {
        if (state instanceof Saved saved) {
            super.restoreState(saved.vanilla);
            history.clear();
            history.addAll(saved.entries);
            deletions.clear();
            deletions.addAll(saved.pending);
            selected = saved.channel;
            offsets.clear();
            invalidate();
        } else {
            super.restoreState(state);
        }
    }

    @Override public void rescaleChat() { invalidate(); }
    @Override public void resetChatScroll() { offsets.clear(); dragY = -1; }
    int lineHeight() {
        return (int)(client.font.lineHeight * (1.0 + client.options.chatLineSpacing().get()));
    }

    // Vanilla anchors the newest chat line 40 GUI pixels above the bottom, even while typing.
    int messageBottom() { return client.getWindow().getGuiScaledHeight() - 40; }

    private int heightOf(Row row) {
        // Highlights change the paint only. Cards are the only multi-line layout elements.
        int line = lineHeight();
        return row.owner.request == null ? line : row.owner.request.height(line);
    }
    int previewHeight() { return 4 * lineHeight(); }
    @Override public int getLinesPerPage() { return Math.max(1, view.h() / lineHeight()); }

    private int maxOffset() { return Math.max(0, contentHeight - view.h()); }

    @Override public void scrollChat(int lines) { scrollLines(lines); }

    void scrollLines(double lines) {
        if (view.h() == 0 || !Double.isFinite(lines)) return;
        scroll().move(lines * lineHeight(), maxOffset(), Util.getMillis());
    }

    void setViewport(Rect rect) {
        if (!view.equals(rect)) {
            view = rect;
            dragY = -1;
            thumb = Rect.NONE;
            visible.clear();
            actions.clear();
        }
    }

    boolean click(double x, double y) {
        if (!view.contains(x, y)) return false;
        // Keep the thin visual handle easy to grab without reserving a separate gutter.
        if (thumb.h() > 0 && new Rect(thumb.x() - 4, thumb.y(), 6, thumb.h()).contains(x, y)) {
            dragY = (int)y - thumb.y();
            scroll().jump(drawnOffset, maxOffset());
            return true;
        }
        return actions.click(x, y - fraction);
    }

    boolean drag(double y) {
        if (dragY < 0) return false;
        int space = Math.max(1, view.h() - thumb.h());
        double pos = Math.clamp((y - dragY - view.y()) / space, 0.0, 1.0);
        scroll().jump((1.0 - pos) * maxOffset(), maxOffset());
        return true;
    }

    void release() { dragY = -1; }

    // Remove color at display time only. Retain the original click, hover and insertion styles.
    static FormattedCharSequence neutral(FormattedCharSequence sequence) {
        return output -> sequence.accept((index, style, cp) ->
                output.accept(index, style.withColor((TextColor)null), cp));
    }

    private static FormattedCharSequence alertText(FormattedCharSequence sequence) {
        return output -> sequence.accept((index, style, cp) -> output.accept(index,
                style.withColor((TextColor)null).withShadowColor(ARGB.black(0.38F)), cp));
    }

    private List<Row> wrap(Entry entry, Font font) {
        if (entry.request != null) {
            return List.of(new Row(entry, entry.request.title().getVisualOrderText()));
        }
        List<Row> result = new ArrayList<>();
        for (var part : font.split(entry.message.content(), Math.max(30, wrapWidth))) {
            result.add(new Row(entry, entry.highlight.active() ? alertText(part) : neutral(part)));
        }
        return result;
    }

    private void layout(Font font, int width) {
        if (!dirty && wrapWidth == width && measuredLineHeight == lineHeight()) return;
        measuredLineHeight = lineHeight();
        wrapWidth = width;
        rows.clear();
        for (Entry item : history) {
            if ((selected == Channel.CHAT || item.channel == selected) && allowed.test(item.message))
                rows.addAll(wrap(item, font));
        }
        contentHeight = rows.stream().mapToInt(this::heightOf).sum();
        dirty = false;
    }

    @Override public void captureClickableText(ActiveTextCollector collector, int height, int ticks, DisplayMode mode) {
        if (visible.isEmpty() || view.h() == 0) return;
        var original = collector.defaultParameters();
        var clip = original.withScissor(view.x(), view.right(), view.y(), view.end());
        collector.defaultParameters(clip.withPose(new Matrix3x2f(original.pose()).translate(0, fraction)));
        for (Placed p : visible) collector.accept(p.x, p.y, p.row.text);
        collector.defaultParameters(original);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, Font font, int tick, int mx, int my,
                                              DisplayMode mode, boolean insertion) {
        visible.clear();
        actions.clear();
        thumb = Rect.NONE;
        cards.clear();
        if (!mode.foreground) {
            renderHud(g, font, tick);
            return;
        }
        if (!(client.screen instanceof LtsxChatScreen)) {
            // Vanilla bed chat uses the same component and its own input field.
            int height = getHeight(client.options.chatHeightFocused().get());
            setViewport(new Rect(2, messageBottom() - height, panelWidth(client.getWindow().getGuiScaledWidth()), height));
        }
        if (view.h() <= 0) return;
        layout(font, view.w() - 12);
        long now = Util.getMillis();
        ChatScroll motion = scroll();
        int max = maxOffset();
        motion.clamp(max);
        // One physical pixel is the smallest movement that keeps the bitmap font crisp.
        int scale = client.getWindow().getGuiScale();
        drawnOffset = Math.round(motion.position(now) * scale) / (double)scale;
        int whole = (int)drawnOffset;
        fraction = (float)(drawnOffset - whole);
        int hoverY = view.contains(mx, my) ? (int)Math.floor(my - fraction) : Integer.MIN_VALUE;
        Tui ui = new Tui(actions, g, font, mx, hoverY);
        // Paint exactly once, including the space between the last complete row and the frame.
        view.paint(g, backgroundColor());
        g.enableScissor(view.x(), view.y(), view.right(), view.end());
        g.pose().pushMatrix();
        g.pose().translate(0, fraction);
        try {
            drawRows(ui, whole, now);
        } finally {
            g.pose().popMatrix();
            g.disableScissor();
        }
        if (max > 0) drawThumb(g, motion, max, mx, my);
    }

    private void drawRows(Tui ui, int whole, long now) {
        var text = ui.g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.TOOLTIP_AND_CURSOR);
        text.defaultParameters(text.defaultParameters().withOpacity(textOpacity()));
        int bottom = view.end() + whole;
        for (int i = rows.size() - 1; i >= 0 && bottom + fraction > view.y(); i--) {
            Row row = rows.get(i);
            int h = heightOf(row);
            bottom -= h;
            if (bottom < view.end()) drawRow(ui, row, new Rect(view.x(), bottom, view.w(), h), now, text);
        }
        if (rows.isEmpty()) ui.label(view.x() + 4, view.end() - lineHeight(), "这个频道暂时没有消息", WHITE);
    }

    /** A single message painter for the open screen and the unfocused, fading HUD. */
    private void drawRow(Tui ui, Row row, Rect band, long now, ActiveTextCollector text) {
        Entry msg = row.owner;
        var g = ui.g;
        int x = band.x() + 4;
        int y = band.y();
        if (!ui.interactive() && !msg.highlight.active()) {
            band.paint(g, ui.tint(backgroundColor()));
        }
        if (msg.request != null) {
            Rect box = msg.request.draw(ui, band, result -> respond(msg, result));
            cards.putIfAbsent(msg.request.kind(), box);
            return;
        }
        int white = msg.highlight.whiteAlpha(now);
        if (white == 255) {
            band.paint(g, ui.tint(WHITE));
            return;
        }
        if (msg.highlight.active()) band.paint(g, ui.tint(color(msg.highlight.target())));
        if (msg.message.tag() != null) {
            g.fill(band.x(), y, band.x() + 2, band.end(), ui.tint(GRAY));
            if (ui.interactive() && ui.mx >= band.x() && ui.mx < x && band.contains(ui.mx, ui.my)
                    && msg.message.tag().text() != null)
                g.setTooltipForNextFrame(msg.message.tag().text(), ui.mx, ui.my);
        }
        int baseline = y + (band.h() - ui.font.lineHeight + 1) / 2;
        if (msg.highlight.active()) g.text(ui.font, row.text, x, baseline, ui.tint(msg.highlight.foreground()), true);
        else if (text != null) text.accept(x, baseline, row.text);
        else g.text(ui.font, row.text, x, baseline, ui.tint(ARGB.white(textOpacity())), true);
        if (ui.interactive()) visible.add(new Placed(row, x, baseline));
        if (white > 0) band.paint(g, ui.tint(ARGB.white(white)));
    }

    private void drawThumb(GuiGraphicsExtractor g, ChatScroll motion, int max, int mx, int my) {
        int h = Math.clamp(view.h() * view.h() / contentHeight, Math.min(4, view.h()), view.h());
        int y = view.end() - h - (int)Math.round((view.h() - h) * drawnOffset / max);
        thumb = new Rect(view.right() - 2, y, 2, h);
        boolean active = thumb.contains(mx, my) || dragY >= 0;
        thumb.paint(g, active ? GRAY : DARK_GRAY);
        g.fill(thumb.x() + 1, y, thumb.right(), thumb.end(), active || motion.unread() ? WHITE : GRAY);
    }

    private float textOpacity() {
        return client.options.chatOpacity().get().floatValue() * 0.9F + 0.1F;
    }

    private void renderHud(GuiGraphicsExtractor g, Font font, int tick) {
        int width = panelWidth(client.getWindow().getGuiScaledWidth());
        int bottom = messageBottom();
        int height = getHeight(client.options.chatHeightUnfocused().get());
        int top = bottom - height;
        layout(font, width - 12);
        long now = Util.getMillis();
        Tui solid = Tui.hud(g, font, 1.0F);
        for (int i = rows.size() - 1; i >= 0; i--) {
            Row row = rows.get(i);
            int age = tick - row.owner.message.addedTime();
            if (age >= 200) break;
            int h = heightOf(row);
            bottom -= h;
            // Do not slice an older card in half at the top of a non-scrollable HUD.
            if (bottom < top) break;
            float fade = Math.clamp((200 - age) / 20.0F, 0.0F, 1.0F);
            if (fade <= 0.05F) continue;
            Tui ui = fade == 1 ? solid : Tui.hud(g, font, fade * fade);
            drawRow(ui, row, new Rect(2, bottom, width, h), now, null);
        }
    }
}
