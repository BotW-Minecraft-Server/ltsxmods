package link.botwmcs.ltsxcore.client.mixin;

import link.botwmcs.ltsxcore.client.gui.components.LtsxChatComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Gui.class)
abstract class GuiMixin {
    @Redirect(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/client/gui/components/ChatComponent"))
    private ChatComponent ltsxcore$createChat(Minecraft minecraft) {
        return new LtsxChatComponent(minecraft);
    }
}
