package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/** 仅在所属服务器线程的当前回调中使用。stack 为副本，系统调用可以没有操作者。 */
public record AccessoryContext(LivingEntity entity, AccessorySlot slot, ItemStack stack, boolean active,
                               Cause cause, @Nullable ServerPlayer actor) {
    public enum Cause { REQUEST, NATIVE, RESTORE, TICK, BREAK, DEATH, CAPACITY }
    public AccessoryContext { stack = stack.copy(); }
    @Override public ItemStack stack() { return stack.copy(); }
    public Level level() { return entity.level(); }
    public int index() { return slot.index(); }
}
