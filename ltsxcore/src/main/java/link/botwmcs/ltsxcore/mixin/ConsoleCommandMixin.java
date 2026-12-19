package link.botwmcs.ltsxcore.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import link.botwmcs.ltsxcore.command.CommandOrigin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.rcon.RconConsoleSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DedicatedServer.class)
abstract class ConsoleCommandMixin {
    @Shadow @Final private RconConsoleSource rconConsoleSource;

    // RCON 在 runCommand 投递的服务器线程任务内执行，不能在网络线程绑定作用域。
    @WrapOperation(method = {"handleConsoleInputs", "lambda$runCommand$0"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/Commands;performPrefixedCommand(Lnet/minecraft/commands/CommandSourceStack;Ljava/lang/String;)V"),
            require = 2, expect = 2)
    private void ltsxcore$dispatchConsole(Commands commands, CommandSourceStack source,
                                        String text, Operation<Void> original) {
        var server = (DedicatedServer) (Object) this;
        CommandOrigin.fromConsole(server, source.withSource(server) == source ? server : rconConsoleSource,
                source, () -> original.call(commands, source, text));
    }
}
