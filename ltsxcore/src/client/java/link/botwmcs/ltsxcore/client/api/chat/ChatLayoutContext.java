package link.botwmcs.ltsxcore.client.api.chat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import org.jspecify.annotations.Nullable;

/** 本轮排版的只读参数，单位为 GUI 像素。不要跨资源重载保留字体。 */
public record ChatLayoutContext(Font font, int width, int lineHeight, int baselineOffset,
                                @Nullable GuiMessageTag tag, boolean chatColors) {}
