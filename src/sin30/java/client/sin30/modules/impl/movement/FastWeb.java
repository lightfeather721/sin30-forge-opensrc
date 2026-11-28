package client.sin30.modules.impl.movement;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.GameTickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Grim-style horizontal movement while the player intersects a cobweb. */
public final class FastWeb extends Module {
    public static FastWeb INSTANCE;

    public final NumberSetting strength = new NumberSetting(
            "Strength", 0.8, 0.3, 1.05, 0.05);

    /** Reused across ticks so the cobweb probe does not allocate a position per tick. */
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    public FastWeb() {
        super("FastWeb", Category.MOVEMENT);
        INSTANCE = this;
    }

    @EventTarget
    public void onGameTick(GameTickEvent event) {
        if (mc == null || mc.player == null || mc.level == null) return;
        if (mc.player.isSpectator() || mc.player.getAbilities().flying) return;
        if (!isInsideCobweb()) return;

        float forward = mc.player.input.forwardImpulse;
        float strafe = mc.player.input.leftImpulse;
        if (forward == 0.0f && strafe == 0.0f) return;

        Vec3 direction = inputDirection(forward, strafe);
        if (direction == null) return;

        double inject = strength.getValue().doubleValue() * 0.15 / 0.25;
        Vec3 velocity = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(
                velocity.x + direction.x * inject,
                velocity.y,
                velocity.z + direction.z * inject);
    }

    private boolean isInsideCobweb() {
        AABB box = mc.player.getBoundingBox();
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(box.minY);
        int maxY = Mth.floor(box.maxY);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    if (mc.level.getBlockState(pos).getBlock() == Blocks.COBWEB) return true;
                }
            }
        }
        return false;
    }

    static Vec3 inputDirection(float forward, float strafe, float yaw) {
        float f = Mth.clamp(forward, -1.0f, 1.0f);
        float s = Mth.clamp(strafe, -1.0f, 1.0f);
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double x = s * cos - f * sin;
        double z = f * cos + s * sin;
        double length = Math.sqrt(x * x + z * z);
        if (length < 1.0E-6) return null;
        return new Vec3(x / length, 0.0, z / length);
    }

    private Vec3 inputDirection(float forward, float strafe) {
        return inputDirection(forward, strafe, mc.player.getYRot());
    }
}
