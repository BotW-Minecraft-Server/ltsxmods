package link.botwmcs.ltsxcore.client.mixin;

import link.botwmcs.ltsxcore.client.gui.LtsxChatScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.StringUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EditBox.class)
abstract class EditBoxMixin {
    @Shadow private String value;
    @Shadow private int cursorPos;
    @Shadow private int highlightPos;
    @Shadow private int displayPos;
    @Shadow @Final private Font font;

    @ModifyArg(method = "insertText", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/StringUtil;filterText(Ljava/lang/String;)Ljava/lang/String;"))
    private String ltsxcore$pasteFormatting(String text) {
        if (text.indexOf(ChatFormatting.PREFIX_CODE) < 0
                || !(Minecraft.getInstance().screen instanceof LtsxChatScreen chat)
                || !chat.owns((EditBox) (Object) this)) return text;
        String prefix = value.substring(0, Math.min(cursorPos, highlightPos));
        if ((prefix + StringUtil.filterText(text)).stripLeading().startsWith("/")) return text;
        return text.replace(ChatFormatting.PREFIX_CODE, '&');
    }

    @Inject(method = "getScreenX", at = @At("HEAD"), cancellable = true)
    private void ltsxcore$visibleAnchor(int index, CallbackInfoReturnable<Integer> cir) {
        var box = (EditBox) (Object) this;
        if (displayPos > 0 && index > 0 && index <= value.length() && !value.startsWith("/")
                && Minecraft.getInstance().screen instanceof LtsxChatScreen chat && chat.owns(box)) {
            cir.setReturnValue(box.getX() + font.width(value.substring(Math.min(displayPos, index), index)));
        }
    }
}
