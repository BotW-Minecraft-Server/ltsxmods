package link.botwmcs.core.api.attribute;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-thread-only CRUD over player attributes, covering both vanilla-backed and LTSX-managed ids.
 * <p>
 * Unregistered ids throw {@link IllegalArgumentException}; unregistered and not-yet-unlocked are
 * distinct states. While locked, {@link #getCurrent} returns 0 and {@link #getMax} returns the
 * definition value. Core only enforces resource-level preconditions; whether a skill may be cast
 * stays with the calling module.
 */
public interface IAttributeService {
    boolean isUnlocked(ServerPlayer player, ResourceLocation id);

    /** Locked attributes report 0. */
    double getCurrent(ServerPlayer player, ResourceLocation id);

    /** Computed max including modifiers; locked attributes report the definition baseMax. */
    double getMax(ServerPlayer player, ResourceLocation id);

    AttributeSnapshot snapshot(ServerPlayer player, ResourceLocation id);

    /** Immutable modifier list of this player and attribute; empty while locked. */
    List<AttributeModifier> modifiers(ServerPlayer player, ResourceLocation id);

    /** Returns true when the attribute transitioned from locked to unlocked in this call. */
    boolean unlock(ServerPlayer player, ResourceLocation id);

    /** Fails without side effects when locked or insufficient; never drives the value below minValue. */
    boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount);

    /** Transactional variant: refunds {@code amount} when {@code action} returns false or throws. */
    boolean tryConsume(ServerPlayer player, ResourceLocation id, double amount, BooleanSupplier action);

    /** Restores up to max; returns the amount actually applied. Locked attributes restore nothing. */
    double restore(ServerPlayer player, ResourceLocation id, double amount);

    /** Admin/debug write, clamped to [minValue, max]; requires the attribute to be unlocked. */
    void setCurrent(ServerPlayer player, ResourceLocation id, double value);

    /** Idempotent by source id: an existing modifier with the same source is replaced, not stacked. */
    void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount);

    void addModifier(ServerPlayer player, ResourceLocation id, String sourceId, double amount,
            AttributeOperation operation);

    /** Returns true when the attribute transitioned from unlocked to locked in this call; the stored value resets to 0. */
    boolean lock(ServerPlayer player, ResourceLocation id);

    /** Removes every modifier of this attribute, returns the count. Vanilla bindings do not support this. */
    int clearModifiers(ServerPlayer player, ResourceLocation id);

    /** Returns true when a modifier with this source id existed and was removed. */
    boolean removeModifier(ServerPlayer player, ResourceLocation id, String sourceId);
}
