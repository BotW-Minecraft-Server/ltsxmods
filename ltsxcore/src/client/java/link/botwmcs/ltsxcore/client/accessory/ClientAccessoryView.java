package link.botwmcs.ltsxcore.client.accessory;

import link.botwmcs.ltsxcore.accessory.AccessoryReader;
import link.botwmcs.ltsxcore.client.api.accessory.ClientAccessories;
import link.botwmcs.ltsxcore.client.api.module.ClientRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

public final class ClientAccessoryView extends AccessoryReader implements ClientAccessories {
    private final ClientRuntime runtime;
    public ClientAccessoryView(ClientRuntime runtime) { this.runtime = runtime; }

    @Override protected void validate(LivingEntity entity) {
        var level = Minecraft.getInstance().level;
        if (!runtime.isCurrent() || level == null || entity.level() != level || entity.isRemoved()
                || level.getEntity(entity.getId()) != entity) throw new IllegalStateException("Stale accessory view");
    }
}
