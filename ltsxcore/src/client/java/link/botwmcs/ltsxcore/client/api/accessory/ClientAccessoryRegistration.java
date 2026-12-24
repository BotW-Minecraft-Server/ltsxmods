package link.botwmcs.ltsxcore.client.api.accessory;

import net.minecraft.world.item.Item;

/** 每件本模块饰品最多绑定一个渲染器。 */
public interface ClientAccessoryRegistration {
    void registerRenderer(Item item, AccessoryRenderer renderer);
}
