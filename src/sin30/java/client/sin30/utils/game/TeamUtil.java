package client.sin30.utils.game;

import client.sin30.ClientBase;
import net.minecraft.world.entity.Entity;

/** The Teams module controls the alliance check shared by combat target filters. */
public final class TeamUtil extends ClientBase {
    private TeamUtil() { }

    public static boolean isSameTeam(Entity entity) {
        return client.sin30.modules.impl.world.Teams.isSameTeam(entity);
    }
}
