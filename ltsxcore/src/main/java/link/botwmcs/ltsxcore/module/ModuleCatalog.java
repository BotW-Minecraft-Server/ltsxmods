package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.LtsxCore;
import link.botwmcs.ltsxcore.api.command.ModuleCommands;
import link.botwmcs.ltsxcore.api.module.LtsxModule;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.api.module.ModuleRegistration;
import link.botwmcs.ltsxcore.api.permission.PermissionRegistration;
import link.botwmcs.ltsxcore.chat.network.ChatPayloads;
import link.botwmcs.ltsxcore.command.CommandTree;
import link.botwmcs.ltsxcore.api.networking.NetworkMessage;
import link.botwmcs.ltsxcore.api.networking.NetworkRegistration;
import link.botwmcs.ltsxcore.networking.NetworkRegistry;
import link.botwmcs.ltsxcore.accessory.AccessoryCatalog;
import link.botwmcs.ltsxcore.api.accessory.AccessoryRegistration;
import link.botwmcs.ltsxcore.api.storage.StorageRegistration;
import link.botwmcs.ltsxcore.storage.StorageRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModDependency;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 进程级声明。先核对全部入口及来源，再执行声明，只有整批成功才发布工厂。 */
record ModuleCatalog(List<Definition> modules, Map<String, String> permissions, NetworkRegistry network,
                     AccessoryCatalog accessories) {
    private static final String KEY = "ltsx:module";
    private static final Set<String> PLATFORM = Set.of("fabric-api", "luckperms", "fabric-permission-api-v1",
            "trinkets_updated", "yumi_mc_core");

    record Entry(String id, String name, String version, String definition, Supplier<LtsxModule> load) {}
    record Definition(String id, String name, String version, Supplier<? extends ModuleLifecycle> factory,
                      List<CommandTree.Route<?>> commands, List<NetworkMessage<?>> messages, StorageRegistry storage) {}

    boolean hasCommands() {
        return !CoreCommands.ROUTES.isEmpty() || modules.stream().anyMatch(module -> !module.commands().isEmpty());
    }

    /** 入口表只决定谁接入生命周期。发行清单还包含没有工厂的自有原生模组。 */
    List<ModuleDirectory.Metadata> inventory(FabricLoader loader, Map<String, String> versions) {
        var managed = modules.stream().map(Definition::id).collect(Collectors.toSet());
        var ids = new TreeSet<>(versions.keySet());
        if (loader.isDevelopmentEnvironment() && versions.isEmpty()) {
            ids.add(LtsxCore.MOD_ID);
            ids.addAll(managed);
            for (String id : System.getProperty("ltsxcore.devModules", "").split(",")) {
                if (!id.isBlank() && loader.isModLoaded(id)) ids.add(id);
            }
        }
        ids.removeAll(PLATFORM);
        if (!ids.contains(LtsxCore.MOD_ID) || !ids.containsAll(managed)) {
            throw new IllegalStateException("Incomplete LTSX module inventory: " + ids);
        }
        return ids.stream().map(id -> {
            var metadata = loader.getModContainer(id).orElseThrow().getMetadata();
            var dependencies = metadata.getDependencies().stream()
                    .filter(dep -> dep.getKind() == ModDependency.Kind.DEPENDS)
                    .map(ModDependency::getModId).distinct().sorted().toList();
            var type = id.equals(LtsxCore.MOD_ID) ? ModuleDirectory.Type.CORE
                    : managed.contains(id) ? ModuleDirectory.Type.MANAGED : ModuleDirectory.Type.NATIVE;
            return new ModuleDirectory.Metadata(id, metadata.getName(),
                    versions.getOrDefault(id, metadata.getVersion().getFriendlyString()), dependencies, type);
        }).toList();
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
        nodes.put(SnapshotPublisher.INSPECT_NODE, "查看本服状态、模块、服务与指标");
        var accessories = new AccessoryCatalog();
        var modules = sorted.values().stream().map(entry -> register(entry, nodes, accessories)).toList();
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
        var catalog = new ModuleCatalog(modules, Map.copyOf(nodes), new NetworkRegistry(ChatPayloads.ALL,
                modules.stream().flatMap(module -> module.messages().stream()).toList()), accessories);
        modules.forEach(module -> module.storage().install());
        accessories.install(nodes.keySet());
        return catalog;
    }

    private static Definition register(Entry entry, Map<String, String> nodes, AccessoryCatalog accessories) {
        var registration = new Registration(entry.id(), nodes, accessories);
        try {
            entry.load().get().register(registration);
            // 即使模块捕获了自己声明时的异常，也不能发布部分有效的工厂或命令。
            if (registration.failure != null) throw registration.failure;
            if (registration.factory == null) {
                throw new IllegalStateException("Missing lifecycle factory");
            }
            return new Definition(entry.id(), entry.name(), entry.version(), registration.factory,
                    List.copyOf(registration.commands.values()), List.copyOf(registration.messages.values()), registration.storage);
        } catch (RuntimeException | Error failure) {
            throw new IllegalStateException("Failed to register " + KEY + " " + entry.id()
                    + " (" + entry.definition() + ")", failure);
        } finally {
            registration.closed = true;
            registration.storage.freeze();
        }
    }

    private static final class Registration implements ModuleRegistration, PermissionRegistration {
        private final String moduleId;
        private final Map<String, String> nodes;
        private final Thread owner = Thread.currentThread();
        private final Map<String, CommandTree.Route<?>> commands = new LinkedHashMap<>();
        private final Map<String, NetworkMessage<?>> messages = new LinkedHashMap<>();
        private final StorageRegistry storage;
        private final AccessoryRegistration accessories;
        private boolean closed;
        private IllegalStateException failure;
        private Supplier<? extends ModuleLifecycle> factory;

        Registration(String moduleId, Map<String, String> nodes, AccessoryCatalog catalog) {
            this.moduleId = moduleId;
            this.nodes = nodes;
            storage = new StorageRegistry(moduleId, this::checkOpen, this::reject);
            accessories = catalog.declarations(moduleId, this::checkOpen, this::reject);
        }

        @Override public AccessoryRegistration accessories() {
            checkOpen();
            return accessories;
        }

        @Override public StorageRegistration storage() {
            checkOpen();
            return storage;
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
        public NetworkRegistration networking() {
            checkOpen();
            return message -> {
                checkOpen();
                if (message == null || !moduleId.equals(message.id().getNamespace())) {
                    throw reject("Invalid network namespace for " + moduleId);
                }
                if (messages.putIfAbsent(message.direction() + "/" + message.id(), message) != null) {
                    throw reject("Duplicate network channel " + message.id());
                }
            };
        }

        @Override
        public PermissionRegistration permissions() {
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
