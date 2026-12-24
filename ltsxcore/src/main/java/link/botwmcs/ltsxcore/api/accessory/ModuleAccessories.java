package link.botwmcs.ltsxcore.api.accessory;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** 仅在运行期服务器线程使用。穿脱须传递本次操作的原始玩家身份。 */
public interface ModuleAccessories extends AccessoryView {
    /** 主背包编号从 0 开始。绑定当前物品实例，换栈后拒绝使用旧来源。 */
    InventorySource source(ServerPlayer player, int index);
    AccessoryResult canEquip(ActionContext action, LivingEntity wearer, InventorySource source, AccessorySlot slot);
    AccessoryResult canUnequip(ActionContext action, LivingEntity wearer, AccessoryEntry expected);
    AccessoryResult equip(ActionContext action, LivingEntity wearer, InventorySource source, AccessorySlot slot);
    AccessoryResult quickEquip(ActionContext action, LivingEntity wearer, InventorySource source);
    AccessoryResult replace(ActionContext action, LivingEntity wearer, InventorySource source, AccessoryEntry expected);
    AccessoryResult unequip(ActionContext action, LivingEntity wearer, AccessoryEntry expected);

    /** 设置所属模块的正整数容量增量，重复提交同一来源不会叠加。仅由授权后的业务逻辑调用。 */
    AccessoryResult addSlotModifier(LivingEntity wearer, Identifier slot, Identifier source, int amount);
    AccessoryResult removeSlotModifier(LivingEntity wearer, Identifier slot, Identifier source);

    /** 对本模块已装备且可损坏的物品应用耐久损耗。 */
    AccessoryResult damage(LivingEntity wearer, AccessoryEntry expected, int amount);
}
