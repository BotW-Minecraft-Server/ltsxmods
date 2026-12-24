package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Optional;

/** 只读布局。失效对象或会话拒绝查询，未开放的槽位容量为零。 */
public interface AccessoryView {
    List<SlotGroupDefinition> groups(LivingEntity entity);
    List<SlotDefinition> slots(LivingEntity entity);
    int capacity(LivingEntity entity, Identifier slot);

    /** 无此位置时为空，有此位置但未装备时返回空栈快照。 */
    Optional<AccessoryEntry> find(LivingEntity entity, AccessorySlot slot);

    /** 包含外观位置，按组、槽位和索引稳定排序。 */
    List<AccessoryEntry> equipped(LivingEntity entity);

    default int count(LivingEntity entity, Item item) {
        return (int) equipped(entity).stream().filter(entry -> entry.stack().is(item)).count();
    }
    default boolean isEquipped(LivingEntity entity, Item item) { return count(entity, item) > 0; }
    default boolean isActive(LivingEntity entity, Item item) {
        return equipped(entity).stream().anyMatch(entry -> entry.active() && entry.stack().is(item));
    }
    default boolean isVisible(LivingEntity entity, Item item) {
        return equipped(entity).stream().anyMatch(entry -> entry.visible() && entry.stack().is(item));
    }
}
