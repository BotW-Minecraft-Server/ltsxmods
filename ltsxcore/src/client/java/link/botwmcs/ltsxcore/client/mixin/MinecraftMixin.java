package link.botwmcs.ltsxcore.client.mixin;

import link.botwmcs.ltsxcore.client.gui.LtsxChatScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Let vanilla choose the draft and prefix. SleepingChatScreen has its own factory.
    @ModifyArg(method = "openChatScreen", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;openScreen(" +
                    "Lnet/minecraft/client/gui/components/ChatComponent$ChatMethod;" +
                    "Lnet/minecraft/client/gui/screens/ChatScreen$ChatConstructor;)V"))
    private ChatScreen.ChatConstructor<?> ltsxcore$chatFactory(ChatScreen.ChatConstructor<?> original) {
        return LtsxChatScreen::new;
    }
}
