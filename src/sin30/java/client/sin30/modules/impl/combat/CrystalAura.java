package client.sin30.modules.impl.combat;

import java.util.Comparator;
import java.util.stream.StreamSupport;

import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.PreMotionEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.utils.game.RotationUtil;
import client.sin30.utils.rotation.Rotation;
import client.sin30.event.EventTarget;

public class CrystalAura
extends Module {
    public static CrystalAura INSTANCE;
    public static Rotation aimRotation;
    private Entity crystalTarget;

    public CrystalAura() {
        super("CrystalAura", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    protected void onEnable() { clearTarget(); }

    @Override
    protected void onDisable() { clearTarget(); }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) { clearTarget(); }

    @EventTarget
    public void onDisconnect(DisconnectEvent event) { clearTarget(); }

    private void clearTarget() { aimRotation = null; this.crystalTarget = null; }

    @EventTarget
    public void onTick(TickEvent event) {
        clearTarget();
        if (mc.player == null || mc.level == null) return;
        this.crystalTarget = StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false)
                .filter(entity -> entity instanceof EndCrystal && entity.isAlive() && !entity.isRemoved())
                .filter(entity -> RotationUtil.getMinHitDistance(entity, RotationUtil.entityRotation(entity)) <= 3.0)
                .min(Comparator.comparingDouble(entity -> mc.player.distanceToSqr(entity))).orElse(null);
        if (this.crystalTarget != null) aimRotation = RotationUtil.entityRotation(this.crystalTarget);
    }

    @EventTarget
    public void onPreMotion(PreMotionEvent preMotionEvent) {
        if (this.crystalTarget != null && this.crystalTarget.isAlive() && !this.crystalTarget.isRemoved()
                && aimRotation != null && mc.player != null && mc.getConnection() != null) {
            float prevYaw = mc.player.getYRot();
            float prevPitch = mc.player.getXRot();
            mc.player.setYRot(aimRotation.getYaw());
            mc.player.setXRot(aimRotation.getPitch());
            mc.getConnection().send(ServerboundInteractPacket.createAttackPacket(this.crystalTarget, false));
            mc.player.swing(InteractionHand.MAIN_HAND);
            mc.player.setYRot(prevYaw);
            mc.player.setXRot(prevPitch);
            this.crystalTarget = null;
        }
    }
}
