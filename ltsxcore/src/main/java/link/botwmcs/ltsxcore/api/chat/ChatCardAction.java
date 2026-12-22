package link.botwmcs.ltsxcore.api.chat;

/**
 * 同一消息版本只接收一次有效操作。执行前模块须用 context.action() 复核权限并检查当前业务状态。
 * 完成后替换或删除卡片。允许再次尝试时也须下发新版本。
 */
@FunctionalInterface
public interface ChatCardAction<D, A> {
    void handle(ChatCardActionContext<D> context, A payload);
}
