package link.botwmcs.ltsxcore.client.chat;

import java.util.Objects;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.io.IOException;
import net.minecraft.ChatFormatting;
import net.minecraft.util.ARGB;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.Screenshot;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static link.botwmcs.ltsxcore.client.chat.LtsxChatComponent.Channel;
import static link.botwmcs.ltsxcore.client.chat.LtsxChatScreen.Page;
import static link.botwmcs.ltsxcore.client.chat.RequestCard.Kind.*;

/** Optional in-game smoke run. All interaction goes through the actual screen's input methods. */
final class DemoChecks {
    private static final Logger LOG = LoggerFactory.getLogger("LTSX-Checks");
    private int stage;
    private int cooldown = 40;
    private Tui.Rect initial, hudTrade;
    private Tui.Rect openCard, tradeCard, acceptButton, declineButton, tradeYes, tradeNo;
    private double originalHeight, originalOpacity;
    private boolean testingOptions;
    private double previousOffset;
    private int previousCount;
    private ChatComponent.State startState;
    private ChatComponent.State beforeRequests;
    private static final String FIRST = "北站试车完成，信号正常。";
    private static final String REPLY = "收到，我在站台等你。";
    private int hudStart;
    private int popupPixel, tradePixel;

    void tick(Minecraft mc) {
        if (stage < 0 || --cooldown > 0) return;
        if (stage < 44 && !(mc.screen instanceof LtsxChatScreen)) return;
        var s = mc.screen instanceof LtsxChatScreen open ? open : null;
        var chat = ChatDemo.chat(mc);
        cooldown = 14;
        try {
            if (s == null) LOG.info("Step {} HUD, messages={}", stage, chat.count());
            else LOG.info("Step {} input={} suggestions={} page={} scroll={}", stage, s.value(),
                    s.suggestions().isVisible(), s.page(), chat.offset());
            switch (stage++) {
                case 0 -> {
                    initial = chat.viewport();
                    beforeRequests = chat.storeState();
                    originalHeight = mc.options.chatHeightFocused().get();
                    originalOpacity = mc.options.textBackgroundOpacity().get();
                    require(initial.h() == ChatComponent.getHeight(originalHeight)
                            && s.find("管理") == null && s.find("全部显示") == null, "regular height or hidden header");
                    require(initial.end() == mc.getWindow().getGuiScaledHeight() - 40, "focus moved the HUD origin");
                    require(chat.lineHeight() == 9, "expected default nine-pixel text rows");
                    LOG.info("Regular chat {} px, background alpha {}", initial.h(), ARGB.alpha(chat.backgroundColor()));
                    LOG.info("Window {}x{}, framebuffer {}x{}, automatic GUI scale {}",
                            mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight(),
                            mc.getWindow().getWidth(), mc.getWindow().getHeight(), mc.getWindow().getGuiScale());
                    checkColors();
                    // Test the shipped urgency presets independently of the player's saved counts.
                    ChatDemo.requests(mc);
                    ChatDemo.alerts(chat, FlashSettings.DEFAULT);
                    cooldown = 1;
                }
                case 1 -> {
                    shot(mc, "00a-white");
                    cooldown = 1;
                }
                case 2 -> {
                    shot(mc, "00b-fade");
                    cooldown = 8;
                }
                case 3 -> {
                    shot(mc, "00c-second");
                    cooldown = 9;
                }
                case 4 -> {
                    shot(mc, "00d-third");
                    cooldown = 9;
                }
                case 5 -> {
                    startState = chat.storeState();
                    require(s.page() == Page.CHAT && chat.find("TELEPORT.yes") != null, "request not visible");
                    openCard = chat.card(TELEPORT);
                    acceptButton = chat.find("TELEPORT.yes").bounds();
                    declineButton = chat.find("TELEPORT.no").bounds();
                    tradeCard = chat.card(TRADE);
                    tradeYes = chat.find("TRADE.yes").bounds();
                    tradeNo = chat.find("TRADE.no").bounds();
                    require(tradeCard.y() == openCard.end() && tradeCard.x() == openCard.x()
                            && tradeCard.h() > openCard.h() && tradeCard.end() == initial.end() - 3 * chat.lineHeight(),
                            "card stacking above three alerts");
                    require(tradeYes.right() < tradeNo.x() && tradeYes.y() == tradeNo.y()
                            && tradeYes.x() + tradeNo.right() == tradeCard.x() * 2 + tradeCard.w()
                            && tradeYes.y() - tradeCard.y() >= 2 * mc.font.lineHeight + 6, "trade summary and actions");
                    var yes = acceptButton;
                    var no = declineButton;
                    require(openCard.h() == 3 * Math.max(chat.lineHeight(), mc.font.lineHeight + 3), "three request lines");
                    require(yes.y() - openCard.y() >= 6 + mc.font.lineHeight + 2 && openCard.end() - yes.end() >= 6,
                            "popup border intersects content");
                    require(yes.w() == no.w() && yes.y() == no.y() && yes.right() < no.x()
                            && Math.abs(yes.x() + no.right() - (2 * chat.card(TELEPORT).x() + chat.card(TELEPORT).w())) <= 1,
                            "panel buttons not centered");
                    var tab = s.find("聊天").bounds();
                    require(tab.y() + tab.h() / 2 == initial.end() + Tui.BAND / 2, "footer hit area misplaced");
                    LOG.info("Chat bottom {}, tab hit area y={}..{}, line height {}", initial.end(), tab.y(), tab.end(), chat.lineHeight());
                    int x = initial.x() + 2;
                    int w = s.find("聊天").bounds().w();
                    for (var channel : Channel.values()) {
                        var b = s.find(channel.label).bounds();
                        require(b.x() == x && b.w() == w && b.y() == s.find("聊天").bounds().y(), "channel badges");
                        x += w + 3;
                    }
                    shot(mc, "01-chat");
                }
                case 6 -> {
                    require(chat.thumb().w() == 2 && chat.thumb().right() == initial.right() && chat.thumb().end() == initial.end(), "bottom thumb geometry");
                    s.mouseScrolled(initial.x() + 40, initial.y() + 50, 0, 1);
                    require(chat.drawnOffset() == 0 && chat.offset() > 0, "motion must begin at the last frame");
                    cooldown = 2;
                }
                case 7 -> {
                    LOG.info("Scroll frame {} of {} pixels", chat.drawnOffset(), chat.offset());
                    require(chat.drawnOffset() > 0 && chat.drawnOffset() < chat.offset(), "missing in-between frame");
                    shot(mc, "07-scroll");
                }
                case 8 -> {
                    require(chat.offset() > 0 && chat.find("TELEPORT.yes") != null && initial.equals(chat.viewport()), "scroll");
                    require(chat.thumb().y() >= initial.y() && chat.drawnOffset() == chat.offset()
                            && chat.card(TRADE).end() > initial.end(), "trade card should clip at bottom");
                    click(s, s.find("群组"));
                }
                case 9 -> {
                    require(chat.channel() == Channel.GROUP && chat.find("TELEPORT.yes") == null, "group");
                    click(s, s.find("私人"));
                }
                case 10 -> {
                    require(chat.channel() == Channel.PRIVATE && chat.offset() == 0, "private");
                    click(s, chat.find("TELEPORT.yes"));
                }
                case 11 -> {
                    require(chat.find("TELEPORT.yes") == null, "teleport still actionable");
                    click(s, chat.find("TRADE.no"));
                }
                case 12 -> {
                    require(chat.find("TRADE.yes") == null, "trade still actionable");
                    shot(mc, "02-requests");
                }
                case 13 -> click(s, s.find("聊天"));
                case 14 -> {
                    require(chat.offset() > 0, "channel scroll lost");
                    s.mouseScrolled(initial.x() + 40, initial.y() + 50, 0, -1);
                    s.insertText("/lts", true);
                }
                case 15 -> {
                    require(s.page() == Page.CHAT && s.suggestions().isVisible(), "prefix suggestions");
                    shot(mc, "03-prefix");
                }
                case 16 -> s.keyPressed(new KeyEvent(GLFW.GLFW_KEY_TAB, 0, 0));
                case 17 -> {
                    require(s.value().equals("/ltsx") && s.page() == Page.CHAT, "native tab before space");
                    s.insertText(" ", false);
                }
                case 18 -> {
                    require(s.page() == Page.MANAGER && s.suggestions().isVisible() && s.find("全部显示") != null,
                            "space opens manager with child overlay");
                    require(chat.viewport().y() == initial.y() + Tui.BAND && chat.viewport().end() == initial.end()
                            && chat.viewport().h() + Tui.BAND == initial.h(), "manager height");
                    LOG.info("Manager {} + {} = {} px", Tui.BAND, chat.viewport().h(), initial.h());
                    shot(mc, "04-commands");
                }
                case 19 -> click(s, s.find("系统性能"));
                case 20 -> {
                    require(s.page() == Page.METRICS && chat.viewport().h() == chat.previewHeight(), "metrics split");
                    shot(mc, "05-metrics");
                }
                case 21 -> {
                    s.mouseScrolled(initial.x() + 40, initial.end() - 10, 0, 1);
                    require(chat.offset() == 0, "wheel over chart");
                    s.mouseScrolled(initial.x() + 40, chat.viewport().y() + 12, 0, 1);
                    previousOffset = chat.offset();
                    previousCount = chat.count();
                    require(previousOffset > 0, "scroll over chat");
                    click(s, s.find("全部显示"));
                }
                case 22 -> {
                    require(s.full() && chat.viewport().h() == 0 && chat.find("TELEPORT.yes") == null, "immersive layout");
                    chat.addClientSystemMessage(net.minecraft.network.chat.Component.literal("面板打开时收到的新消息"));
                    shot(mc, "06-full");
                }
                case 23 -> click(s, s.find("局部显示"));
                case 24 -> {
                    require(chat.count() == previousCount + 1 && chat.offset() == previousOffset + chat.lineHeight(), "pixel scroll anchor");
                    click(s, s.find("数值表"));
                }
                case 25 -> {
                    require(s.find("柱状图") != null, "table");
                    s.insertText("", true);
                }
                case 26 -> {
                    click(s, s.find("私人"));
                    s.insertText("/lts", true);
                }
                case 27 -> {
                    // The /ltsx popup covers part of the first channel button. A click in that
                    // intersection must complete the command and leave the private tab selected.
                    var bounds = s.find("聊天").bounds();
                    var event = new MouseButtonEvent(bounds.x() + 10, bounds.end() - 1, new MouseButtonInfo(0, 0));
                    require(bounds.contains(event.x(), event.y()) && s.mouseClicked(event, false), "native popup click");
                    s.mouseReleased(event);
                    require(chat.channel() == Channel.PRIVATE && s.value().equals("/ltsx"), "click-through");
                    s.insertText("", true);
                    chat.restoreState(startState);
                }
                case 28 -> {
                    require(chat.channel() == Channel.CHAT && chat.find("TELEPORT.yes") != null, "replay reset");
                    s.insertText("/ltsxabcdefg", true);
                }
                case 29 -> {
                    require(s.page() == Page.CHAT && s.find("系统性能") == null, "longer root");
                    s.insertText("/ltsxabcdefg core", true);
                }
                case 30 -> {
                    require(s.page() == Page.CHAT, "space on wrong root");
                    s.insertText("", true);
                }
                case 31 -> {
                    require(s.page() == Page.CHAT && s.value().isEmpty() && initial.equals(chat.viewport()), "return to chat");
                    double delta = initial.end() - tradeYes.y() - tradeYes.h() / 2.0 + 0.25;
                    double wheel = delta / (net.minecraft.client.gui.screens.ChatScreen.MOUSE_SCROLL_SPEED * chat.lineHeight());
                    s.mouseScrolled(initial.x() + 40, initial.y() + 50, 0, wheel);
                    require(Math.abs(chat.offset() - delta) < 0.0001, "fractional wheel lost");
                }
                case 32 -> {
                    double error = Math.abs(chat.offset() - chat.drawnOffset());
                    require(error <= 0.5 / mc.getWindow().getGuiScale(), "fractional trackpad settling");
                    var action = chat.find("TRADE.yes").bounds();
                    require(action.end() > initial.end() && action.y() < initial.end(), "partially visible badge");
                    require(!chat.click(action.x() + 2, initial.end() + 1), "hidden badge clicked");
                    shot(mc, "08-partial");
                }
                case 33 -> {
                    var action = chat.find("TRADE.yes").bounds();
                    require(chat.click(action.x() + 2, action.y() + 2), "visible badge missed after scrolling");
                }
                case 34 -> {
                    require(chat.find("TRADE.yes") == null, "clipped badge action not accepted");
                    var thumb = chat.thumb();
                    var down = new MouseButtonEvent(thumb.x() + 1, thumb.y() + 1, new MouseButtonInfo(0, 0));
                    require(s.mouseClicked(down, false), "drag start");
                    var up = new MouseButtonEvent(thumb.x() + 1, initial.y(), new MouseButtonInfo(0, 0));
                    require(s.mouseDragged(up, 0, initial.y() - thumb.y()), "drag move");
                    s.mouseReleased(up);
                }
                case 35 -> {
                    require(chat.thumb().y() == initial.y(), "thumb failed to drag");
                    chat.restoreState(startState);
                }
                case 36 -> {
                    require(chat.drawnOffset() == 0, "reset after drag");
                    click(s, chat.find("TELEPORT.yes"));
                }
                case 37 -> {
                    require(chat.find("TELEPORT.yes") == null && chat.find("TELEPORT.no") == null
                            && chat.find("TRADE.yes") != null && chat.find("TRADE.no") != null, "panel isolation");
                    shot(mc, "09-confirmed");
                }
                case 38 -> {
                    chat.restoreState(startState);
                    chat.scrollLines((initial.end() - declineButton.y() - declineButton.h() / 2.0) / chat.lineHeight());
                }
                case 39 -> {
                    var no = chat.find("TELEPORT.no").bounds();
                    require(no.y() < initial.end() && no.end() > initial.end(), "partially clipped card");
                    require(!chat.click(no.x() + 3, initial.end() + 1), "panel clicked outside clip");
                    shot(mc, "10-clipped-panel");
                }
                case 40 -> {
                    var no = chat.find("TELEPORT.no").bounds();
                    require(chat.click(no.x() + 3, no.y() + 2), "visible portion of panel inactive");
                }
                case 41 -> {
                    require(chat.find("TELEPORT.no") == null, "panel declined twice");
                    chat.resetChatScroll();
                }
                case 42 -> {
                    shot(mc, "11-declined");
                }
                case 43 -> {
                    chat.restoreState(beforeRequests);
                    verifyFrames(mc);
                    submitLocal(mc, s, FIRST);
                }
                case 44 -> {
                    require(mc.screen == null && chat.playerMessages(FIRST) == 1, "first player chat missing or duplicated");
                    shot(mc, "12-hud-chat");
                    previousCount = chat.count();
                }
                case 45 -> {
                    mc.openChatScreen(ChatComponent.ChatMethod.COMMAND);
                    submitLocal(mc, (LtsxChatScreen) mc.screen, "/ltsx assistant requests");
                }
                case 46 -> {
                    require(mc.screen == null && chat.count() == previousCount + 2, "requests should produce exactly two cards");
                    require(chat.card(TELEPORT).h() == openCard.h() && chat.card(TRADE).h() == tradeCard.h()
                            && chat.find("TELEPORT.yes") == null && chat.find("TRADE.yes") == null,
                            "HUD cards should be visible with no hit targets");
                    require(chat.thumb().w() == 0, "HUD cannot scroll");
                }
                case 47 -> {
                    shot(mc, "13-hud-requests");
                }
                case 48 -> {
                    mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                    submitLocal(mc, (LtsxChatScreen) mc.screen, REPLY);
                }
                case 49 -> {
                    require(mc.screen == null && chat.playerMessages(REPLY) == 1, "second message delivery");
                    require(chat.card(TELEPORT).h() == openCard.h() && chat.card(TRADE).h() == tradeCard.h(), "new message displaced a card");
                    shot(mc, "14-hud-reply");
                }
                case 50 -> {
                    mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                }
                case 51 -> {
                    require(s != null && chat.find("TELEPORT.yes") != null && chat.find("TRADE.yes") != null, "cards inactive after reopening");
                    shot(mc, "15-reopened");
                }
                case 52 -> {
                    click(s, chat.find("TELEPORT.yes"));
                    s.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0));
                }
                case 53 -> {
                    require(mc.screen == null && chat.find("TELEPORT.yes") == null && chat.find("TRADE.no") == null, "stale HUD target");
                    shot(mc, "16-hud-answered");
                }
                case 54 -> {
                    verifyHud(mc);
                    previousCount = chat.count();
                    mc.openChatScreen(ChatComponent.ChatMethod.COMMAND);
                    submitLocal(mc, (LtsxChatScreen) mc.screen, "/ltsx assistant alerts");
                    hudStart = mc.gui.getGuiTicks();
                    cooldown = 32;
                }
                case 55 -> {
                    require(mc.screen == null && chat.count() == previousCount + 3, "three distinct alert examples");
                    require(chat.card(TELEPORT).h() == 0 && chat.card(TRADE).h() > 0, "HUD must omit clipped cards");
                    hudTrade = chat.card(TRADE);
                    shot(mc, "18-hud-alerts");
                    cooldown = 6;
                }
                case 56 -> {
                    verifyAlerts(mc);
                    mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                    ((LtsxChatScreen)mc.screen).insertText("我带着火把过来了。", true);
                    cooldown = 6;
                }
                case 57 -> {
                    require(s != null && !s.value().isEmpty() && initial.equals(chat.viewport()), "typing layout");
                    require(chat.card(TRADE).equals(hudTrade), "typing moved the trade card");
                    shot(mc, "23-typing");
                    cooldown = 6;
                }
                case 58 -> {
                    s.insertText("", true);
                    s.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0));
                    cooldown = 6;
                }
                case 59 -> {
                    require(mc.screen == null, "return to HUD");
                    shot(mc, "24-hud-again");
                }
                case 60 -> {
                    verifyAlignment(mc);
                    cooldown = Math.max(1, 212 - (mc.gui.getGuiTicks() - hudStart));
                }
                case 61 -> {
                    require(mc.screen == null && chat.card(TELEPORT).h() == 0 && chat.card(TRADE).h() == 0, "expired HUD");
                    shot(mc, "17-hud-expired");
                    require(chat.playerMessages(FIRST) == 1 && chat.playerMessages(REPLY) == 1, "history expired with HUD");
                }
                case 62 -> mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                case 63 -> {
                    require(s != null && chat.card(TELEPORT).h() == openCard.h(), "card missing from history");
                    require(chat.find("TELEPORT.yes") == null && chat.find("TRADE.yes") != null, "answer state lost");
                    click(s, s.find("系统"));
                }
                case 64 -> {
                    require(chat.channel() == Channel.SYSTEM && chat.card(TRADE).h() == 0, "system filter");
                    shot(mc, "19-system");
                }
                case 65 -> click(s, s.find("群组"));
                case 66 -> {
                    require(chat.channel() == Channel.GROUP && chat.card(TRADE).h() == 0, "group filter");
                    shot(mc, "20-distress");
                }
                case 67 -> click(s, s.find("聊天"));
                case 68 -> {
                    previousCount = chat.count();
                    submitLocal(mc, s, "/ltsx core status");
                }
                case 69 -> {
                    require(mc.screen == null && chat.count() == previousCount + 1, "core status delivery");
                    shot(mc, "21-status");
                }
                case 70 -> {
                    verifyChannels(mc);
                    mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
                    var manager = (LtsxChatScreen)mc.screen;
                    // A bare root followed by a space shows vanilla's usage hint when
                    // suggestions are dismissed. Measure the bar under a complete command.
                    manager.insertText("/ltsx core status", true);
                    manager.suggestions().hide();
                }
                case 71 -> {
                    require(s.page() == Page.MANAGER && !s.suggestions().isVisible(), "clear manager view");
                    shot(mc, "22-manager");
                }
                case 72 -> {
                    testingOptions = true;
                    mc.options.textBackgroundOpacity().set(0.0);
                }
                case 73 -> {
                    require(ARGB.alpha(chat.backgroundColor()) == 0, "transparency option ignored");
                    shot(mc, "background-reference");
                }
                case 74 -> {
                    mc.options.textBackgroundOpacity().set(originalOpacity);
                    verifyBars(mc);
                    mc.options.chatHeightFocused().set(0.4375);
                    s.insertText("", true);
                }
                case 75 -> {
                    require(chat.viewport().h() == 90 && chat.viewport().end() == initial.end(), "90px normal height");
                    s.insertText("/ltsx ", true);
                }
                case 76 -> {
                    require(chat.viewport().h() == 90 - Tui.BAND && chat.viewport().end() == initial.end(), "90px manager");
                    mc.options.chatHeightFocused().set(0.0);
                }
                case 77 -> {
                    require(chat.viewport().h() == 20 - Tui.BAND, "minimum manager height");
                    s.insertText("/ltsx core metrics", true);
                }
                case 78 -> {
                    require(s.page() == Page.METRICS && chat.viewport().h() >= 0, "negative preview height");
                    s.insertText("", true);
                }
                case 79 -> {
                    require(chat.viewport().h() == 20 && chat.viewport().end() == initial.end(), "minimum normal height");
                    restoreOptions(mc);
                    LOG.info("Normal and manager heights agree at 90 and 20 px");
                }
                case 80 -> {
                    require(initial.equals(chat.viewport()) && s.find("全部显示") == null, "return to normal");
                    LOG.info("PASS — vanilla heights, shared opacity, cards, nine-pixel highlights and zero HUD/input displacement");
                    stage = -1;
                    if ("1".equals(System.getenv("LTSX_DEMO_EXIT_AFTER_CHECKS"))) mc.stop();
                }
            }
        } catch (RuntimeException e) {
            if (testingOptions) restoreOptions(mc);
            LOG.error("FAIL at step {}", stage - 1, e);
            stage = -1;
            shot(mc, "failure");
        }
    }

    private void restoreOptions(Minecraft mc) {
        mc.options.textBackgroundOpacity().set(originalOpacity);
        mc.options.chatHeightFocused().set(originalHeight);
        testingOptions = false;
    }

    private static void submitLocal(Minecraft mc, LtsxChatScreen screen, String text) {
        var server = mc.getSingleplayerServer();
        require(server != null && !server.isPublished() && mc.screen == screen, "local, unshared demo required");
        screen.insertText(text, true);
        require(screen.value().equals(text), "input contents");
        require(screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0)), "Enter not consumed");
        require(mc.screen == null, "Enter did not close chat");
        LOG.info("Submitted via vanilla Enter in local demo: {}", text);
    }

    private void verifyHud(Minecraft mc) {
        int scale = mc.getWindow().getGuiScale();
        int bottom = mc.getWindow().getGuiScaledHeight() - 40;
        int line = ChatDemo.chat(mc).lineHeight();
        int stackHeight = tradeCard.end() - openCard.y();
        String[] names = {"12-hud-chat", "13-hud-requests", "14-hud-reply", "16-hud-answered"};
        for (int i = 0; i < names.length; i++) {
            var path = mc.gameDirectory.toPath().resolve("screenshots").resolve(names[i] + ".png");
            try (var in = Files.newInputStream(path); var image = NativeImage.read(in)) {
                int y = bottom - (i == 1 ? stackHeight : 0);
                int white = 0;
                for (int x = 6 * scale; x < 215 * scale; x++)
                    for (int py = (y - line) * scale; py < y * scale; py++)
                        if (ARGB.opaque(image.getPixel(x, py)) == Tui.WHITE) white++;
                require(white > 40, "no player text in " + names[i]);
                if (i == 0) continue;
                int end = bottom - (i > 1 ? line : 0);
                int shift = end - tradeCard.end();
                require(interior(image, openCard, shift, scale) == popupPixel, "HUD popup differs from focused popup");
                require(interior(image, tradeCard, shift, scale) == tradePixel, "HUD trade card background");
                require(interior(image, tradeYes, shift, scale) == Badge.YES.fill()
                        && interior(image, tradeNo, shift, scale) == Badge.NO.fill(), "trade buttons missing");
                int yes = interior(image, acceptButton, shift, scale);
                int no = interior(image, declineButton, shift, scale);
                require((yes == Badge.YES.fill() && no == Badge.NO.fill()) == (i < 3), "HUD answer state");
                LOG.info("{}: both cards intact, player glyph pixels={}", names[i], white);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot verify " + path, e);
            }
        }
    }

    private static NativeImage loadShot(Minecraft mc, String name) {
        var path = mc.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
        try (var in = Files.newInputStream(path)) {
            return NativeImage.read(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot verify " + path, e);
        }
    }

    private void verifyAlerts(Minecraft mc) {
        int scale = mc.getWindow().getGuiScale();
        int bottom = mc.getWindow().getGuiScaledHeight() - 40;
        int h = ChatDemo.chat(mc).lineHeight();
        try (var hud = loadShot(mc, "18-hud-alerts")) {
            var colors = new ChatFormatting[]{ChatFormatting.DARK_RED, ChatFormatting.YELLOW, ChatFormatting.DARK_AQUA};
            for (int i = 0; i < colors.length; i++) {
                int rgb = hud.getPixel((initial.right() - 24) * scale, (bottom - i * h - h / 2) * scale);
                require(ARGB.opaque(rgb) == Tui.color(colors[i]), "HUD alert " + colors[i]);
            }
        }
    }

    private void verifyAlignment(Minecraft mc) {
        // Use actual framebuffer coordinates, independently of the component's layout helpers.
        int scale = mc.getWindow().getGuiScale();
        int bottom = (mc.getWindow().getGuiScaledHeight() - 40) * scale;
        int line = 9 * scale;
        int alertTop = bottom - 3 * line;
        int left = (initial.x() + 4) * scale;
        int right = (initial.right() - 8) * scale;
        try (var hud = loadShot(mc, "18-hud-alerts"); var typing = loadShot(mc, "23-typing");
             var again = loadShot(mc, "24-hud-again")) {
            int[] colors = { Tui.color(ChatFormatting.DARK_AQUA), Tui.YELLOW, Tui.color(ChatFormatting.DARK_RED) };
            int glyphs = 0, moved = 0;
            for (int y = alertTop - line; y < bottom; y++) {
                if (y >= alertTop) {
                    int expected = colors[(y - alertTop) / line];
                    require(ARGB.opaque(hud.getPixel(right, y)) == expected, "wrong highlight height at y=" + y);
                }
                for (int x = left; x < right; x++) {
                    // Compare opaque highlight fills and glyphs directly. For the translucent
                    // line above them, compare white text only so world animation is irrelevant.
                    int a = ARGB.opaque(hud.getPixel(x, y));
                    int b = ARGB.opaque(typing.getPixel(x, y));
                    int c = ARGB.opaque(again.getPixel(x, y));
                    if (y < alertTop) {
                        if (a != Tui.WHITE && b != Tui.WHITE && c != Tui.WHITE) continue;
                        glyphs++;
                    }
                    if (a != b || b != c) moved++;
                }
            }
            LOG.info("HUD -> typing -> HUD: three 9px bands, {} ordinary glyph pixels, {} differing pixels",
                    glyphs, moved);
            require(glyphs > 40 && moved == 0, "message pixels changed on focus transition");
        }
    }

    private void verifyChannels(Minecraft mc) {
        int scale = mc.getWindow().getGuiScale();
        int x = (initial.right() - 24) * scale;
        int h = ChatDemo.chat(mc).lineHeight();
        int last = initial.end() - h / 2;
        int bottom = mc.getWindow().getGuiScaledHeight() - 40;
        try (var system = loadShot(mc, "19-system"); var group = loadShot(mc, "20-distress");
             var status = loadShot(mc, "21-status")) {
            int steady = Tui.color(ChatFormatting.DARK_AQUA);
            require(ARGB.opaque(system.getPixel(x, last * scale)) == Tui.YELLOW, "system warning");
            require(ARGB.opaque(system.getPixel(x, (last - h) * scale)) == steady, "steady system status");
            require(ARGB.opaque(group.getPixel(x, last * scale)) == Tui.color(ChatFormatting.DARK_RED), "group SOS");
            require(ARGB.opaque(status.getPixel(x, (bottom - h / 2) * scale)) == steady, "core status");
        }
    }

    private void verifyBars(Minecraft mc) {
        // Compare the same world with and without chat shading. Sample both sides of
        // the header seam, and the unoccupied space between the footer label and buttons.
        int scale = mc.getWindow().getGuiScale();
        int seam = initial.y() + Tui.BAND;
        try (var shaded = loadShot(mc, "22-manager"); var world = loadShot(mc, "background-reference")) {
            for (int y : new int[]{initial.y() + 7, seam - 1, seam, seam + 3, initial.end(), initial.end() + 8}) {
                int correct = 0, samples = 0;
                int x0 = initial.x() + (y >= seam && y < initial.end() ? 240 : 108);
                for (int x = x0; x < x0 + 48; x++) {
                    int base = world.getPixel(x * scale, y * scale);
                    int pixels = shaded.getPixel(x * scale, y * scale);
                    int original = ARGB.red(base) + ARGB.green(base) + ARGB.blue(base);
                    int actual = ARGB.red(pixels) + ARGB.green(pixels) + ARGB.blue(pixels);
                    if (original < 30) continue;
                    samples++;
                    if (Math.abs(actual - original * (1.0 - originalOpacity)) < 7) correct++;
                }
                LOG.info("Shared alpha {} at y={} matches {}/{} pixels", originalOpacity, y, correct, samples);
                require(samples > 4 && correct * 2 > samples, "wrong chat or bar opacity at y=" + y);
            }
        }
    }

    private static int interior(NativeImage image, Tui.Rect box, int shift, int scale) {
        // Sample the fill, clear of the nine-slice frame or badge border and centered text.
        int x = box.x() + (box.w() > 80 ? 12 : 3);
        return ARGB.opaque(image.getPixel(x * scale, (box.y() + box.h() / 2 + shift) * scale));
    }

    private static void checkColors() {
        var dark = Highlight.reminder(ChatFormatting.DARK_BLUE, 1, 0);
        require(dark.foreground() == Tui.WHITE, "dark contrast");
        require(Highlight.solid(ChatFormatting.GOLD).whiteAlpha(0) == 0, "solid highlight");
        for (int count : new int[] {0, 1, 2, 3, 5}) {
            Highlight h = Highlight.reminder(ChatFormatting.GOLD, count, 0);
            int starts = 0, last = 0;
            for (long t = 0; t <= (count + 1) * Highlight.PERIOD_MS; t++) {
                int alpha = h.whiteAlpha(t);
                if (alpha == 255 && last == 0) starts++;
                else require(alpha <= last, "flash grew between pulses");
                last = alpha;
            }
            require(starts == count && last == 0, "flash count " + count);
        }
        require(dark.whiteAlpha(Highlight.WHITE_MS + 70) < 26, "exponential reveal too slow");
        var motion = new ChatScroll();
        motion.move(31.5, 90, 100);
        double reading = motion.position(145);
        motion.added(12);
        require(Math.abs(motion.position(145) - reading - 12) < 0.001, "anchor during travel");
        motion.move(-3.25, 90, 145);
        require(Math.abs(motion.position(145) - reading - 12) < 0.001, "reversal jumped");
        require(motion.position(500) == 40.25, "animation end");
    }

    private void verifyFrames(Minecraft mc) {
        int scale = mc.getWindow().getGuiScale();
        String[] shots = { "00a-white", "00b-fade", "01-chat", "00c-second", "00d-third" };
        int[] targets = { Tui.color(ChatFormatting.YELLOW), Tui.color(ChatFormatting.DARK_RED) };
        for (int i = 0; i < shots.length; i++) {
            var path = mc.gameDirectory.toPath().resolve("screenshots").resolve(shots[i] + ".png");
            try (var in = Files.newInputStream(path); var image = NativeImage.read(in)) {
                for (int r = 0; r < targets.length; r++) {
                    int h = ChatDemo.chat(mc).lineHeight();
                    int top = initial.end() - (2 - r) * h;
                    int y = top + h / 2;
                    int rgb = ARGB.opaque(image.getPixel((initial.right() - 80) * scale, y * scale));
                    int target = targets[r];
                    LOG.info("Pixel {} row {} = {}", shots[i], r, Integer.toHexString(rgb));
                    boolean whiteFrame = i == 0 || i >= 3 && r == 1;
                    if (whiteFrame) require(rgb == Tui.WHITE, "white flash " + i);
                    else if (i == 1) require(ARGB.red(rgb) >= ARGB.red(target) && ARGB.blue(rgb) < 255
                            && ARGB.blue(rgb) > ARGB.blue(target), "exponential transition");
                    else require(rgb == target, "settled target color");
                    int edge = ARGB.opaque(image.getPixel((initial.right() - 1) * scale, y * scale));
                    int inside = ARGB.opaque(image.getPixel((initial.right() - 3) * scale, y * scale));
                    require(inside == rgb && ARGB.red(edge) == ARGB.green(edge)
                            && ARGB.red(edge) == ARGB.blue(edge), "right edge or gray thumb");
                    boolean black = false, white = false, shadow = false;
                    for (int x = initial.x() * scale; x < (initial.right() - 4) * scale; x++) {
                        for (int p = top * scale; p < (top + h) * scale; p++) {
                            int pixel = ARGB.opaque(image.getPixel(x, p));
                            if (whiteFrame) require(pixel == Tui.WHITE, "white phase exposed text or badges");
                            if (x >= (initial.x() + 85) * scale) continue;
                            if (pixel == Tui.BLACK) black = true;
                            if (pixel == Tui.WHITE) white = true;
                            if (ARGB.red(pixel) > 0 && ARGB.red(pixel) < ARGB.red(target) - 1) shadow = true;
                        }
                    }
                    if (!whiteFrame && i != 1) require((r == 0 ? black : white) && shadow, "missing contrast or shadow");
                    if (i == 1) require(!black, "text did not fade with background");
                }
                int steadyY = initial.end() - 3 * ChatDemo.chat(mc).lineHeight() + 1;
                int steady = ARGB.opaque(image.getPixel((initial.right() - 24) * scale, steadyY * scale));
                require(steady == Tui.color(ChatFormatting.DARK_AQUA), "steady system highlight must never flash");
                int yes = interior(image, acceptButton, 0, scale);
                int no = interior(image, declineButton, 0, scale);
                require(yes == Badge.YES.fill() && no == Badge.NO.fill(), "muted badge colors");
                popupPixel = interior(image, openCard, 0, scale);
                require(ARGB.red(popupPixel) < 100 && ARGB.red(popupPixel) == ARGB.green(popupPixel), "dark popup");
                tradePixel = interior(image, tradeCard, 0, scale);
                require(tradePixel == 0xFFB98F2C, "expected vanilla box_obtained gold");
                require(interior(image, tradeYes, 0, scale) == Badge.YES.fill()
                        && interior(image, tradeNo, 0, scale) == Badge.NO.fill(), "trade buttons flashed");
                if (i == 2) LOG.info("Popup {}, trade {}, scrollbar at x={}",
                        Integer.toHexString(popupPixel), Integer.toHexString(tradePixel), initial.right() - 1);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot verify " + path, e);
            }
        }
    }

    private static void click(LtsxChatScreen s, Tui.Hit hit) {
        Tui.Rect r = Objects.requireNonNull(hit, "missing button").bounds();
        var event = new MouseButtonEvent(r.x() + r.w() / 2.0, r.y() + r.h() / 2.0, new MouseButtonInfo(0, 0));
        require(s.mouseClicked(event, false), "click " + hit.id());
        s.mouseReleased(event);
    }
    private static void require(boolean test, String reason) {
        if (!test) throw new IllegalStateException(reason);
    }
    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1,
                message -> LOG.info("Screenshot {}", message.getString()));
    }
}
