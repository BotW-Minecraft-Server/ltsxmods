package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** 实体范围和基础容量随数据包发布。物品条件在两端执行，应为纯函数。 */
public record SlotDefinition(Identifier id, Identifier group, int capacity, int order,
                             Set<EntityType<?>> entities, Predicate<ItemStack> validator,
                             AccessoryDropRule dropRule, boolean cosmetic, @Nullable Identifier icon) {
    public SlotDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(group, "Missing group for " + id);
        Objects.requireNonNull(validator);
        Objects.requireNonNull(dropRule);
        entities = Set.copyOf(entities);
        if (entities.isEmpty() || capacity < 1 || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("Invalid entities or capacity for " + id);
        }
    }

    /** 包括所有动态增量，限制单个槽位容器的分配量。 */
    public static final int MAX_CAPACITY = 256;

    public static Builder builder(Identifier id) { return new Builder(id); }

    public static final class Builder {
        private final Identifier id;
        private Identifier group;
        private int capacity = 1;
        private int order;
        private final Set<EntityType<?>> entities = new java.util.LinkedHashSet<>();
        private Predicate<ItemStack> validator = stack -> true;
        private AccessoryDropRule dropRule = AccessoryDropRule.DEFAULT;
        private boolean cosmetic;
        private Identifier icon;

        private Builder(Identifier id) {
            this.id = id;
            group = AccessorySlots.STANDARD.get(id);
        }

        public Builder group(Identifier value) { group = value; return this; }
        public Builder capacity(int value) { capacity = value; return this; }
        public Builder order(int value) { order = value; return this; }
        public Builder entity(EntityType<?> value) { entities.add(value); return this; }
        public Builder validator(Predicate<ItemStack> value) { validator = value; return this; }
        public Builder dropRule(AccessoryDropRule value) { dropRule = value; return this; }
        public Builder cosmetic(boolean value) { cosmetic = value; return this; }
        public Builder icon(Identifier value) { icon = value; return this; }

        public SlotDefinition build() {
            return new SlotDefinition(id, group, capacity, order, entities, validator, dropRule, cosmetic, icon);
        }
    }
}
