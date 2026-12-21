package link.botwmcs.ltsxcore.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import link.botwmcs.ltsxcore.client.gui.ChatSuggestion;
import link.botwmcs.ltsxcore.client.gui.LtsxChatScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CommandSuggestions.class)
abstract class CommandSuggestionsMixin {
    @Shadow @Final private Screen screen;
    @Shadow @Final private EditBox input;
    @Shadow @Final private Minecraft minecraft;
    @Shadow private boolean messagesAllowed;
    @Shadow private boolean allowSuggestions;
    @Shadow private boolean keepSuggestions;
    @Shadow private CompletableFuture<Suggestions> pendingSuggestions;
    @Unique private boolean ltsxcore$custom;

    @Inject(method = "updateCommandInfo", at = @At("RETURN"))
    private void ltsxcore$offerChatSuggestions(CallbackInfo ci) {
        if (!(screen instanceof LtsxChatScreen chat) || !chat.owns(input)) return;
        var original = (CommandSuggestions) (Object) this;
        // Vanilla keeps the old popup for repeated Tab. A custom choice closes its list.
        if (ltsxcore$custom && keepSuggestions) {
            original.hide();
            input.setSuggestion(null);
        }
        Suggestions choices = chat.updateSuggestions(original, messagesAllowed);
        ltsxcore$custom = choices != null;
        if (choices == null) return;
        pendingSuggestions = CompletableFuture.completedFuture(choices);
        if (!keepSuggestions && allowSuggestions && minecraft.options.autoSuggestions().get()) {
            original.showSuggestions(false);
        }
    }

    // A server response may arrive after switching from a command to ordinary text.
    @ModifyArg(method = "updateCommandInfo", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;thenAccept(Ljava/util/function/Consumer;)" +
                    "Ljava/util/concurrent/CompletableFuture;"))
    private Consumer<Suggestions> ltsxcore$onlyCurrentRequest(Consumer<Suggestions> callback) {
        if (!(screen instanceof LtsxChatScreen)) return callback;
        var request = pendingSuggestions;
        return result -> {
            if (request == pendingSuggestions) callback.accept(result);
        };
    }

    @ModifyExpressionValue(method = "showSuggestions", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/gui/screens/Screen;height:I"))
    private int ltsxcore$abovePreview(int height) {
        return screen instanceof LtsxChatScreen chat ? height - chat.previewHeight() : height;
    }

    @WrapOperation(method = "showSuggestions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"))
    private int ltsxcore$measureLabel(Font font, String code, Operation<Integer> original,
                                      @Local Suggestion suggestion) {
        return suggestion instanceof ChatSuggestion entry ? entry.width(font) : original.call(font, code);
    }
}
