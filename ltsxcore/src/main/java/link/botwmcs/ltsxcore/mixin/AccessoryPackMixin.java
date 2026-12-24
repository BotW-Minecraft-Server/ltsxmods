package link.botwmcs.ltsxcore.mixin;

import link.botwmcs.ltsxcore.accessory.AccessoryPack;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(MultiPackResourceManager.class)
abstract class AccessoryPackMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static List<PackResources> ltsxcore$accessories(List<PackResources> original, PackType type,
                                                            List<PackResources> packs) {
        return AccessoryPack.append(type, original);
    }
}
