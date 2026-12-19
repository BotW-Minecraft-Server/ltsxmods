package link.botwmcs.ltsxcore.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import link.botwmcs.ltsxcore.api.command.CommandBuild;
import link.botwmcs.ltsxcore.api.command.CommandPolicy;
import link.botwmcs.ltsxcore.api.module.ModuleLifecycle;
import link.botwmcs.ltsxcore.module.RunningModule;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** 每个 Fabric 注册回调构建一棵独立的树。全部路径校验通过后才交给 dispatcher。 */
public final class CommandTree {
    private static final Logger LOGGER = LoggerFactory.getLogger("ltsxcore/command");

    public record Route<M extends ModuleLifecycle>(String path, CommandPolicy policy, CommandBuild<M> build) {}

    private final CommandBuildContext context;
    private final BiFunction<MinecraftServer, String, RunningModule> lookup;
    private final List<LiteralCommandNode<CommandSourceStack>> modules = new ArrayList<>();

    public CommandTree(CommandBuildContext context, BiFunction<MinecraftServer, String, RunningModule> lookup) {
        this.context = context;
        this.lookup = lookup;
    }

    public void addModule(String id, List<Route<?>> routes) {
        var nodes = new ArrayList<LiteralCommandNode<CommandSourceStack>>();
        for (var route : routes) {
            try {
                nodes.add(build(id, route));
            } catch (RuntimeException failure) {
                throw new IllegalStateException("Cannot build /ltsx " + id + " " + route.path(), failure);
            }
        }
        modules.add(prefix(id, nodes));
    }

    public void install(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (modules.isEmpty()) return;
        if (dispatcher.getRoot().getChild("ltsx") != null) {
            throw new IllegalStateException("Command root /ltsx already registered");
        }
        dispatcher.getRoot().addChild(prefix("ltsx", modules));
    }

    private static LiteralCommandNode<CommandSourceStack> prefix(
            String name, List<LiteralCommandNode<CommandSourceStack>> children) {
        var node = new VisibleLiteral(name, null, source -> children.stream().anyMatch(child -> child.canUse(source)));
        children.forEach(node::addChild);
        return node;
    }

    private <M extends ModuleLifecycle> LiteralCommandNode<CommandSourceStack> build(String id, Route<M> route) {
        var resolver = lookup;
        Predicate<CommandSourceStack> visible = stack -> {
            // 26.1 在加载函数及展开宏时用无服务器的编译栈。此处只允许解析，不能据此执行业务。
            if (stack.getServer() == null) {
                return stack.getLevel() == null && stack.getEntity() == null
                        && stack.withSource(CommandSource.NULL) == stack
                        && route.policy().allowsNative(stack.permissions());
            }
            var target = resolver.apply(stack.getServer(), id);
            return target != null && CommandOrigin.visible(stack, route.policy(), target.permissions());
        };
        var literal = LiteralArgumentBuilder.<CommandSourceStack>literal(route.path()).requires(visible);
        Set<Command<CommandSourceStack>> bound = Collections.newSetFromMap(new IdentityHashMap<>());
        route.build().build(literal, context, handler -> {
            Objects.requireNonNull(handler, "handler");
            Command<CommandSourceStack> command = ctx -> execute(resolver, id, route, handler, ctx);
            bound.add(command);
            return command;
        });
        if (literal.getRequirement() != visible) throw new IllegalStateException("Cannot replace command policy");
        var subtree = literal.build();
        var node = new VisibleLiteral(route.path(), subtree.getCommand(), visible);
        validateAndCopy(subtree, node, bound);
        return node;
    }

    private static void validateAndCopy(CommandNode<CommandSourceStack> node, CommandNode<CommandSourceStack> copy,
                                        Set<Command<CommandSourceStack>> bound) {
        if (node.getRedirect() != null || node.getRedirectModifier() != null || node.isFork()) {
            throw new IllegalStateException("Redirect or fork at " + node.getName());
        }
        if (node.getCommand() == null && node.getChildren().isEmpty()) {
            throw new IllegalStateException("Missing command handler at " + node.getName());
        }
        if (node.getCommand() != null && !bound.contains(node.getCommand())) {
            throw new IllegalStateException("Handler not bound by this path at " + node.getName());
        }
        // Brigadier 的 then 和 build 都保留子节点引用，复用构建器不能改写已经校验的树。
        for (var child : node.getChildren()) {
            var detached = child.createBuilder().build();
            validateAndCopy(child, detached, bound);
            copy.addChild(detached);
        }
    }

    private static <M extends ModuleLifecycle> int execute(
            BiFunction<MinecraftServer, String, RunningModule> lookup, String id, Route<M> route,
            CommandBuild.Handler<M> handler, CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var stack = context.getSource();
        var target = lookup.apply(stack.getServer(), id);
        if (target == null) return 0;
        try {
            int result = CommandOrigin.invoke(id, route.policy(), target, handler, context);
            LOGGER.debug("Executed /ltsx {} {}: {}", id, route.path(), result);
            return result;
        } catch (RuntimeException failure) {
            LOGGER.error("Failed /ltsx {} {}: {}", id, route.path(), failure.getClass().getName());
            return 0;
        }
    }

    // Brigadier 1.3.10 在生成补全时会直接调用 listSuggestions，跳过子节点的 canUse。
    private static final class VisibleLiteral extends LiteralCommandNode<CommandSourceStack> {
        VisibleLiteral(String name, Command<CommandSourceStack> command, Predicate<CommandSourceStack> visible) {
            super(name, command, visible, null, null, false);
        }

        @Override
        public CompletableFuture<Suggestions> listSuggestions(CommandContext<CommandSourceStack> context,
                                                               SuggestionsBuilder builder) {
            return canUse(context.getSource()) ? super.listSuggestions(context, builder) : Suggestions.empty();
        }
    }
}
