package link.botwmcs.ltsxcore.client.api.accessory;

/** 在挂点的局部空间绘制，不保留跨帧资源。默认挂在躯干。 */
@FunctionalInterface
public interface AccessoryRenderer {
    void render(AccessoryRenderContext context);
    default AccessoryAnchor anchor() { return AccessoryAnchor.BODY; }

    /** 使用原版物品模型，可用于没有专用模型的饰品。 */
    static AccessoryRenderer item(AccessoryAnchor anchor) {
        java.util.Objects.requireNonNull(anchor);
        return new AccessoryRenderer() {
            @Override public AccessoryAnchor anchor() { return anchor; }
            @Override public void render(AccessoryRenderContext context) { context.drawItem(); }
        };
    }
}
