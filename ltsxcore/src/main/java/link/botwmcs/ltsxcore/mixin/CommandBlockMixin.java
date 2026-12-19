package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.world.level.BaseCommandBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BaseCommandBlock.class)
abstract class CommandBlockMixin {
    @WrapOperation(method = "performCommand",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/Commands;performPrefixedCommand(Lnet/minecraft/commands/CommandSourceStack;Ljava/lang/String;)V"))
    private void ltsxcore$dispatchBlock(Commands commands, CommandSourceStack stack, String text,
                                      Operation<Void> original, @Local CommandSource sender) {
        CommandOrigin.fromBlock((BaseCommandBlock) (Object) this, sender, stack,
                () -> original.call(commands, stack, text));
    }
}
