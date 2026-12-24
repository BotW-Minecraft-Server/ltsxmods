package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;
import java.util.Objects;

/** 索引从 0 开始。外观位置与功能位置分别寻址。 */
public record AccessorySlot(Identifier id, int index, boolean cosmetic) {
    public AccessorySlot {
        Objects.requireNonNull(id);
        if (index < 0) throw new IllegalArgumentException("Negative slot index");
    }

    public AccessorySlot(Identifier id, int index) { this(id, index, false); }
}
