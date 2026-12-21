package link.botwmcs.ltsxcore.module;

import java.util.List;
import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.management.SnapshotResult;
import link.botwmcs.ltsxcore.api.management.SnapshotScope;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.command.CommandTree;
import link.botwmcs.ltsxcore.command.CoreCommandOutput;
import net.minecraft.commands.CommandSourceStack;

/** 保留路径使用本服处理器，独立于业务模块目录和启动回调。 */
final class CoreCommands implements ModuleLifecycle {
    static final String PATH = "core";
    static final List<CommandTree.Route<?>> ROUTES = List.of(
            new CommandTree.Route<CoreCommands>("status", SnapshotPublisher.INSPECT, (root, context, bind) ->
                    root.executes(bind.bind((core, ctx, actor) -> core.read(ctx.getSource(), actor,
                            new SnapshotScope(SnapshotScope.View.OVERVIEW))))));

    private final ModuleSession session;

    CoreCommands(ModuleSession session) {
        this.session = session;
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
