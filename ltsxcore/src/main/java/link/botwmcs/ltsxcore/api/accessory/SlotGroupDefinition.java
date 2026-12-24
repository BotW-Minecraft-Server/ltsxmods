package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** 原生背包锚点 -1 表示独立组。译名及图标也供自定义界面读取。 */
public record SlotGroupDefinition(Identifier id, int order, int anchor, String translationKey, @Nullable Identifier icon) {
    public SlotGroupDefinition {
        Objects.requireNonNull(id);
        if (anchor < -1 || anchor > 45 || translationKey.isBlank()) throw new IllegalArgumentException("Invalid group " + id);
    }

    public SlotGroupDefinition(Identifier id, int order) {
        this(id, order, -1, id.toLanguageKey("accessory.group"), null);
    }
}
