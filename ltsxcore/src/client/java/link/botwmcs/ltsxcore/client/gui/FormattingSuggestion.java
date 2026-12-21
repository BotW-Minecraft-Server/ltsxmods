package link.botwmcs.ltsxcore.client.gui;

import java.util.List;
import link.botwmcs.ltsxcore.api.chat.ChatCandidate;
import link.botwmcs.ltsxcore.api.chat.ChatSuggestionContext;
import link.botwmcs.ltsxcore.api.chat.LtsxChatFormatting;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Built-in provider using the same registration and rendering API as other modules. */
public final class FormattingSuggestion {
    private static final String KEY = "ltsxcore.chat.format.";

    private FormattingSuggestion() {}

    public static List<ChatCandidate> suggest(ChatSuggestionContext input) {
        if (!input.canCompleteFormatting()) return List.of();
        return LtsxChatFormatting.suggestions("&").stream()
                .map(code -> new ChatCandidate(input.cursor() - 1, code,
                        Component.literal(code + "  ").append(name(code)), tooltip(code)))
                .toList();
    }

    private static Component name(String code) {
        String key = switch (code) {
            case "&#" -> "rgb";
            case "&i" -> "background";
            case "&&" -> "escape";
            default -> ChatFormatting.getByCode(code.charAt(1)).getName();
        };
        return Component.translatable(KEY + key);
    }

    private static Component tooltip(String code) {
        return switch (code) {
            case "&#" -> Component.translatable(KEY + "hint.rgb");
            case "&i" -> Component.translatable(KEY + "hint.background");
            case "&&" -> Component.translatable(KEY + "hint.escape");
            case "&r" -> Component.translatable(KEY + "hint.reset");
            default -> Component.translatable(KEY + "hint.apply", name(code), code);
        };
    }

    public static void drawIcon(ChatCandidate candidate, GuiGraphicsExtractor g, Font font, int x, int y) {
        String code = candidate.replacement();
        ChatFormatting format = ChatFormatting.getByCode(code.charAt(1));
        if (format != null && format.isColor()) {
            g.fill(x + 4, y, x + 14, y + 9, 0xFFAAAAAA);
            g.fill(x + 5, y + 1, x + 13, y + 8, 0xFF000000 | format.getColor());
        } else if (format != null && format.isFormat()) {
            g.text(font, Component.literal("Aa").withStyle(format), x + 2, y, -1);
        } else if (code.equals("&i")) {
            g.fill(x + 3, y, x + 15, y + 9, 0xFFAA0000);
            g.text(font, "A", x + 6, y + 1, 0xFFFFAA00);
        } else if (code.equals("&#")) {
            g.fill(x + 3, y + 1, x + 7, y + 8, 0xFFFF5555);
            g.fill(x + 7, y + 1, x + 11, y + 8, 0xFF55FF55);
            g.fill(x + 11, y + 1, x + 15, y + 8, 0xFF5555FF);
        } else {
            g.text(font, code.equals("&&") ? "&" : "A", x + 6, y, -1);
        }
    }
}
