package link.botwmcs.core.api.attribute;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * Modifier math, mirroring vanilla {@link AttributeModifier.Operation} semantics.
 */
public enum AttributeOperation {
    ADD_VALUE,
    ADD_MULTIPLIED_BASE,
    ADD_MULTIPLIED_TOTAL;

    public AttributeModifier.Operation vanilla() {
        return switch (this) {
            case ADD_VALUE -> AttributeModifier.Operation.ADD_VALUE;
            case ADD_MULTIPLIED_BASE -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case ADD_MULTIPLIED_TOTAL -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        };
    }

    public static AttributeOperation of(AttributeModifier.Operation operation) {
        return values()[operation.id()];
    }
}
