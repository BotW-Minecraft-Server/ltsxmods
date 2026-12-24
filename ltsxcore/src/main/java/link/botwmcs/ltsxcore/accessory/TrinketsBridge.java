package link.botwmcs.ltsxcore.accessory;

import eu.pb4.trinkets.api.TrinketDropRule;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketSlotReference;
import eu.pb4.trinkets.api.TrinketsApi;
import eu.pb4.trinkets.api.callback.TrinketCallback;
import eu.pb4.trinkets.impl.payload.SyncInventoryPayload;
import link.botwmcs.ltsxcore.api.accessory.AccessorySlot;
import link.botwmcs.ltsxcore.api.accessory.SlotDefinition;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import link.botwmcs.ltsxcore.api.accessory.AccessoryContext.Cause;

/** One process hook, routed by the actual entity's server, including integrated servers. */
public final class TrinketsBridge implements TrinketCallback {
    private TrinketsBridge() {}

    public static void broken(LivingEntity wearer, TrinketSlotAccess ref) {
        var s = session(wearer);
        if (s != null && ref.get().isEmpty()) s.observe(wearer, ref, Cause.BREAK);
    }

    public static void menuChanged(LivingEntity wearer, TrinketSlotAccess ref, ItemStack outgoing) {
        var s = session(wearer);
        if (s != null) s.observe(wearer, ref, Cause.NATIVE, outgoing);
    }

    public static void rebindCopy(TrinketSlotAccess ref, ItemStack stack) {
        if (ref == null || !registered(stack.getItem()) || ref.get() != stack) return;
        var wearer = ref.inventory().getAttachment().getEntity();
        var s = session(wearer);
        if (s == null) return;
        var slot = slot(ref);
        if (slot != null) s.rebindCopy(wearer, slot, stack);
    }

    // Updated 4.0.1 clears the functional index even when processing a cosmetic drop.
    // Handle only our cosmetic positions before the native drop iteration.
    public static void dropCosmetics(LivingEntity wearer, ServerLevel level) {
        if (catalog.layout().isEmpty()) return;
        boolean keep = level.getGameRules().get(GameRules.KEEP_INVENTORY);
        TrinketsApi.getAttachment(wearer).forEach((ref, stack) -> {
            if (!ref.cosmetic() || stack.isEmpty() || slot(ref) == null) return;
            var rule = TrinketsApi.getDropRule(stack, ref, wearer, keep);
            if (rule == TrinketDropRule.KEEP || !ref.set(ItemStack.EMPTY)) return;
            if (rule == TrinketDropRule.DROP) {
                if (wearer instanceof Player p) p.drop(stack, true, false);
                else wearer.spawnAtLocation(level, stack);
            }
        });
    }

    public static boolean registered(Item item) {
        return catalog.item(item) != null;
    }

    public static AccessorySlot position(String path, int index, boolean cosmetic) {
        var definition = catalog.resolve(path);
        return definition == null ? null : new AccessorySlot(definition.id(), index, cosmetic);
    }

    static final Identifier VALIDATOR = Identifier.fromNamespaceAndPath("ltsxcore", "accessory");
    private static final Map<MinecraftServer, AccessorySession> SERVERS =
            Collections.synchronizedMap(new IdentityHashMap<>());
    private static AccessoryCatalog catalog = new AccessoryCatalog();
    private static AttachmentType<List<String>> inactive;

    static AccessoryCatalog catalog() { return catalog; }

    static void install(AccessoryCatalog declarations) {
        if (inactive != null) throw new IllegalStateException("Accessories already installed");
        for (var d : declarations.items()) {
            // Item components aren't bound yet during Fabric initialization.
            if (d.item() instanceof TrinketCallback || eu.pb4.trinkets.impl.TrinketsMain.CALLBACKS.containsKey(d.item())) {
                throw new IllegalStateException("Conflicting accessory callback " + d.item());
            }
        }
        catalog = declarations;
        inactive = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("ltsxcore", "inactive_accessories"),
                builder -> builder.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
        AccessoryPack.install(catalog);
        TrinketsApi.registerTrinketPredicate(VALIDATOR, TrinketsBridge::matches);
        var bridge = new TrinketsBridge();
        for (var d : declarations.items()) TrinketCallback.setCallback(d.item(), bridge);
        var cosmeticTypes = declarations.layout().stream().filter(SlotDefinition::cosmetic)
                .flatMap(slot -> slot.entities().stream()).collect(java.util.stream.Collectors.toUnmodifiableSet());
        // Native initial pairing includes only functional stacks. Subsequent deltas contain both.
        EntityTrackingEvents.START_TRACKING.register((entity, viewer) -> {
            if (!(entity instanceof LivingEntity wearer) || viewer == wearer
                    || !cosmeticTypes.contains(wearer.getType())) return;
            var updates = new HashMap<TrinketSlotReference, ItemStack>();
            TrinketsApi.getAttachment(wearer).forEach((ref, stack) -> {
                if (ref.cosmetic() && !stack.isEmpty() && slot(ref) != null) updates.put(ref.reference(), stack.copy());
            });
            if (!updates.isEmpty()) viewer.connection.send(new ClientboundCustomPayloadPacket(
                    new SyncInventoryPayload(wearer.getId(), updates, Map.of(), Map.of())));
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            var s = SERVERS.get(level.getServer());
            if (s != null && entity instanceof LivingEntity wearer) s.restore(wearer);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            var s = SERVERS.get(level.getServer());
            if (s != null && entity instanceof LivingEntity wearer) s.forget(wearer);
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            var stack = player.getItemInHand(hand);
            var d = catalog.item(stack.getItem());
            if (d == null || !d.equipOnUse() || player.isSpectator()) return InteractionResult.PASS;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            var session = session(player);
            if (session != null && player instanceof ServerPlayer actor && session.use(actor, hand).successful()) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.FAIL;
        });
    }

    static void start(MinecraftServer server, AccessorySession session) { SERVERS.put(server, session); }
    static void close(MinecraftServer server, AccessorySession session) { SERVERS.remove(server, session); }
    private static AccessorySession session(LivingEntity entity) {
        return entity.level() instanceof ServerLevel level && level.getServer().isSameThread()
                ? SERVERS.get(level.getServer()) : null;
    }

    static AccessorySlot slot(TrinketSlotAccess ref) {
        return position(ref.slotType().getId(), ref.index(), ref.cosmetic());
    }

    static boolean matches(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        var d = catalog.item(stack.getItem());
        var s = catalog.resolve(ref.slotType().getId());
        if (d == null || s == null || !d.slots().contains(s.id()) || !s.entities().contains(entity.getType())) return false;
        try {
            return s.validator().test(stack.copy());
        } catch (RuntimeException failure) {
            var session = session(entity);
            if (session != null) session.error(d, failure);
            return false;
        }
    }

    @Override public boolean canEquipFromUse(ItemStack stack, LivingEntity entity) {
        // The trusted use event above moves exactly one item, including from a stack.
        return false;
    }

    @Override public boolean canEquip(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        return matches(stack, ref, entity) && allowed(stack, ref, entity, true);
    }

    @Override public boolean canUnequip(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        return TrinketCallback.super.canUnequip(stack, ref, entity) && allowed(stack, ref, entity, false);
    }

    private boolean allowed(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity, boolean equip) {
        if (entity.level().isClientSide()) return true;
        var session = session(entity);
        var target = slot(ref);
        return session != null && target != null && session.allowed(entity, stack, target, equip);
    }

    static void active(LivingEntity entity, TrinketSlotAccess ref, boolean enabled) {
        if (ref.cosmetic()) return;
        var key = ref.getSerializedName();
        var values = entity.getAttachedOrElse(inactive, List.of());
        if (values.contains(key) != enabled) return;
        var next = new ArrayList<>(values);
        if (enabled) next.remove(key);
        else next.add(key);
        entity.setAttached(inactive, List.copyOf(next));
    }

    @Override public boolean canApplyEffects(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        return !ref.cosmetic() && !entity.getAttachedOrElse(inactive, List.of()).contains(ref.getSerializedName());
    }

    @Override public void onEquippedStackChanged(ItemStack previous, ItemStack stack,
                                                 TrinketSlotAccess ref, LivingEntity entity) {
        var s = session(entity);
        if (s != null) s.observe(entity, ref, Cause.NATIVE);
    }

    @Override public void tick(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        var s = session(entity);
        if (s != null && entity.isAlive()) s.observe(entity, ref, Cause.TICK);
    }

    @Override public TrinketDropRule getDropRule(ItemStack stack, TrinketSlotAccess ref, LivingEntity entity) {
        var s = session(entity);
        return s == null ? TrinketDropRule.DEFAULT : TrinketDropRule.valueOf(s.dropRule(entity, stack, ref).name());
    }
}
