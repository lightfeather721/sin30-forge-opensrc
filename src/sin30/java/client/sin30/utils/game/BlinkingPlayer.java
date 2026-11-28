package client.sin30.utils.game;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

/** A client-side copy that marks the position currently known by the server. */
public final class BlinkingPlayer extends RemotePlayer {
    private final AbstractClientPlayer source;

    public BlinkingPlayer(AbstractClientPlayer source) {
        super(Minecraft.getInstance().level, new GameProfile(UUID.randomUUID(), "Server Position"));
        this.source = source;
        this.copyPosition(source);
        this.noPhysics = true;
        this.yRotO = this.getYRot();
        this.xRotO = this.getXRot();
        this.yHeadRot = source.yHeadRot;
        this.yBodyRot = source.yBodyRot;
        this.yHeadRotO = this.yHeadRot;
        this.yBodyRotO = this.yBodyRot;
        Byte model = source.getEntityData().get(Player.DATA_PLAYER_MODE_CUSTOMISATION);
        this.entityData.set(Player.DATA_PLAYER_MODE_CUSTOMISATION, model);
    }

    @Override
    public boolean isSkinLoaded() {
        return this.source.isSkinLoaded();
    }

    @Override
    public ResourceLocation getSkinTextureLocation() {
        return this.source.getSkinTextureLocation();
    }

    @Override
    public boolean isCapeLoaded() {
        return this.source.isCapeLoaded();
    }

    @Override
    public ResourceLocation getCloakTextureLocation() {
        return this.source.getCloakTextureLocation();
    }

    public void syncAppearanceFromSource() {
        float yaw = unwrapDegrees(this.getYRot(), this.source.getYRot());
        float headYaw = unwrapDegrees(this.yHeadRot, this.source.yHeadRot);
        float bodyYaw = unwrapDegrees(this.yBodyRot, this.source.yBodyRot);
        this.setYRot(yaw);
        this.setXRot(this.source.getXRot());
        this.yRotO = unwrapDegrees(yaw, this.source.yRotO);
        this.xRotO = this.source.xRotO;
        this.yHeadRot = headYaw;
        this.yHeadRotO = unwrapDegrees(headYaw, this.source.yHeadRotO);
        this.yBodyRot = bodyYaw;
        this.yBodyRotO = unwrapDegrees(bodyYaw, this.source.yBodyRotO);
        this.setPose(this.source.getPose());
        this.setSprinting(this.source.isSprinting());
        this.setShiftKeyDown(this.source.isShiftKeyDown());
        this.setHealth(this.source.getHealth());
        this.swinging = this.source.swinging;
        this.swingingArm = this.source.swingingArm;
        this.swingTime = this.source.swingTime;
        this.oAttackAnim = this.source.oAttackAnim;
        this.attackAnim = this.source.attackAnim;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setItemSlot(slot, this.source.getItemBySlot(slot).copy());
        }
    }

    private static float unwrapDegrees(float reference, float angle) {
        return reference + Mth.wrapDegrees(angle - reference);
    }

    @Override
    public boolean isPickable() {
        // The visual server-position body must never become the attack target.
        return false;
    }
}
