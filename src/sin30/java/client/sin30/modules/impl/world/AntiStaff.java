package client.sin30.modules.impl.world;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddPlayerPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import client.sin30.event.impl.ReceivePacketEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.event.EventTarget;

public class AntiStaff extends Module {
    public static AntiStaff INSTANCE;

    private static final String STAFF_LIST_B64 = "QuermeaQnOaXoOmHj+Wfn+mbqizkuInlm73mnYAs56yZ5qmZLE1lbmdDaGVuMzg4NCxBbmRyZXdrcmlzdCxGaWE5LOaeq+iQp+ael+eEtiznu7/osYbkuYPjgZXjgpMs5oqW6Z+z5Li25bCP5YyqLOaKlumfs19hd2Hpqazljp8sTW5hbUxlb18s5Lit5LqM5bCR5bm0REws5p6V5LiK5Lmm5Li25aGR5pyb5pyILElhbU1vbGluY2VuXywsQ29GdV9fLOaWl+aImOiDnOS9myzlj6rnjqnmlqXlgJks5p6V5LiK5Lmm5Li26Zuq5aScLGFpeXVraSxDYW5keUFwb3N0bGUsY2h1bnlpMSzmtYHlvbHlj6rkvJrlmKTlmKTlmKQscXRlc2RmXzY3NCxxeHRtbGM5OSxTa3lmb3ks56We5Z2R5LmL6YCXLOWco+S4iuiNo+iAgDIzMyzlsI/lhpvlkJvkuLblpKnkvb/kuYvnv7ws5p6V5LiK5Lmm5Li25YKy5a+SLF93aW5uZXJfLFNreV9ZdWFueGlhbw==";

    private static final Set<String> STAFF = Arrays.stream(new String(Base64.getDecoder().decode(STAFF_LIST_B64),
            StandardCharsets.UTF_8).split(",")).filter(name -> !name.isEmpty()).collect(Collectors.toUnmodifiableSet());

    public AntiStaff() {
        super("AntiStaff", Category.WORLD);
        INSTANCE = this;
    }

    @EventTarget
    public void onPacket(ReceivePacketEvent packetEvent) {
        Packet<?> packet = packetEvent.getPacket();
        if (packet instanceof ClientboundPlayerInfoUpdatePacket clientboundPlayerInfoUpdatePacket) {
            if (clientboundPlayerInfoUpdatePacket.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) {
                for (ClientboundPlayerInfoUpdatePacket.Entry entry : clientboundPlayerInfoUpdatePacket.entries()) {
                    if (entry.profile() != null) {
                        String name = entry.profile().getName();
                        if (name != null && !name.isEmpty() && STAFF.contains(name)) {
                            this.exitGame(); return;
                        }
                    }
                    if (entry.displayName() != null) {
                        String display = entry.displayName().getString();
                        if (!display.isEmpty() && STAFF.contains(display)) {
                            this.exitGame(); return;
                        }
                    }
                }
            }
        } else if (packet instanceof ClientboundAddPlayerPacket clientboundAddPlayerPacket) {
            if (mc.getConnection() != null) {
                var info = mc.getConnection().getPlayerInfo(clientboundAddPlayerPacket.getPlayerId());
                if (info != null && (STAFF.contains(info.getProfile().getName())
                        || info.getTabListDisplayName() != null && STAFF.contains(info.getTabListDisplayName().getString()))) {
                    this.exitGame(); return;
                }
            }
            if (clientboundAddPlayerPacket.getPlayerId() != null && mc.level != null) {
                net.minecraft.world.entity.Entity entity = mc.level.getEntity(clientboundAddPlayerPacket.getEntityId());
                if (entity != null) {
                    String name = entity.getName().getString();
                    if (!name.isEmpty() && STAFF.contains(name)) {
                        this.exitGame(); return;
                    }
                }
            }
        }
    }

    private void exitGame() {
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand("hub");
        }
    }
}
