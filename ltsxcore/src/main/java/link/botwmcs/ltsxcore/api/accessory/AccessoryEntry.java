package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.world.item.ItemStack;

import java.lang.ref.WeakReference;
import java.util.Objects;

/** 有效位置的快照。弱引用仅用于识别同值换栈，不向调用方提供实物。 */
public final class AccessoryEntry {
    private final AccessorySlot slot;
    private final WeakReference<ItemStack> original;
    private final ItemStack snapshot;
    private final boolean active;
    private final boolean visible;

    public AccessoryEntry(AccessorySlot slot, ItemStack stack, boolean active, boolean visible) {
        this.slot = Objects.requireNonNull(slot);
        this.original = new WeakReference<>(stack);
        this.snapshot = stack.copy();
        this.active = active;
        this.visible = visible;
    }

    public AccessorySlot slot() { return slot; }
    public ItemStack stack() { return snapshot.copy(); }
    public boolean active() { return active; }
    public boolean visible() { return visible; }

    /** 仅在同侧、同次装载期间可以匹配。 */
    public boolean matches(ItemStack current) {
        return original.refersTo(current) && ItemStack.matches(snapshot, current);
    }

    @Override public String toString() {
        return "AccessoryEntry[slot=" + slot + ", stack=" + snapshot + ", active=" + active + ", visible=" + visible + "]";
    }
}
