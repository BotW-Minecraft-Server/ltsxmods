package link.botwmcs.ltsxcore.client.chat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import static link.botwmcs.ltsxcore.client.chat.Tui.Rect;

/** These sprites are vanilla. Their .mcmeta files define the borders and nine-slice behavior. */
final class VanillaPanel {
    private static final Identifier POPUP = Identifier.withDefaultNamespace("popup/background");
    private static final Identifier TRADE = Identifier.withDefaultNamespace("advancements/box_obtained");

    static void trade(GuiGraphicsExtractor g, Rect box, float opacity) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, TRADE, box.x(), box.y(), box.w(), box.h(), opacity);
    }

    static void popup(GuiGraphicsExtractor g, Rect box, float opacity) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, POPUP, box.x(), box.y(), box.w(), box.h(), opacity);
    }
}
