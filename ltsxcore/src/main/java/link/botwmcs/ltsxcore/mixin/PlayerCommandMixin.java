package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.ParseResults;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class PlayerCommandMixin {
    @WrapOperation(method = {"performUnsignedChatCommand", "performSignedChatCommand"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/Commands;performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V"),
            require = 2, expect = 2)
    private void ltsxcore$dispatchPlayer(Commands commands, ParseResults<CommandSourceStack> parsed,
                                       String text, Operation<Void> original) {
        CommandOrigin.fromPlayer((ServerGamePacketListenerImpl) (Object) this,
                () -> original.call(commands, parsed, text));
    }
}
