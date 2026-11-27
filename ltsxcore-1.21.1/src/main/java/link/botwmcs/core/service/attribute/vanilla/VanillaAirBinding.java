package link.botwmcs.core.service.attribute.vanilla;

import net.minecraft.server.level.ServerPlayer;

/** Routes {@code minecraft:air} onto entity air supply, capped at the vanilla max air supply. */
public final class VanillaAirBinding implements VanillaBinding {
    @Override
    public boolean isUnlocked(ServerPlayer player) {
        return true;
    }

    @Override
    public double getCurrent(ServerPlayer player) {
        return player.getAirSupply();
    }

    @Override
    public double getMax(ServerPlayer player) {
        return player.getMaxAirSupply();
    }

    @Override
    public double restore(ServerPlayer player, double amount) {
        int max = player.getMaxAirSupply();
        int applied = (int) Math.min(Math.floor(amount), max - player.getAirSupply());
        if (applied > 0) {
            player.setAirSupply(player.getAirSupply() + applied);
        }
        return Math.max(0, applied);
    }

    @Override
    public boolean tryConsume(ServerPlayer player, double amount) {
        int units = (int) Math.ceil(amount);
        int current = player.getAirSupply();
        if (current < units) {
            return false;
        }
        player.setAirSupply(current - units);
        return true;
    }

    @Override
    public void setCurrent(ServerPlayer player, double value) {
        player.setAirSupply(
                Math.max(0, Math.min(player.getMaxAirSupply(), (int) Math.round(value))));
    }
}
