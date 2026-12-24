package link.botwmcs.ltsxcore.api.accessory;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Set;

/** 标准引用不分配容量。一个模块声明布局，其他模块可共享引用。 */
public final class AccessorySlots {
    private AccessorySlots() {}

    public static final Identifier HAND = id("hand");
    public static final Identifier CHEST = id("chest");
    public static final Identifier LEGS = id("legs");
    public static final Identifier RING = id("ring");
    public static final Identifier NECKLACE = id("necklace");
    public static final Identifier BRACELET = id("bracelet");
    public static final Identifier BELT = id("belt");
    public static final Identifier BACK = id("back");

    public static final Set<Identifier> GROUPS = Set.of(HAND, CHEST, LEGS);
    public static final Map<Identifier, Identifier> STANDARD = Map.of(
            RING, HAND, NECKLACE, CHEST, BRACELET, HAND, BELT, LEGS, BACK, CHEST);

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ltsxcore", path); }
}
