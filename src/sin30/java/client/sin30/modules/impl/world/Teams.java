package client.sin30.modules.impl.world;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.ModeSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Team filter shared by all combat target selectors. */
public final class Teams extends Module {
    public static Teams INSTANCE;
    public final ModeSetting mode = new ModeSetting("Mode", "Color", "Scoreboard").withDefault("Scoreboard");

    public Teams() { super("Teams", Category.WORLD); INSTANCE = this; }

    public static boolean isSameTeam(Entity entity) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || mc == null || mc.player == null
                || !(entity instanceof Player)) return false;
        if (INSTANCE.mode.is("Color")) return entity.getTeamColor() == mc.player.getTeamColor();
        String own = getTeam(mc.player), other = getTeam(entity);
        return own != null && own.equals(other);
    }

    public static String getTeam(Entity entity) {
        if (entity == null || mc == null || mc.getConnection() == null) return null;
        var info = mc.getConnection().getPlayerInfo(entity.getUUID());
        return info == null || info.getTeam() == null ? null : info.getTeam().getName();
    }
}
