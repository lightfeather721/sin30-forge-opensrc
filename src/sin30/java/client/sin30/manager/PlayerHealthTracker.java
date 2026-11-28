package client.sin30.manager;

import client.sin30.ClientBase;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.WorldChangeEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import java.util.HashMap;
import java.util.Map;

/** TargetHUD health scores, shared by display consumers without changing entity data. */
public final class PlayerHealthTracker extends ClientBase {
    private record HealthScore(int value, long revision) { }
    private final Map<String, Map<String, HealthScore>> scores = new HashMap<>();
    private long revision;
    private ClientLevel world;
    private static boolean healthObjective(String name) { return "health".equals(name) || "belowHealth".equals(name); }
    private void syncWorld() {
        ClientLevel current = mc == null ? null : mc.level;
        if (world != current) { scores.clear(); world = current; }
    }
    @EventTarget public synchronized void onPacket(PacketEvent event) {
        if (!event.isIncoming()) return;
        syncWorld();
        if (world == null) return;
        if (event.getPacket() instanceof ClientboundSetScorePacket packet) {
            String objective = packet.getObjectiveName();
            if (packet.getMethod() == ServerScoreboard.Method.REMOVE) {
                if (objective == null) scores.remove(packet.getOwner());
                else if (scores.containsKey(packet.getOwner())) scores.get(packet.getOwner()).remove(objective);
            } else if (healthObjective(objective)) {
                scores.computeIfAbsent(packet.getOwner(), ignored -> new HashMap<>())
                        .put(objective, new HealthScore(packet.getScore(), ++revision));
            }
        } else if (event.getPacket() instanceof ClientboundSetObjectivePacket packet && packet.getMethod() == 1) {
            for (var values : scores.values()) values.remove(packet.getObjectiveName());
        }
    }
    public synchronized float health(LivingEntity entity) {
        syncWorld();
        if (world == null || !(entity instanceof Player player) || player == mc.player) return entity.getHealth();
        String owner = player.getGameProfile().getName();
        Map<String, HealthScore> cached = scores.get(owner);
        if (cached != null && !cached.isEmpty()) {
            // Uses the most recently received health/belowHealth update for this player.
            return Math.max(0, cached.values().stream().max(java.util.Comparator.comparingLong(HealthScore::revision)).orElseThrow().value());
        }
        var scoreboard = world.getScoreboard();
        if (scoreboard == null) return player.getHealth();
        Objective displayed = scoreboard.getDisplayObjective(2);
        String[] names = displayed != null && healthObjective(displayed.getName())
                ? new String[]{displayed.getName(), "belowHealth", "health"} : new String[]{"belowHealth", "health"};
        for (String name : names) {
            Objective objective = scoreboard.getObjective(name);
            // Query existing entries; asking for an absent score would create a false 0-health entry.
            if (objective != null && scoreboard.hasPlayerScore(owner, objective)) {
                return Math.max(0, scoreboard.getPlayerScores(owner).get(objective).getScore());
            }
        }
        return player.getHealth();
    }
    @EventTarget public synchronized void onWorldChange(WorldChangeEvent event) { clear(); }
    @EventTarget public synchronized void onDisconnect(DisconnectEvent event) { clear(); }
    private void clear() { scores.clear(); world = null; }
}
