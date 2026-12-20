package link.botwmcs.ltsxcore.client.chat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import link.botwmcs.ltsxcore.client.chat.mixin.ChatScreenAccess;

import static link.botwmcs.ltsxcore.client.chat.Tui.*;

/** The screen owns fixed regions. It passes exactly one bounded, scrollable viewport to chat. */
public final class LtsxChatScreen extends ChatScreen {
    enum Page { CHAT, MANAGER, METRICS }
    private static final String ROOT = "/ltsx ";
    private final Actions actions = new Actions();
    private final MetricsPanel panel = new MetricsPanel();
    private boolean full;
    private Page page = Page.CHAT;

    public LtsxChatScreen(String initial, boolean draft) { super(initial, draft); }

    private LtsxChatComponent chat() { return ChatDemo.chat(minecraft); }
    String value() { return input.getValue(); }
    Page page() { return page; }
    boolean full() { return full; }
    Hit find(String id) { return actions.find(id); }
    CommandSuggestions suggestions() { return ((ChatScreenAccess) (ChatScreen)this).ltsx$suggestions(); }

    private Page route() {
        if (!minecraft.hasSingleplayerServer() || !minecraft.player.chatAbilities().canSendCommands()
                || minecraft.player.connection.getCommands().getRoot().getChild("ltsx") == null)
            return Page.CHAT;
        String s = value();
        if (!s.startsWith(ROOT)) return Page.CHAT;
        String tail = s.substring(ROOT.length()).strip().replaceAll(" +", " ");
        return tail.equals("core metrics") || tail.equals("system") ? Page.METRICS : Page.MANAGER;
    }

    private void choose(String command) {
        insertText(ROOT + command, true);
        setFocused(input);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mx, int my, float partialTick) {
        Page next = route();
        if (next == Page.CHAT) full = false;
        page = next;
        Tui ui = new Tui(actions, graphics, font, mx, my);
        int left = 2;
        int w = chat().panelWidth(width);
        int requestedHeight = ChatComponent.getHeight(minecraft.options.chatHeightFocused().get());
        Rect footer = new Rect(left, chat().messageBottom(), w, BAND);
        // Keep the same top edge and footer when switching pages. Only the manager spends
        // part of the configured vanilla height on a header.
        int total = Math.clamp(requestedHeight, 0, Math.max(0, footer.y()));
        int headerHeight = page == Page.CHAT ? 0 : Math.min(BAND, total);
        Rect header = new Rect(left, footer.y() - total, w, headerHeight);
        int body = total - headerHeight;
        int chatHeight = full ? 0 : page == Page.METRICS
                ? Math.clamp(body - 85, 0, chat().previewHeight()) : body;
        Rect viewport = new Rect(left, header.end(), w, chatHeight);
        Rect content = new Rect(left, viewport.end(), w, body - chatHeight);
        chat().setViewport(viewport);
        if (header.h() > 0) drawHeader(ui, header);
        if (content.h() > 0) {
            graphics.enableScissor(left, content.y(), content.right(), content.end());
            if (page == Page.METRICS) panel.draw(ui, content, ChatDemo.METRICS);
            else drawManager(ui, content);
            graphics.disableScissor();
        }
        drawFooter(ui, footer);
        // ChatScreen calls our component in the viewport, then vanilla EditBox and finally
        // CommandSuggestions. No measurements or offsets depend on popup state or length.
        graphics.nextStratum();
        super.extractRenderState(graphics, mx, my, partialTick);
    }

    private void drawHeader(Tui ui, Rect r) {
        r.paint(ui.g, chat().backgroundColor());
        int cy = r.y() + BAND / 2;
        ui.label(r.x() + 7, cy - 4, "LTSX 管理系统", WHITE);
        int right = ui.rightButton(r.right() - 5, cy, "全部显示", full, () -> full = true);
        ui.rightButton(right, cy, "局部显示", !full, () -> full = false);
    }

    private void drawFooter(Tui ui, Rect r) {
        r.paint(ui.g, chat().backgroundColor());
        int cy = r.y() + BAND / 2;
        if (page == Page.CHAT) {
            int x = r.x() + 2;
            int w = Math.max(36, ui.measure("聊天") + 8);
            for (var channel : LtsxChatComponent.Channel.values()) {
                boolean selected = chat().channel() == channel;
                ui.badge(channel.label, x, cy, w, channel.label, Badge.tab(channel.accent, selected),
                        () -> chat().select(channel));
                x += w + 3;
            }
        } else if (page == Page.MANAGER) {
            int right = ui.rightButton(r.right() - 5, cy, "系统性能", false, () -> choose("core metrics"));
            right = ui.rightButton(right, cy, "助手", value().startsWith("/ltsx assistant"), () -> choose("assistant "));
            right = ui.rightButton(right, cy, "核心", value().startsWith("/ltsx core"), () -> choose("core "));
            if (right > 110) ui.label(r.x() + 7, cy - 4, "LTSX 管理器", WHITE);
        } else {
            panel.footer(ui, r, () -> choose(""));
        }
    }

    private void drawManager(Tui ui, Rect r) {
        r.paint(ui.g, net.minecraft.util.ARGB.black(0.75F));
        int x = r.x() + 10;
        int y = r.y() + Math.max(5, (r.h() - 94) / 2);
        ui.label(x, y, "命令入口", GOLD);
        y += 25;
        String[][] entries = {
            {"核心状态", "core status"}, {"示例请求", "assistant requests"},
            {"示例提醒", "assistant alerts"}, {"性能面板", "core metrics"}
        };
        for (String[] entry : entries) {
            if (y + (ui.font.lineHeight + 3) / 2 > r.end()) break;
            int end = ui.button(x, y, entry[0], false, () -> choose(entry[1]));
            ui.label(end + 5, y - 4, "/ltsx " + entry[1], WHITE);
            y += 20;
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // The original popup and vanilla Style click events have first refusal.
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != 0) return false;
        if (actions.click(event.x(), event.y()) || chat().click(event.x(), event.y())) {
            setFocused(input);
            return true;
        }
        return false;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        double delta = Math.clamp(vertical, -1.0, 1.0);
        if (suggestions().mouseScrolled(delta)) return true;
        if (!chat().viewport().contains(x, y)) return false;
        // Vanilla converts to whole lines here. Keep the trackpad's fractional motion.
        chat().scrollLines(delta * (minecraft.hasShiftDown() ? 1.0 : MOUSE_SCROLL_SPEED));
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return event.button() == 0 && chat().drag(event.y()) || super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        chat().release();
        return super.mouseReleased(event);
    }
}
