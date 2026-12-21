package link.botwmcs.ltsxcore.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.suggestion.Suggestion;
import link.botwmcs.ltsxcore.client.gui.ChatSuggestion;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CommandSuggestions.SuggestionsList.class)
abstract class SuggestionsListMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(" +
                    "Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"))
    private void ltsxcore$drawLabel(GuiGraphicsExtractor graphics, Font font, String code, int x, int y,
                                    int color, Operation<Void> original, @Local Suggestion suggestion) {
        if (suggestion instanceof ChatSuggestion entry) entry.draw(graphics, font, x, y, color);
        else original.call(graphics, font, code, x, y, color);
    }
}
