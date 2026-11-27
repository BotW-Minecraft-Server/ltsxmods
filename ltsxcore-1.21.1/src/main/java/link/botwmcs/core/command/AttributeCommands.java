package link.botwmcs.core.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import link.botwmcs.core.api.attribute.AttributeOperation;
import link.botwmcs.core.api.attribute.AttributeSnapshot;
import link.botwmcs.core.api.attribute.IAttributeRegistry;
import link.botwmcs.core.api.attribute.IAttributeService;
import link.botwmcs.core.api.command.LtsxCommandRegistrar;
import link.botwmcs.core.service.CoreServices;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * /ltsx attribute debug menu (operator permission). Exercises the full attribute service surface.
 */
public final class AttributeCommands {
    private AttributeCommands() {
    }

    public static void register(LtsxCommandRegistrar registrar) {
        registrar.menu(
                "attribute",
                Component.literal("Attribute debug commands"),
                Component.literal("LTSX Attribute"),
                attribute -> {
                    attribute.requires(source -> source.hasPermission(2));
                    for (LiteralArgumentBuilder<CommandSourceStack> node : nodes()) {
                        attribute.node(node);
                    }
                }
        );
    }

    private static List<LiteralArgumentBuilder<CommandSourceStack>> nodes() {
        List<LiteralArgumentBuilder<CommandSourceStack>> nodes = new ArrayList<>();
        nodes.add(Commands.literal("list").executes(context ->
                executeList(context.getSource(), sourcePlayer(context.getSource()))));
        nodes.add(Commands.literal("get")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .executes(context -> executeGet(
                                        EntityArgument.getPlayer(context, "player"),
                                        ResourceLocationArgument.getId(context, "id"),
                                        context)))));
        nodes.add(Commands.literal("set")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .then(net.minecraft.commands.Commands.argument("value", DoubleArgumentType.doubleArg())
                                        .executes(context -> executeSet(context, "value"))))));
        nodes.add(Commands.literal("unlock")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .executes(context -> executeUnlock(context, true)))));
        nodes.add(Commands.literal("lock")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .executes(context -> executeUnlock(context, false)))));
        nodes.add(Commands.literal("consume")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .then(net.minecraft.commands.Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                        .executes(context -> executeAmount(context, false))))));
        nodes.add(Commands.literal("restore")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .then(net.minecraft.commands.Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                        .executes(context -> executeAmount(context, true))))));
        nodes.add(Commands.literal("addmod")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .then(net.minecraft.commands.Commands.argument("source", StringArgumentType.string())
                                        .then(net.minecraft.commands.Commands.argument("amount", DoubleArgumentType.doubleArg())
                                                .executes(context -> executeAddModifier(context, false))
                                                .then(net.minecraft.commands.Commands.argument("op", StringArgumentType.word())
                                                        .executes(context -> executeAddModifier(context, true))))))));
        nodes.add(Commands.literal("removemod")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .then(net.minecraft.commands.Commands.argument("source", StringArgumentType.string())
                                        .executes(context -> executeRemoveModifier(context))))));
        nodes.add(Commands.literal("clearmods")
                .then(net.minecraft.commands.Commands.argument("player", EntityArgument.player())
                        .then(net.minecraft.commands.Commands.argument("id", ResourceLocationArgument.id())
                                .executes(context -> executeClearModifiers(context)))));
        return nodes;
    }

    private static ServerPlayer sourcePlayer(CommandSourceStack source) throws CommandSyntaxException {
        return source.getPlayerOrException();
    }

    private static IAttributeService service() {
        return CoreServices.get(IAttributeService.class);
    }

    private static IAttributeRegistry registry() {
        return CoreServices.get(IAttributeRegistry.class);
    }

    private static int executeList(CommandSourceStack source, ServerPlayer viewer) {
        IAttributeService service = service();
        source.sendSuccess(() -> Component.literal("LTSX Attributes - " +
                registry().definitions().size() + " registered").withStyle(ChatFormatting.YELLOW), false);
        for (var entry : registry().definitions().entrySet()) {
            AttributeSnapshot snapshot = service.snapshot(viewer, entry.getKey());
            source.sendSuccess(() -> Component.literal("- " + entry.getKey()
                    + " current=" + round(snapshot.current())
                    + " max=" + round(snapshot.max())
                    + " unlocked=" + snapshot.unlocked()
                    + " regen=" + round(entry.getValue().regeneration())
                    + " synced=" + entry.getValue().synced()), false);
        }
        return registry().definitions().size();
    }

    private static int executeGet(ServerPlayer player, ResourceLocation id, CommandContext<CommandSourceStack> context) {
        AttributeSnapshot snapshot = service().snapshot(player, id);
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "': current=" + round(snapshot.current())
                + " max=" + round(snapshot.max())
                + " unlocked=" + snapshot.unlocked()
                + " modifiers=" + service().modifiers(player, id).size()), false);
        return 1;
    }

    private static int executeSet(CommandContext<CommandSourceStack> context, String valueArg) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        double value = DoubleArgumentType.getDouble(context, valueArg);
        service().setCurrent(player, id, value);
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "' set to " + round(service().getCurrent(player, id))), true);
        return 1;
    }

    private static int executeUnlock(CommandContext<CommandSourceStack> context, boolean unlock) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        boolean changed = unlock ? service().unlock(player, id) : service().lock(player, id);
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "' " + (changed ? (unlock ? "unlocked" : "locked")
                : (unlock ? "already unlocked" : "already locked"))), true);
        return changed ? 1 : 0;
    }

    private static int executeAmount(CommandContext<CommandSourceStack> context, boolean restore) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        double amount = DoubleArgumentType.getDouble(context, "amount");
        double applied = restore ? service().restore(player, id, amount)
                : (service().tryConsume(player, id, amount) ? amount : 0.0);
        boolean success = restore ? applied > 0.0 : applied == amount;
        final String message = "LTSX Attribute " + id + " of '" + player.getGameProfile().getName() + "' "
                + (restore ? "restored " : "consumed ") + round(applied)
                + " (now " + round(service().getCurrent(player, id)) + ")";
        if (success) {
            context.getSource().sendSuccess(() -> Component.literal(message), true);
            return 1;
        }
        context.getSource().sendFailure(Component.literal(message + " - rejected").withStyle(ChatFormatting.RED));
        return 0;
    }

    private static int executeAddModifier(CommandContext<CommandSourceStack> context, boolean withOp) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        String sourceId = StringArgumentType.getString(context, "source");
        double amount = DoubleArgumentType.getDouble(context, "amount");
        AttributeOperation parsed = AttributeOperation.ADD_VALUE;
        if (withOp) {
            String raw = StringArgumentType.getString(context, "op");
            try {
                parsed = AttributeOperation.valueOf(raw);
            } catch (IllegalArgumentException ignored) {
                context.getSource().sendFailure(Component.literal(
                        "Unknown operation '" + raw + "', use ADD_VALUE, ADD_MULTIPLIED_BASE or ADD_MULTIPLIED_TOTAL")
                        .withStyle(ChatFormatting.RED));
                return 0;
            }
        }
        final AttributeOperation operation = parsed;
        service().addModifier(player, id, sourceId, amount, operation);
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "' modifier '" + sourceId + "' set to "
                + round(amount) + " " + operation + " (max " + round(service().getMax(player, id)) + ")"), true);
        return 1;
    }

    private static int executeRemoveModifier(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        String sourceId = StringArgumentType.getString(context, "source");
        boolean removed = service().removeModifier(player, id, sourceId);
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "' modifier '" + sourceId + "' "
                + (removed ? "removed" : "not found") + " (max " + round(service().getMax(player, id)) + ")"), true);
        return removed ? 1 : 0;
    }

    private static int executeClearModifiers(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        ResourceLocation id = ResourceLocationArgument.getId(context, "id");
        int count;
        try {
            count = service().clearModifiers(player, id);
        } catch (UnsupportedOperationException ex) {
            context.getSource().sendFailure(Component.literal("LTSX Attribute " + id
                    + " does not support clearModifiers").withStyle(ChatFormatting.RED));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal("LTSX Attribute " + id + " of '"
                + player.getGameProfile().getName() + "' cleared " + count + " modifier(s)"), true);
        return count;
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
