package client.sin30.modules.impl.combat;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddPlayerPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.ReceivePacketEvent;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.misc.ChatUtil;
import client.sin30.event.EventTarget;

public class AntiBots
extends Module {
    public static AntiBots INSTANCE;
    private final NumberSetting newPlayerTimeout = new NumberSetting("Respawn Time", 2500.0, 0.0, 10000.0, 100.0);
    private final BooleanSetting debug = new BooleanSetting("Debug", true);
    private static final Map<UUID, String> suspectNames;
    private static final Map<Integer, String> confirmedBotNames;
    private static final Map<UUID, Long> suspectJoinTimes;
    private static final Set<Integer> confirmedBotIds;
    private static final Map<UUID, Long> playerAddTimes;

    public AntiBots() {
        super("AntiBots", Category.COMBAT);
        INSTANCE = this;
    }

    public static boolean isBedWarsBot(Entity entity) {
        AntiBots antiBots = INSTANCE;
        if (entity.getId() >= 1000000000 || entity.getId() <= -1) {
            return true;
        }
        if (entity.getName() == null) {
            return true;
        }
        if (entity.getScoreboardName().isEmpty()) {
            return true;
        }
        if (antiBots == null || antiBots.newPlayerTimeout.getValue().floatValue() < 1.0f) {
            return false;
        }
        if (!playerAddTimes.containsKey(entity.getUUID())) {
            return false;
        }
        return (float)(System.currentTimeMillis() - playerAddTimes.get(entity.getUUID())) < antiBots.newPlayerTimeout.getValue().floatValue();
    }

    public static boolean isBot(Entity entity) {
        return confirmedBotIds.contains(entity.getId());
    }

    @EventTarget(0)
    public void onPacket(ReceivePacketEvent packetEvent) {
        if (!packetEvent.isCancelled() && mc.level != null) {
            Packet<?> packet = packetEvent.getPacket();
            if (packet instanceof ClientboundPlayerInfoUpdatePacket clientboundPlayerInfoUpdatePacket) {
                if (clientboundPlayerInfoUpdatePacket.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
                    for (ClientboundPlayerInfoUpdatePacket.Entry entry : clientboundPlayerInfoUpdatePacket.entries()) {
                        GameProfile gameProfile = entry.profile();
                        if (gameProfile == null) continue;
                        UUID uUID = gameProfile.getId();
                        playerAddTimes.put(uUID, System.currentTimeMillis());
                    }
                }
            } else {
                packet = packetEvent.getPacket();
                if (packet instanceof ClientboundAnimatePacket clientboundAnimatePacket) {
                    net.minecraft.world.entity.Entity entity = mc.level.getEntity(clientboundAnimatePacket.getId());
                    if (entity != null && clientboundAnimatePacket.getAction() == 0) {
                        playerAddTimes.remove(entity.getUUID());
                    }
                }
            }
        }
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent worldChangeEvent) {
        suspectNames.clear();
        confirmedBotNames.clear();
        confirmedBotIds.clear();
        suspectJoinTimes.clear();
        playerAddTimes.clear();
    }

    @Override
    protected void onEnable() { onWorldChange(null); }

    @Override
    protected void onDisable() { onWorldChange(null); }

    @EventTarget
    public void onDisconnect(DisconnectEvent event) { onWorldChange(null); }

    @EventTarget
    public void onMotion(MotionEvent motionEvent) {
        if (motionEvent.isPost()) {
            for (Map.Entry<UUID, Long> entry : suspectJoinTimes.entrySet()) {
                if (System.currentTimeMillis() - entry.getValue() <= 500L) continue;
                suspectJoinTimes.remove(entry.getKey());
                suspectNames.remove(entry.getKey());
            }
        }
    }

    @EventTarget(0)
    public void onPacketBot(ReceivePacketEvent packetEvent) {
        if (packetEvent.isCancelled()) {
            return;
        }
        Object packet = packetEvent.getPacket();
        if (packet instanceof ClientboundPlayerInfoUpdatePacket infoUpdate) {
            if (!infoUpdate.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
                return;
            }
            for (ClientboundPlayerInfoUpdatePacket.Entry entry : infoUpdate.entries()) {
                if (entry.displayName() == null
                        || !entry.displayName().getSiblings().isEmpty()
                        || entry.gameMode() != GameType.SURVIVAL) {
                    continue;
                }
                if (entry.profile() == null) continue;
                UUID uuid = entry.profile().getId();
                suspectJoinTimes.put(uuid, System.currentTimeMillis());
                suspectNames.put(uuid, entry.displayName().getString());
            }
            return;
        }
        if (packet instanceof ClientboundAddPlayerPacket addPlayer) {
            if (!suspectJoinTimes.containsKey(addPlayer.getPlayerId())) {
                return;
            }
            String botName = suspectNames.get(addPlayer.getPlayerId());
            if (this.debug.getValue()) {
                ChatUtil.print("Bot Detected! (" + botName + ")");
            }
            confirmedBotNames.put(addPlayer.getEntityId(), botName);
            suspectJoinTimes.remove(addPlayer.getPlayerId());
            suspectNames.remove(addPlayer.getPlayerId());
            confirmedBotIds.add(addPlayer.getEntityId());
            return;
        }
        if (packet instanceof ClientboundRemoveEntitiesPacket removePacket) {
            for (Integer entityId : removePacket.getEntityIds()) {
                if (!confirmedBotIds.contains(entityId)) continue;
                String name = confirmedBotNames.remove(entityId);
                if (this.debug.getValue()) {
                    ChatUtil.print("Bot Removed! (" + name + ")");
                }
                confirmedBotIds.remove(entityId);
            }
        }
    }

    static {
        suspectNames = new ConcurrentHashMap<>();
        confirmedBotNames = new ConcurrentHashMap<>();
        suspectJoinTimes = new ConcurrentHashMap<>();
        confirmedBotIds = ConcurrentHashMap.newKeySet();
        playerAddTimes = new ConcurrentHashMap<>();
    }
}
