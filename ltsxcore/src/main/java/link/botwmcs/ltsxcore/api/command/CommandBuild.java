package link.botwmcs.ltsxcore.api.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;

/** 构树时只声明参数、补全和处理器。不能捕获某次开服的对象。 */
@FunctionalInterface
public interface CommandBuild<M extends ModuleLifecycle> {
    void build(LiteralArgumentBuilder<CommandSourceStack> literal, CommandBuildContext context, Binder<M> bind);

    @FunctionalInterface
    interface Binder<M extends ModuleLifecycle> {
        /** 当前子树内每个 executes 都必须使用本次构建的绑定器。 */
        Command<CommandSourceStack> bind(Handler<M> handler);
    }

    @FunctionalInterface
    interface Handler<M extends ModuleLifecycle> {
        /** 在当前服务器线程执行，返回原生 Brigadier 命令结果。 */
        int run(M module, CommandContext<CommandSourceStack> context, ActionContext action)
                throws CommandSyntaxException;
    }
}
