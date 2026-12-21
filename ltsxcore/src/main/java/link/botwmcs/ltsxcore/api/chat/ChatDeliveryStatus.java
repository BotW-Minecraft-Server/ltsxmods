package link.botwmcs.ltsxcore.api.chat;

/** DISPLAYED 只表示客户端报告已加入历史。替换时重新进入 PENDING，后四种为终态。 */
public enum ChatDeliveryStatus {
    PENDING, DISPLAYED, REJECTED, EXPIRED, REMOVED, DISCONNECTED
}
