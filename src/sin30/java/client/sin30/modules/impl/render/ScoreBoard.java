package client.sin30.modules.impl.render;

import client.sin30.hud.HudLayout;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

/** Sidebar rendered with the shared Google Sans HUD renderer. */
public final class ScoreBoard extends Module {
    public static ScoreBoard INSTANCE;
    public final BooleanSetting replace = new BooleanSetting("Replace", true);
    public final BooleanSetting hideOriginal = new BooleanSetting("Hide Original", true);

    public ScoreBoard() { super("ScoreBoard", Category.RENDER); INSTANCE = this; }

    public static Objective objective() {
        if (mc == null || mc.level == null) return null;
        Scoreboard board = mc.level.getScoreboard();
        if (board == null) return null;
        if (mc.player != null) {
            var team = board.getPlayersTeam(mc.player.getScoreboardName());
            if (team != null && team.getColor().getId() >= 0) {
                var objective = board.getDisplayObjective(3 + team.getColor().getId());
                if (objective != null) return objective;
            }
        }
        return board.getDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR);
    }

    public static boolean visible() {
        var hud = Hud.active();
        return INSTANCE != null && INSTANCE.isEnabled() && hud != null && hud.isEnabled()
                && hud.layout().entry(HudLayout.Type.SCOREBOARD).visible() && objective() != null;
    }

    public static boolean shouldHideVanilla() {
        return visible() && INSTANCE.hideOriginal.getValue();
    }
}
