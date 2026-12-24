package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.impl.slots.SurvivalTrinketSlot;
import link.botwmcs.ltsxcore.accessory.TrinketsBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Native mayPlace/mayPickup otherwise report the functional slot even in cosmetic mode. */
@Mixin(SurvivalTrinketSlot.class)
abstract class AccessoryMenuMixin {
    @ModifyExpressionValue(method = {"mayPlace", "mayPickup"}, at = @At(value = "FIELD",
            target = "Leu/pb4/trinkets/impl/slots/SurvivalTrinketSlot;ref:Leu/pb4/trinkets/api/TrinketSlotAccess;"))
    private TrinketSlotAccess ltsxcore$layer(TrinketSlotAccess ref) {
        if (((SurvivalTrinketSlot) (Object) this).isDecorativeMode()
                && TrinketsBridge.position(ref.slotType().getId(), ref.index(), true) != null) {
            return ref.inventory().getCosmeticSlotAccess(ref.index());
        }
        return ref;
    }
}
