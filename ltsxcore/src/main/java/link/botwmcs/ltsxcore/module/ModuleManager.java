package link.botwmcs.ltsxcore.module;

import com.mojang.brigadier.CommandDispatcher;
import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.networking.NetworkMetrics;
import link.botwmcs.ltsxcore.networking.NetworkRegistry;
import link.botwmcs.ltsxcore.networking.NetworkSession;
import link.botwmcs.ltsxcore.command.CommandTree;
import link.botwmcs.ltsxcore.permission.PermissionSession;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Fabric 平台回调的接入点。索引按服务器对象身份区分，不在索引锁内执行模块代码。 */
public final class ModuleManager {
    private final ModuleCatalog catalog;
    private final Path sqliteLibrary;
    private final List<ModuleDirectory.Metadata> inventory;
    private final Map<MinecraftServer, ModuleSession> sessions = Collections.synchronizedMap(new IdentityHashMap<>());

    public ModuleManager(FabricLoader loader, Optional<Map<String, String>> expectedEntrypoints,
                         Map<String, String> modVersions, Path sqliteLibrary) {
        this.sqliteLibrary = sqliteLibrary;
        catalog = ModuleCatalog.discover(loader, expectedEntrypoints);
        inventory = catalog.inventory(loader, modVersions);
        LoggerFactory.getLogger("ltsxcore/module").info("LTSX module declarations frozen: {}",
                catalog.modules().stream().map(ModuleCatalog.Definition::id).toList());
    }

    public boolean hasCommands() {
        return catalog.hasCommands();
    }

    public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                 CommandBuildContext context, Commands.CommandSelection selection) {
        var tree = new CommandTree(context, this::runningModule);
        tree.addModule(CoreCommands.PATH, CoreCommands.ROUTES);
        for (var module : catalog.modules()) {
            if (!module.commands().isEmpty()) tree.addModule(module.id(), module.commands());
        }
        tree.install(dispatcher);
    }

    private RunningModule runningModule(MinecraftServer server, String id) {
        if (server == null || !server.isSameThread()) return null;
        var session = sessions.get(server);
        return session == null ? null : session.runningModule(id);
    }

    public void permissions(MinecraftServer server, Consumer<PermissionSession> callback) {
        checkThread(server);
        var session = sessions.get(server);
        var permissions = session == null ? null : session.permissions();
        if (permissions != null) callback.accept(permissions);
    }

    public NetworkRegistry registry() { return catalog.network(); }

    public NetworkSession networking(MinecraftServer server) {
        checkThread(server);
        var session = sessions.get(server);
        return session == null ? null : session.networking();
    }

    /** 配置阶段可能位于网络线程，仅取已发布的计数器。 */
    public NetworkMetrics networkMetrics(MinecraftServer server) {
        var session = sessions.get(server);
        var network = session == null ? null : session.networking();
        return network == null ? null : network.metrics();
    }

    public void starting(MinecraftServer server) {
        checkThread(server);
        var session = new ModuleSession(inventory, FabricLoader.getInstance().getConfigDir(), sqliteLibrary);
        if (sessions.putIfAbsent(server, session) != null) {
            throw new IllegalStateException("Duplicate SERVER_STARTING");
        }
    }

    public void started(MinecraftServer server) {
        checkThread(server);
        var session = sessions.get(server);
        if (session == null) throw new IllegalStateException("Missing SERVER_STARTING");
        try {
            session.start(server, LtsxCore.releaseId(), server::getPlayerCount, catalog);
        } catch (RuntimeException | Error failure) {
            if (session.failed()) sessions.remove(server, session);
            throw failure;
        }
    }

    public void tick(MinecraftServer server) {
        checkThread(server);
        var session = sessions.get(server);
        if (session != null) session.tick();
    }

    public void stopping(MinecraftServer server) {
        checkThread(server);
        var session = sessions.get(server);
        if (session != null) session.stopping();
    }

    public void stopped(MinecraftServer server) {
        checkThread(server);
        var session = sessions.remove(server);
        if (session != null) session.stop();
    }

    private static void checkThread(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Lifecycle callback outside the server thread");
    }
}
