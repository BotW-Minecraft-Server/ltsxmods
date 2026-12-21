package link.botwmcs.ltsxcore.module;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.Optional;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.CommandBuild;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.command.CommandTree;
import link.botwmcs.ltsxcore.command.CoreCommandOutput;
import net.minecraft.commands.CommandSourceStack;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static link.botwmcs.ltsxcore.api.management.SnapshotScope.View.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** 保留路径使用本服处理器，独立于业务模块目录和启动回调。 */
final class CoreCommands implements ModuleLifecycle {
    static final String PATH = "core";
    static final List<CommandTree.Route<?>> ROUTES = List.of(
            new CommandTree.Route<CoreCommands>("status", SnapshotPublisher.INSPECT, (root, context, bind) ->
                    root.executes(bind.bind((core, ctx, actor) -> core.read(ctx.getSource(), actor,
                            new SnapshotScope(OVERVIEW))))),
            list("modules", MODULES),
            list("services", SERVICES),
            list("metrics", METRICS));

    private final ModuleSession session;

    CoreCommands(ModuleSession session) {
        this.session = session;
    }

    private static CommandTree.Route<CoreCommands> list(String path, SnapshotScope.View view) {
        return new CommandTree.Route<>(path, SnapshotPublisher.INSPECT, (root, context, bind) -> {
            root.executes(bind.bind((core, ctx, actor) -> core.read(ctx.getSource(), actor, new SnapshotScope(view))));
            root.then(page(bind, view, false));
            root.then(literal("module").then(argument("modId", word())
                    .executes(bind.bind((core, ctx, actor) -> core.read(ctx.getSource(), actor,
                            new SnapshotScope(view, moduleId(ctx), 1))))
                    .then(page(bind, view, true))));
        });
    }

    private static Optional<String> moduleId(CommandContext<CommandSourceStack> ctx) {
        return Optional.of(getString(ctx, "modId"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> page(CommandBuild.Binder<CoreCommands> bind,
                                                                    SnapshotScope.View view, boolean filtered) {
        return literal("page").then(argument("number", integer(1))
                .executes(bind.bind((core, ctx, actor) -> core.read(ctx.getSource(), actor,
                        new SnapshotScope(view, filtered ? moduleId(ctx) : Optional.empty(), getInteger(ctx, "number"))))));
    }

    private int read(CommandSourceStack source, ActionContext actor, SnapshotScope scope) {
        var result = session.snapshot(actor, scope);
        if (result instanceof SnapshotResult.Failure failure) {
            source.sendFailure(CoreCommandOutput.error(failure));
            return 0;
        }
        var success = (SnapshotResult.Success) result;
        source.sendSuccess(() -> CoreCommandOutput.format(success, actor.source() == ActionContext.Source.PLAYER), false);
        return 1;
    }
}
