package link.botwmcs.core.service.attribute.vanilla;

import link.botwmcs.core.api.attribute.VanillaAttributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Routes {@code minecraft:health} onto player health. Consuming the last point is rejected so the
 * API cannot kill a player; use vanilla damage for that.
 */
public final class VanillaHealthBinding implements VanillaBinding {
    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return player.getHealth();
    }

    @Override
    public double getMax(ServerPlayer player) {
        return maxHealth(player);
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        float applied = (float) Math.min(amount, maxHealth(player) - player.getHealth());
        if (applied > 0.0F) {
            player.setHealth(player.getHealth() + applied);
        }
        return Math.max(0.0F, applied);
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        if (player.getHealth() <= amount) {
            return false;
        }
        player.setHealth((float) (player.getHealth() - amount));
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        player.setHealth((float) Math.max(0.0, Math.min(value, maxHealth(player))));
    }

    private static double maxHealth(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.MAX_HEALTH);
        if (instance == null) {
            throw new IllegalArgumentException("Player lacks attribute " + VanillaAttributes.id(Attributes.MAX_HEALTH));
        }
        return instance.getValue();
    }
}
