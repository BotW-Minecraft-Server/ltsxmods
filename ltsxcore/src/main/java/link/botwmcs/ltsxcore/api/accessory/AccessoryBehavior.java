package link.botwmcs.ltsxcore.api.accessory;

/** 每服每种定义一份。条件可反复检查，不应有副作用。持续行为须在定义中声明 Tick 间隔。 */
public interface AccessoryBehavior {
    default boolean canEquip(AccessoryContext context) { return true; }
    default boolean canUnequip(AccessoryContext context) { return true; }
    default boolean canApplyEffects(AccessoryContext context) { return true; }
    default AccessoryDropRule getDropRule(AccessoryContext context) { return AccessoryDropRule.DEFAULT; }
    default void onEquip(AccessoryContext context) {}
    default void onUnequip(AccessoryContext context) {}
    default void onTick(AccessoryContext context) {}
    default void onBreak(AccessoryContext context) {}
}
