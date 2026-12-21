package link.botwmcs.ltsxcore.client.api.chat;

import link.botwmcs.ltsxcore.api.chat.ChatCandidate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 在客户端渲染线程绘制候选左侧的 20 × 9 像素区域。候选只读，绘制对象仅在本次调用有效。 */
@FunctionalInterface
public interface ChatSuggestionIcon {
    void draw(ChatCandidate candidate, GuiGraphicsExtractor graphics, Font font, int x, int y);
}
