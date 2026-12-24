package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;

/** 仅限本模块 register 回调。注册方法返回可复用的资源 ID。 */
public interface AccessoryRegistration {
    Identifier registerGroup(SlotGroupDefinition group);
    Identifier registerSlot(SlotDefinition slot);
    void register(AccessoryDefinition definition);
}
