package link.botwmcs.ltsxcore.client.gui.components;

import java.util.List;
import java.util.function.Predicate;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.chat.ChatMessageId;
import link.botwmcs.ltsxcore.api.chat.LtsxChatFormatting.ParsedInput;
import link.botwmcs.ltsxcore.client.api.chat.ChatLine;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineHandle;
import link.botwmcs.ltsxcore.client.api.chat.ChatLineId;
import link.botwmcs.ltsxcore.client.api.chat.ComponentChatLine;
import link.botwmcs.ltsxcore.client.api.chat.ClientChat;
import link.botwmcs.ltsxcore.client.api.networking.ClientNetworking;
import link.botwmcs.ltsxcore.client.module.ClientRegistrations;
import link.botwmcs.ltsxcore.client.gui.components.chat.ChatInputPreview;
import link.botwmcs.ltsxcore.client.mixin.ChatComponentAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** Owns the received lines. Sent history, drafts and screen lifecycle remain in ChatComponent. */
public final class LtsxChatComponent extends ChatComponent {
    private final Minecraft client;
    private final ChatHistory history;
    private @Nullable ChatFrame frame;

    public LtsxChatComponent(Minecraft client) {
        super(client);
        this.client = client;
        this.history = new ChatHistory(client);
    }

    public static LtsxChatComponent get() {
        var client = Minecraft.getInstance();
        if (!client.isSameThread()) throw new IllegalStateException("Chat requires the client thread");
        if (client.gui == null || !(client.gui.getChat() instanceof LtsxChatComponent chat)) {
            throw new IllegalStateException("LTSX chat is not available");
        }
        return chat;
    }

    // The HUD can survive a Play connection. Never give a module the long-lived component as its view.
    private View view = new View(null);

    public ClientChat view() {
        return view;
    }

    public void beginSession(ClientNetworking session) {
        view = new View(session);
    }

    public void endSession() {
        view = new View(null);
        // Preserve local history across reconfiguration, with fresh handles and no remote deliveries.
        history.restore(history.save());
        frame = null;
    }

    private final class View implements ClientChat {
        private final @Nullable ClientNetworking session;

        private View(@Nullable ClientNetworking session) {
            this.session = session;
        }

        private void check() {
            history.checkThread();
            if (view != this || get() != LtsxChatComponent.this || (session != null && !session.isCurrent())) {
                throw new IllegalStateException("Inactive chat view");
            }
        }

        @Override public ChatLineHandle addLine(ChatLine line) {
            return addLine(LtsxCore.MOD_ID, line);
        }

        @Override public ChatLineHandle addLine(String moduleId, ChatLine line) {
            check();
            if (moduleId.isBlank()) throw new IllegalArgumentException("Empty chat module ID");
            var message = new GuiMessage(client.gui.getGuiTicks(), line.content(), null, GuiMessageSource.SYSTEM_CLIENT, null);
            return history.add(message, line, moduleId, null);
        }

        @Override public boolean scrollTo(ChatLineId id) {
            check();
            return LtsxChatComponent.this.scrollTo(id);
        }

        @Override public void scrollToBottom() {
            check();
            resetChatScroll();
        }
    }

    public ChatLineHandle addRemote(String moduleId, ChatMessageId id, ChatLine line) {
        history.checkThread();
        var message = new GuiMessage(client.gui.getGuiTicks(), line.content(), null, GuiMessageSource.SYSTEM_SERVER, null);
        return history.add(message, line, moduleId, id);
    }

    public boolean replaceRemote(ChatLineHandle handle, long revision, ChatLine line) {
        return history.replaceRemote(handle, revision, line);
    }

    @Override public void addClientSystemMessage(Component text) {
        receive(text, null, GuiMessageSource.SYSTEM_CLIENT, GuiMessageTag.systemSinglePlayer());
    }

    @Override public void addServerSystemMessage(Component text) {
        receive(text, null, GuiMessageSource.SYSTEM_SERVER, GuiMessageTag.systemSinglePlayer());
    }

    @Override public void addPlayerMessage(Component text, @Nullable MessageSignature signature, @Nullable GuiMessageTag tag) {
        receive(text, signature, GuiMessageSource.PLAYER, tag);
    }

    private void receive(Component text, @Nullable MessageSignature signature, GuiMessageSource source,
                         @Nullable GuiMessageTag tag) {
        var message = new GuiMessage(client.gui.getGuiTicks(), text, signature, source, tag);
        var handle = history.add(message, ComponentChatLine.received(message), LtsxCore.MOD_ID, null);
        if (handle.isPresent()) {
            ((ChatComponentAccess) (Object) this).ltsxcore$logChatMessage(message);
            ClientRegistrations.RECEIVED.invoker().onReceived(message, handle);
        }
    }

    @Override public void setVisibleMessageFilter(Predicate<GuiMessage> filter) {
        history.filter(filter);
    }

    @Override public void tick() {
        history.tick(client.gui.getGuiTicks());
    }

    @Override public void deleteMessage(MessageSignature signature) {
        history.delete(signature, client.gui.getGuiTicks());
    }

    @Override public void clearMessages(boolean clearHistory) {
        super.clearMessages(clearHistory);
        history.clear();
        frame = null;
    }

    private static final class Saved extends State {
        final State vanilla;
        final List<ChatHistory.Saved> entries;

        Saved(State vanilla, List<ChatHistory.Saved> entries) {
            super(List.of(), List.of(), List.of());
            this.vanilla = vanilla;
            this.entries = entries;
        }
    }

    @Override public State storeState() {
        return new Saved(super.storeState(), history.save());
    }

    @Override public void restoreState(State state) {
        frame = null;
        if (state instanceof Saved saved) {
            super.restoreState(saved.vanilla);
            history.restore(saved.entries);
        } else {
            super.restoreState(state);
            history.clear();
        }
    }

    @Override public void rescaleChat() {
        history.invalidate();
        frame = null;
    }

    @Override public void resetChatScroll() {
        history.reset();
        frame = null;
    }

    private ChatHistory.Metrics metrics() {
        var options = client.options;
        double spacing = options.chatLineSpacing().get();
        int width = Mth.floor(getWidth(options.chatWidth().get()) / options.chatScale().get());
        return new ChatHistory.Metrics(client.font, Language.getInstance(), width,
                (int) (client.font.lineHeight * (1 + spacing)), (int) Math.round(8 + 4 * spacing),
                options.chatColors().get());
    }

    @Override public void scrollChat(int lines) {
        scrollPixels(Math.clamp((long) lines * metrics().lineHeight(), Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

    public void scrollPixels(int pixels) {
        var metrics = metrics();
        int viewport = getLinesPerPage() * metrics.lineHeight();
        history.layout(metrics, viewport);
        history.scroll(pixels, viewport);
        frame = null;
    }

    private boolean scrollTo(ChatLineId id) {
        history.checkThread();
        var metrics = metrics();
        int viewport = getLinesPerPage() * metrics.lineHeight();
        for (var row : history.layout(metrics, viewport)) {
            if (row.handle().id().equals(id)) {
                history.scroll(row.bottom() - history.offset(), viewport);
                frame = null;
                return true;
            }
        }
        return false;
    }

    /** Full painted width including the scaled gutters, even with an empty history. */
    public float backgroundWidth() {
        var options = client.options;
        return ChatFrame.backgroundWidth(getWidth(options.chatWidth().get()), options.chatScale().get().floatValue());
    }

    public ChatInputPreview createInputPreview(ParsedInput parsed) {
        var metrics = metrics();
        return new ChatInputPreview(parsed, metrics.font(), metrics.lineHeight(), metrics.baseline());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, int ticks, int mx, int my,
                                   DisplayMode mode, boolean insertion) {
        var metrics = metrics();
        int viewport = getLinesPerPage() * metrics.lineHeight();
        var rows = history.layout(metrics, viewport);
        var options = client.options;
        var view = new ChatFrame(options.chatScale().get().floatValue(), getWidth(options.chatWidth().get()),
                graphics.guiHeight(), viewport, metrics, history, rows, mode, ticks, client.getChatListener().queueSize());
        frame = mode.foreground ? view : null;
        view.draw(graphics, font, mx, my, insertion, options.chatOpacity().get().floatValue() * 0.9F + 0.1F,
                options.textBackgroundOpacity().get().floatValue());
    }

    @Override
    public void captureClickableText(ActiveTextCollector output, int height, int ticks, DisplayMode mode) {
        if (frame != null && mode.foreground && !history.dirty()) frame.capture(output);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return frame != null && !history.dirty() && isChatFocused() && frame.click(event, doubleClick);
    }
}
