package link.botwmcs.core.api.attribute;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * Static facade over the attribute API. Ids in the {@code minecraft} namespace route to vanilla
 * bindings (state delegated, never mirrored), all other ids route to the LTSX player container.
 * <p>
 * Server-thread-only. Registration is open from core bootstrap until first server start; the primary
 * caller is {@code ICoreModule.onRegister}. Methods throw {@link IllegalStateException} before core
 * bootstrap installed the implementations.
 */
public final class LTSXAttributes {
    private static volatile AttributeRegistrar registrar;
    private static volatile IAttributeRegistry registry;
    private static volatile IAttributeService service;

    private LTSXAttributes() {
    }

    /** Core bootstrap only. */
    public static void install(AttributeRegistrar registrar, IAttributeRegistry registry, IAttributeService service) {
        LTSXAttributes.registrar = java.util.Objects.requireNonNull(registrar, "registrar");
        LTSXAttributes.registry = java.util.Objects.requireNonNull(registry, "registry");
        LTSXAttributes.service = java.util.Objects.requireNonNull(service, "service");
    }

    private static AttributeRegistrar registrar() {
        AttributeRegistrar value = registrar;
        if (value == null) {
            throw new IllegalStateException("Attribute API is not bootstrapped yet");
        }
        return value;
    }

    private static IAttributeService service() {
        IAttributeService value = service;
        if (value == null) {
            throw new IllegalStateException("Attribute API is not bootstrapped yet");
        }
        return value;
    }

    public static void register(ResourceLocation id, Consumer<AttributeConfig> config) {
        registrar().register(id, config);
    }

    public static void registerVanilla(Holder<Attribute> attribute) {
        registrar().registerVanilla(attribute);
    }

    public static boolean isUnlocked(ServerPlayer player, ResourceLocation id) {
        return service().isUnlocked(player, id);
    }

    public static double getCurrent(ServerPlayer player, ResourceLocation id) {
        return service().getCurrent(player, id);
    }

    public static double getMax(ServerPlayer player, ResourceLocation id) {
        return service().getMax(player, id);
    }

    public static AttributeSnapshot snapshot(ServerPlayer player, ResourceLocation id) {
        return service().snapshot(player, id);
    }

    public static List<AttributeModifier> modifiers(ServerPlayer player, ResourceLocation id) {
        return service().modifiers(player, id);
    }

    public static boolean unlock(ServerPlayer player, ResourceLocation id) {
        return service().unlock(player, id);
    }

    public static boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount) {
        return service().tryConsume(player, id, amount);
    }

    public static boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount, BooleanSupplier action) {
        return service().tryConsume(player, id, amount, action);
    }

    public static double restore(ServerPlayer player, ResourceLocation id, double amount) {
        return service().restore(player, id, amount);
    }

    public static void setCurrent(ServerPlayer player, ResourceLocation id, double value) {
        service().setCurrent(player, id, value);
    }

    public static void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount) {
        service().addModifier(player, id, sourceId, amount);
    }

    public static void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount,
            AttributeOperation operation) {
        service().addModifier(player, id, sourceId, amount, operation);
    }

    public static boolean removeModifier(ServerPlayer player, ResourceLocation id, String sourceId) {
        return service().removeModifier(player, id, sourceId);
    }

    public static boolean lock(ServerPlayer player, ResourceLocation id) {
        return service().lock(player, id);
    }

    public static int clearModifiers(ServerPlayer player, ResourceLocation id) {
        return service().clearModifiers(player, id);
    }
}
