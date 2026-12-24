package link.botwmcs.ltsxcore.api.accessory;

/** SUCCESS 表示本次预检通过或已核对服务器内存变更，存档与客户端同步随后由游戏完成。 */
public enum AccessoryResult {
    SUCCESS, UNAVAILABLE, INVALID_SLOT, INVALID_ITEM, SOURCE_CHANGED, SLOT_OCCUPIED,
    INVENTORY_FULL, EQUIP_DENIED, UNEQUIP_DENIED, PERMISSION_DENIED, BUSY, BACKEND_FAILED;

    public boolean successful() { return this == SUCCESS; }
}
