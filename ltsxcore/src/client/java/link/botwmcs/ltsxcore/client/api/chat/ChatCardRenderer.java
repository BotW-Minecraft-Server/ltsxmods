package link.botwmcs.ltsxcore.client.api.chat;

/** 在客户端线程按当前版本的数据创建一张新卡片。不要在工厂里修改聊天历史或发起业务操作。 */
@FunctionalInterface
public interface ChatCardRenderer<D> {
    CardChatLine create(D data);
}
