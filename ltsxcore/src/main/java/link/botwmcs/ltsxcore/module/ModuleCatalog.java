package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.api.command.ActionContext;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import link.botwmcs.ltsxcore.api.command.ModuleCommands;
import link.botwmcs.ltsxcore.api.module.LtsxModule;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRegistration;
import link.botwmcs.ltsxcore.api.permission.LtsxPerm;
import link.botwmcs.ltsxcore.api.permission.PermissionResult;
import link.botwmcs.ltsxcore.command.CommandTree;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Supplier;

/** 进程级声明。先核对全部入口及来源，再执行声明，只有整批成功才发布工厂。 */
record ModuleCatalog(List<Definition> modules, Map<String, String> permissions) {
    private static final String KEY = "ltsx:module";

    record Entry(String id, String name, String version, String definition, Supplier<LtsxModule> load) {}
    record Definition(String id, String name, String version, Supplier<? extends ModuleLifecycle> factory,
                      List<CommandTree.Route<?>> commands) {}

    boolean hasCommands() {
        return modules.stream().anyMatch(module -> !module.commands().isEmpty());
    }

    static ModuleCatalog discover(FabricLoader loader, Optional<Map<String, String>> expected) {
        var entries = loader.getEntrypointContainers(KEY, LtsxModule.class).stream().map(container -> {
            var provider = container.getProvider();
            var metadata = provider.getMetadata();
            var definition = container.getDefinition();
            if (provider.findPath(definition.replace('.', '/') + ".class").isEmpty()) {
                throw new IllegalStateException(metadata.getId() + " does not contain " + KEY + " " + definition);
            }
            return new Entry(metadata.getId(), metadata.getName(), metadata.getVersion().getFriendlyString(),
                    definition, container::getEntrypoint);
        }).toList();
        return freeze(entries, expected);
    }

    static ModuleCatalog freeze(List<Entry> entries, Optional<Map<String, String>> expected) {
        var sorted = new TreeMap<String, Entry>();
        var owners = new HashMap<String, String>();
        for (Entry entry : entries) {
            if (entry.id().equals("core") || entry.id().equals("ltsxcore")) {
                throw new IllegalStateException("Reserved " + KEY + " namespace: " + entry.id());
            }
            var previous = sorted.putIfAbsent(entry.id(), entry);
            if (previous != null) {
                throw new IllegalStateException("Duplicate " + KEY + " for " + entry.id()
                        + ": " + previous.definition() + " and " + entry.definition());
            }
            var owner = owners.putIfAbsent(entry.definition(), entry.id());
            if (owner != null) {
                throw new IllegalStateException(KEY + " " + entry.definition() + " claimed by "
                        + owner + " and " + entry.id());
            }
        }
        expected.ifPresent(required -> {
            var actual = new TreeMap<String, String>();
            sorted.forEach((id, entry) -> actual.put(id, entry.definition()));
            if (!required.equals(actual)) {
                throw new IllegalStateException(KEY + " mismatch: expected " + required + ", found " + actual);
            }
        });
        var nodes = new HashMap<String, String>();
        var modules = sorted.values().stream().map(entry -> register(entry, nodes)).toList();
        // 等全部模块声明完成，允许命令引用稍后登记的其他模块节点。
        for (var module : modules) {
            for (var command : module.commands()) {
                command.policy().playerNode().ifPresent(node -> {
                    if (!nodes.containsKey(node)) {
                        throw new IllegalStateException("Undeclared permission " + node
                                + " for /ltsx " + module.id() + " " + command.path());
                    }
                });
            }
        }
        return new ModuleCatalog(modules, Map.copyOf(nodes));
    }

    private static Definition register(Entry entry, Map<String, String> nodes) {
        var registration = new Registration(entry.id(), nodes);
        try {
            entry.load().get().register(registration);
            // 即使模块捕获了自己声明时的异常，也不能发布部分有效的工厂或命令。
            if (registration.failure != null) throw registration.failure;
            if (registration.factory == null) {
                throw new IllegalStateException("Missing lifecycle factory");
            }
            return new Definition(entry.id(), entry.name(), entry.version(), registration.factory,
                    List.copyOf(registration.commands.values()));
        } catch (RuntimeException | Error failure) {
            throw new IllegalStateException("Failed to register " + KEY + " " + entry.id()
                    + " (" + entry.definition() + ")", failure);
        } finally {
            registration.closed = true;
        }
    }

    private static final class Registration implements ModuleRegistration, LtsxPerm {
        private final String moduleId;
        private final Map<String, String> nodes;
        private final Thread owner = Thread.currentThread();
        private final Map<String, CommandTree.Route<?>> commands = new LinkedHashMap<>();
        private boolean closed;
        private IllegalStateException failure;
        private Supplier<? extends ModuleLifecycle> factory;

        Registration(String moduleId, Map<String, String> nodes) {
            this.moduleId = moduleId;
            this.nodes = nodes;
        }

        private void checkOpen() {
            if (Thread.currentThread() != owner || closed) {
                throw new IllegalStateException(moduleId + ": declaration outside register()");
            }
            if (failure != null) throw failure;
        }

        private IllegalStateException reject(String reason) {
            failure = new IllegalStateException(moduleId + ": " + reason);
            return failure;
        }

        @Override
        public LtsxPerm permissions() {
            checkOpen();
            return this;
        }

        @Override
        public void register(String node, String description) {
            checkOpen();
            if (node == null || !node.startsWith("ltsx." + moduleId + ".")
                    || !node.matches("ltsx[.][a-z][a-z0-9_]*([.][a-z][a-z0-9_]*)+")
                    || description == null || description.isBlank()) {
                throw reject("Invalid permission declaration during register(): " + node);
            }
            if (nodes.putIfAbsent(node, description) != null) {
                throw reject("Duplicate permission during register(): " + node);
            }
        }

        @Override
        public PermissionResult check(ServerPlayer player, String node) {
            checkOpen();
            throw reject("Cannot check permissions during register()");
        }

        @Override
        public PermissionResult check(ActionContext action, String node) {
            checkOpen();
            throw reject("Cannot check permissions during register()");
        }

        @Override
        public PermissionResult checkPolicy(ActionContext action, CommandPolicy policy) {
            checkOpen();
            throw reject("Cannot check command policies during register()");
        }

        @Override
        public <M extends ModuleLifecycle> ModuleCommands<M> lifecycle(Supplier<M> factory) {
            checkOpen();
            if (this.factory != null) throw reject("duplicate lifecycle factory");
            if (factory == null) throw reject("null lifecycle factory");
            this.factory = factory;
            return (path, policy, build) -> {
                checkOpen();
                String fullPath = "/ltsx " + moduleId + " " + path;
                if (path == null || !path.matches("[a-z][a-z0-9_-]*") || policy == null || build == null) {
                    throw reject("Invalid command declaration: " + fullPath);
                }
                if (commands.putIfAbsent(path, new CommandTree.Route<>(path, policy, build)) != null) {
                    throw reject("Duplicate command: " + fullPath);
                }
            };
        }
    }
}
