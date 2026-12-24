package link.botwmcs.ltsxcore.client.api.accessory;

/** 按模型的直接子部件定位。缺少部件时跳过绘制。 */
public enum AccessoryAnchor {
    HEAD("head"), BODY("body"), BACK("body"), LEFT_ARM("left_arm"), RIGHT_ARM("right_arm"),
    LEFT_LEG("left_leg"), RIGHT_LEG("right_leg");

    private final String part;
    AccessoryAnchor(String part) { this.part = part; }
    public String part() { return part; }
}
