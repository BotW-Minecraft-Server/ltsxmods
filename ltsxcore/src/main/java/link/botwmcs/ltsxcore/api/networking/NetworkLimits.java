package link.botwmcs.ltsxcore.api.networking;

/** 单条编码上限和每连接、每 20 个服务器 tick 的尝试次数。 */
public record NetworkLimits(int maxBytes, int perWindow) {
    public NetworkLimits {
        if (maxBytes < 1 || maxBytes > 1_048_576 || perWindow < 1 || perWindow > 4096) {
            throw new IllegalArgumentException("Invalid network limits");
        }
    }
}
