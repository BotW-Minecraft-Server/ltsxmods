package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

@Mixin(ServerFunctionManager.class)
abstract class ServerFunctionMixin {
    @WrapOperation(method = "execute",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/Commands;executeCommandInContext(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/function/Consumer;)V"))
    private void ltsxcore$dispatchFunction(CommandSourceStack stack, Consumer<ExecutionContext<CommandSourceStack>> work,
                                         Operation<Void> original) {
        CommandOrigin.fromFunction(stack, () -> original.call(stack, work));
    }
}
