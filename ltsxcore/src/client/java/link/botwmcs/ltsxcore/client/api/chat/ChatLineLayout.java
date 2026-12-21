package link.botwmcs.ltsxcore.client.api.chat;

import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 客户端缓存到下一次重排的布局，原点在左上角。高度为固定正整数，绘制对象仅当前回调有效。 */
public interface ChatLineLayout {
    int height();

    /** 所有背景先于文字绘制，避免压住相邻行的字形或下划线。 */
    default void renderBackground(GuiGraphicsExtractor graphics, float opacity) {}

    void render(ChatRenderContext context);

    /** 末行原版消息标记的水平锚点。 */
    default int lastLineWidth() { return 0; }

    /** 按绘制时相同的局部坐标提交可交互文本，用于原版链接与插入操作。 */
    default void captureClickableText(ActiveTextCollector output) {}
}
