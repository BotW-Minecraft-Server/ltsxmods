package link.botwmcs.core.service.attribute.vanilla;

import net.minecraft.server.level.ServerPlayer;

/** Routes {@code minecraft:hunger} onto {@code FoodData}, capped at the vanilla 20-point scale. */
public final class VanillaHungerBinding implements VanillaBinding {
    private static final int MAX_FOOD = 20;

    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return player.getFoodData().getFoodLevel();
    }

    @Override
    public double getMax(ServerPlayer player) {
        return MAX_FOOD;
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        int current = player.getFoodData().getFoodLevel();
        int applied = Math.min((int) Math.floor(amount), MAX_FOOD - current);
        if (applied > 0) {
            player.getFoodData().setFoodLevel(current + applied);
        }
        return Math.max(0, applied);
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        int current = player.getFoodData().getFoodLevel();
        int units = (int) Math.ceil(amount);
        if (current < units) {
            return false;
        }
        player.getFoodData().setFoodLevel(current - units);
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        player.getFoodData().setFoodLevel(
                Math.max(0, Math.min(MAX_FOOD, (int) Math.round(value))));
    }
}
