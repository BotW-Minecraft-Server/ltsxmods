package link.botwmcs.core.service.attribute.vanilla;

import net.minecraft.server.level.ServerPlayer;

/**
 * Routes {@code minecraft:xp_level} onto experience levels. Levels are unbounded, so max reports
 * the current level (scalar semantics) and restore is never clamped.
 */
public final class VanillaXpLevelBinding implements VanillaBinding {
    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return player.experienceLevel;
    }

    @Override
    public double getMax(ServerPlayer player) {
        return player.experienceLevel;
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        int levels = (int) Math.floor(amount);
        if (levels > 0) {
            player.giveExperienceLevels(levels);
        }
        return Math.max(0, levels);
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        int levels = (int) Math.ceil(amount);
        int current = player.experienceLevel;
        if (current < levels) {
            return false;
        }
        player.setExperienceLevels(current - levels);
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        player.setExperienceLevels(Math.max(0, (int) Math.round(value)));
    }
}
