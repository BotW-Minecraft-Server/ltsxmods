package link.botwmcs.ltsxcore.api.networking;

/** SENT 仅表示本地已交给连接，业务确认需要单独的回执。 */
public enum NetworkSendResult {
    SENT, NOT_RUNNING, DISCONNECTED, UNSUPPORTED, RATE_LIMITED, INVALID_CONTENT
}
