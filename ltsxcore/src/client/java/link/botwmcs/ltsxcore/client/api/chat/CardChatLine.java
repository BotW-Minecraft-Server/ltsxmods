package link.botwmcs.ltsxcore.client.api.chat;

/**
 * 在客户端线程绘制的交互卡片。高度使用正整数 GUI 像素，宽度由聊天栏提供。
 * 用 mouseClicked 处理局部点击。修改尺寸后调用句柄的 invalidateLayout()。
 */
public abstract class CardChatLine implements ChatLine {
    protected abstract int getHeight(ChatLayoutContext context);

    protected abstract void renderCard(ChatRenderContext context);

    @Override
    public ChatLineLayout layout(ChatLayoutContext context) {
        int pixels = getHeight(context);
        return new ChatLineLayout() {
            @Override public int height() { return pixels; }
            @Override public void render(ChatRenderContext render) { renderCard(render); }
        };
    }
}
