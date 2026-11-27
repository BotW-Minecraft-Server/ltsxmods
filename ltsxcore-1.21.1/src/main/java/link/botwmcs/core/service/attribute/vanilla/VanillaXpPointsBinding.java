package link.botwmcs.core.service.attribute.vanilla;

import net.minecraft.server.level.ServerPlayer;

/**
 * Routes {@code minecraft:xp_points} onto lifetime experience points. Points are unbounded, so max
 * reports the current points (scalar semantics). setCurrent converts points to level + progress
 * exactly, mirroring vanilla's level thresholds.
 */
public final class VanillaXpPointsBinding implements VanillaBinding {
    private static final int MAX_LEVEL_SCAN = 100_000;

    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return player.totalExperience;
    }

    @Override
    public double getMax(ServerPlayer player) {
        return player.totalExperience;
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        int points = (int) Math.floor(amount);
        if (points > 0) {
            player.giveExperiencePoints(points);
        }
        return Math.max(0, points);
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        int points = (int) Math.ceil(amount);
        if (player.totalExperience < points) {
            return false;
        }
        player.giveExperiencePoints(-points);
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        long target = Math.max(0, (long) Math.round(value));
        if (target > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Experience points exceed int range: " + target);
        }
        int points = (int) target;
        int level = 0;
        int remaining = points;
        while (level < MAX_LEVEL_SCAN) {
            int need = xpNeededForNextLevel(level);
            if (remaining < need) {
                break;
            }
            remaining -= need;
            level++;
        }
        player.setExperienceLevels(level);
        player.experienceProgress = Math.min(1.0F, (float) remaining / xpNeededForNextLevel(level));
        player.totalExperience = points;
    }

    /** Vanilla level thresholds: {@code 2n+7} below 16, {@code 5n-38} below 31, {@code 9n-158} above. */
    private static int xpNeededForNextLevel(int level) {
        if (level >= 31) {
            return 9 * level - 158;
        }
        if (level >= 16) {
            return 5 * level - 38;
        }
        return 2 * level + 7;
    }
}
