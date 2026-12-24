package link.botwmcs.ltsxcore.api.accessory;

import link.botwmcs.ltsxcore.api.module.ModuleRuntime;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** 关联已注册物品。行为工厂在本服 onStart 后创建实例，不得跨服复用。 */
public record AccessoryDefinition(Item item, Set<Identifier> slots, List<Bonus> attributes,
                                  Function<ModuleRuntime, AccessoryBehavior> behavior, int tickInterval,
                                  AccessoryDropRule dropRule, @Nullable String permission, boolean equipOnUse) {
    public record Bonus(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        public Bonus {
            Objects.requireNonNull(attribute);
            Objects.requireNonNull(operation);
            if (!Double.isFinite(amount)) throw new IllegalArgumentException("Non-finite bonus");
        }
    }

    public AccessoryDefinition {
        Objects.requireNonNull(item);
        Objects.requireNonNull(behavior);
        Objects.requireNonNull(dropRule);
        slots = Set.copyOf(slots);
        attributes = List.copyOf(attributes);
        if (slots.isEmpty() || tickInterval < 0 || permission != null && permission.isBlank()) {
            throw new IllegalArgumentException("Invalid accessory " + item);
        }
    }

    public static Builder builder(Item item) { return new Builder(item); }

    public static final class Builder {
        private final Item item;
        private final Set<Identifier> slots = new LinkedHashSet<>();
        private final List<Bonus> bonuses = new ArrayList<>();
        private Function<ModuleRuntime, AccessoryBehavior> behavior = runtime -> new AccessoryBehavior() {};
        private int interval;
        private AccessoryDropRule dropRule = AccessoryDropRule.DEFAULT;
        private String permission;
        private boolean equipOnUse = true;

        private Builder(Item item) { this.item = item; }
        public Builder slot(Identifier id) { slots.add(id); return this; }
        public Builder attribute(Holder<Attribute> attribute, double amount, AttributeModifier.Operation op) {
            bonuses.add(new Bonus(attribute, amount, op));
            return this;
        }
        public Builder behavior(Supplier<AccessoryBehavior> factory) { return behavior(runtime -> factory.get()); }
        public Builder behavior(Function<ModuleRuntime, AccessoryBehavior> factory) { behavior = factory; return this; }
        public Builder tickInterval(int ticks) {
            if (ticks <= 0) throw new IllegalArgumentException("Expected positive tick interval");
            interval = ticks;
            return this;
        }
        public Builder dropRule(AccessoryDropRule rule) { dropRule = rule; return this; }
        /** 声明过的 LP 节点，穿戴和卸下均在服务端复核。 */
        public Builder permission(String node) { permission = Objects.requireNonNull(node); return this; }
        public Builder equipOnUse(boolean value) { equipOnUse = value; return this; }
        public AccessoryDefinition build() {
            return new AccessoryDefinition(item, slots, bonuses, behavior, interval, dropRule, permission, equipOnUse);
        }
    }
}
