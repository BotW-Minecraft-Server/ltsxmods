package link.botwmcs.ltsxcore.mixin;

import eu.pb4.trinkets.impl.data.EntitySlotLoader;
import link.botwmcs.ltsxcore.accessory.AccessoryPack;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Set;

@Mixin(EntitySlotLoader.class)
abstract class AccessoryLayoutMixin {
    @Inject(method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;",
            at = @At("RETURN"))
    private void ltsxcore$verify(ResourceManager manager, ProfilerFiller profiler,
                                 CallbackInfoReturnable<Map<String, Map<String, Set<String>>>> result) {
        AccessoryPack.verifyAssignments(result.getReturnValue());
    }
}
