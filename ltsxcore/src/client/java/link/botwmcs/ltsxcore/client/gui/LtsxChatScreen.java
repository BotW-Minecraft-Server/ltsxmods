package link.botwmcs.ltsxcore.client.gui;

import com.mojang.brigadier.suggestion.Suggestions;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionContext;
import link.botwmcs.ltsxcore.api.chat.LtsxChatFormatting;
import link.botwmcs.ltsxcore.client.gui.components.LtsxChatComponent;
import link.botwmcs.ltsxcore.client.gui.components.chat.ChatInputPreview;
import link.botwmcs.ltsxcore.client.gui.utils.animations.SlideAnimate;
import link.botwmcs.ltsxcore.client.mixin.EditBoxAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** The original EditBox remains the sole source for editing, history, drafts and submission. */
public final class LtsxChatScreen extends ChatScreen {
    private CommandSuggestions suggestions;
    private @Nullable ChatInputPreview preview;
    private final SlideAnimate slide = new SlideAnimate(150, 110);
    private @Nullable ChatInputPreview displayedPreview;
    private int displayedCursor;
    private Language language;
    private boolean colors;
    private double lineSpacing;
    private int lastCursor = -1;

    public LtsxChatScreen(String initial, boolean isDraft) {
        super(initial, isDraft);
    }

    @Override
    protected void init() {
        preview = null;
        super.init();
        // Registered last so the draft and Brigadier formatters always take precedence.
        input.addFormatter((text, offset) -> preview == null ? null : preview.highlight(text, offset));
    }

    public boolean owns(EditBox box) {
        return box == input;
    }

    /** Called after vanilla has classified the input and checked its restrictions. */
    public @Nullable Suggestions updateSuggestions(CommandSuggestions original, boolean messagesAllowed) {
        suggestions = original;
        colors = minecraft.options.chatColors().get();
        double spacing = minecraft.options.chatLineSpacing().get();
        String value = input.getValue();
        if (!messagesAllowed || !colors || !(minecraft.gui.getChat() instanceof LtsxChatComponent chat)) {
            slide.clear();
            displayedPreview = null;
            preview = null;
        } else if (value.indexOf('&') < 0 || value.stripLeading().startsWith("/")) {
            preview = null;
        } else if (preview == null || language != Language.getInstance() || spacing != lineSpacing
                || !value.equals(preview.parsed().source())) {
            preview = chat.createInputPreview(LtsxChatFormatting.parseInput(value));
        }
        lineSpacing = spacing;
        language = Language.getInstance();
        lastCursor = completionCursor();
        if (!messagesAllowed || lastCursor < 0) return null;
        return ChatSuggestionProviders.collect(new ChatSuggestionContext(value, lastCursor,
                preview != null && preview.parsed().canComplete(lastCursor)));
    }

    private boolean hasSelection() {
        // Backspace calls the edit responder before moving the selection anchor into the shortened text.
        // Compare positions directly so getHighlighted() never slices with the old anchor.
        return input.getCursorPosition() != ((EditBoxAccess) input).ltsxcore$getHighlightPos();
    }

    private int completionCursor() {
        int cursor = input.getCursorPosition();
        String text = input.getValue();
        if (cursor == 0 || text.isBlank() || text.stripLeading().startsWith("/") || hasSelection()
                || (cursor < text.length() && Character.isLowSurrogate(text.charAt(cursor)))) return -1;
        return cursor;
    }

    // Moving the caret and changing the selection do not invoke the vanilla edit responder.
    private void refreshCursor() {
        if (lastCursor != completionCursor() || language != Language.getInstance()
                || colors != minecraft.options.chatColors().get()
                || (preview != null && lineSpacing != minecraft.options.chatLineSpacing().get())) {
            suggestions.updateCommandInfo();
        }
    }

    public int previewHeight() {
        if (preview == null || !input.getValue().equals(preview.parsed().source())) return 0;
        return Mth.ceil(preview.height() * minecraft.options.chatScale().get().floatValue());
    }

    @Override
    public void moveInHistory(int direction) {
        super.moveInHistory(direction);
        // Vanilla disables suggestions after restoring an entry but leaves its ghost suffix behind.
        if (lastCursor >= 0 && !suggestions.isVisible()) input.setSuggestion(null);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (event.codepoint() == ChatFormatting.PREFIX_CODE && !input.getValue().stripLeading().startsWith("/")) {
            event = new CharacterEvent('&');
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        refreshCursor();
        boolean handled = super.keyPressed(event);
        refreshCursor();
        return handled;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        refreshCursor();
        if (super.mouseClicked(event, doubleClick)) {
            refreshCursor();
            return true;
        }
        if (minecraft.gui.getChat() instanceof LtsxChatComponent chat && chat.mouseClicked(event, doubleClick)) {
            setFocused(input);
            return true;
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        refreshCursor();
        // A closing row can share space with a new suggestion list. Keep vanilla controls on top.
        boolean visible = preview != null && preview.height() > 0;
        float reveal = slide.update(visible);
        if (visible) {
            displayedPreview = preview;
            displayedCursor = input.getCursorPosition();
        } else if (reveal == 0) {
            displayedPreview = null;
        } else {
            drawPreview(graphics, reveal);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        if (visible && reveal > 0) drawPreview(graphics, reveal);
        if (preview == null || suggestions.isVisible() || isDraft || hasSelection()) return;
        int cursor = input.getCursorPosition();
        String digits = preview.parsed().partialRgb(cursor);
        if (digits == null) return;
        String hint = "RGB #" + digits + "_".repeat(6 - digits.length());
        int w = font.width(hint);
        int x = Mth.clamp(input.getScreenX(cursor - digits.length() - 2), 2, width - w - 2);
        int y = input.getY() - 2 - previewHeight() - CommandSuggestions.LINE_HEIGHT - 1;
        graphics.fill(x - 2, y, x + w + 2, y + CommandSuggestions.LINE_HEIGHT, USAGE_BACKGROUND_COLOR);
        graphics.text(font, hint, x, y + 2, 0xFFAAAAAA);
    }

    private void drawPreview(GuiGraphicsExtractor graphics, float reveal) {
        if (displayedPreview != null && minecraft.gui.getChat() instanceof LtsxChatComponent chat) {
            displayedPreview.draw(graphics, input.getY() - 2, Math.min(width, chat.backgroundWidth()),
                    minecraft.options.chatScale().get().floatValue(), displayedCursor, reveal);
        }
    }
}
