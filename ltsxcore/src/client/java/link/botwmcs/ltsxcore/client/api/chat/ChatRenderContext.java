package link.botwmcs.ltsxcore.client.api.chat;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/**
 * 仅在本次绘制中使用。绘制、文字和鼠标坐标均相对消息左上角。
 * 不保留绘制对象，不在绘制时修改历史。需要修改卡片时使用点击或 tick 回调。
 */
public record ChatRenderContext(GuiGraphicsExtractor graphics, Font font, ActiveTextCollector text,
                                ChatLineHandle handle, int width, int height, int mouseX, int mouseY,
                                float fade, float opacity, boolean focused) {
    public boolean hovered() {
        return focused && mouseX >= 0 && mouseX < width && mouseY >= 0 && mouseY < height;
    }

    /** 给卡片 ARGB 颜色应用 HUD 淡出。text 已应用文字透明度。 */
    public int tint(int argb) {
        return ARGB.multiplyAlpha(argb, fade);
    }
}
