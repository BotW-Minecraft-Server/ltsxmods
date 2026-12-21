package link.botwmcs.ltsxcore.client.gui;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import link.botwmcs.ltsxcore.api.chat.ChatCandidate;
import link.botwmcs.ltsxcore.client.api.chat.ChatSuggestionIcon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/** Vanilla insertion and tooltip semantics with a separately rendered label and optional icon. */
public final class ChatSuggestion extends Suggestion {
    private static final int ICON_WIDTH = 20;
    private final ChatCandidate candidate;
    private final int labelOffset;
    private @Nullable ChatSuggestionIcon icon;

    ChatSuggestion(StringRange range, ChatCandidate candidate, @Nullable ChatSuggestionIcon icon, boolean icons) {
        super(range, candidate.replacement(), candidate.tooltip());
        this.candidate = candidate;
        this.icon = icon;
        this.labelOffset = icons ? ICON_WIDTH : 0;
    }

    public int width(Font font) {
        return labelOffset + font.width(candidate.label()) + 4;
    }

    public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int color) {
        if (icon != null) {
            graphics.pose().pushMatrix();
            graphics.enableScissor(x, y, x + ICON_WIDTH, y + font.lineHeight);
            try {
                icon.draw(candidate, graphics, font, x, y);
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger("ltsxcore/chat").warn("Chat suggestion icon {} failed with {}",
                        icon.getClass().getName(), failure.getClass().getName());
                icon = null;
            } finally {
                graphics.disableScissor();
                graphics.pose().popMatrix();
            }
        }
        graphics.text(font, candidate.label(), x + labelOffset, y, color);
    }
}
