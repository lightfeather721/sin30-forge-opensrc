package client.sin30.modules.impl.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;


public class OldHitting extends Module {
    private final ModeSetting animationModeSetting = new ModeSetting("Animation", "1.7", "Slide").withDefault("1.7");
    private final NumberSetting sizeSetting = new NumberSetting("Size", 1.0, 0.1, 3.0, 0.1);
    private final NumberSetting speedSetting = new NumberSetting("Speed", 1.0, 0.1, 5.0, 0.1);
    private final NumberSetting xOffsetSetting = new NumberSetting("X-Offset", 0.0, -2.0, 2.0, 0.05);
    private final NumberSetting yOffsetSetting = new NumberSetting("Y-Offset", 0.0, -2.0, 2.0, 0.05);
    private final NumberSetting zOffsetSetting = new NumberSetting("Z-Offset", 0.0, -2.0, 2.0, 0.05);
    public static OldHitting INSTANCE;

    public OldHitting() {
        super("OldHitting", Category.RENDER);
        INSTANCE = this;
    }

    public boolean isKillAuraAttacking() {
        var aura = client.sin30.modules.impl.combat.KillAura.INSTANCE;
        return aura != null && aura.isEnabled() && aura.fakeAutoBlock.getValue()
                && client.sin30.modules.impl.combat.KillAura.aimingTarget != null;
    }


    public static void applyTranslate(double tx, double ty, double tz, PoseStack poseStack) {
        poseStack.translate(tx, ty, tz);
    }

    
    public static void applyRotate(float angle, float ax, float ay, float az, PoseStack poseStack) {
        float length = Mth.sqrt(ax * ax + ay * ay + az * az);
        if (length < 1.0E-5f || Math.abs(angle) < 1.0E-5f) return;
        poseStack.mulPose(new Quaternionf().rotationAxis(angle * ((float) Math.PI / 180.0f),
                ax / length, ay / length, az / length));
    }

    public static void applyScale(float sx, float sy, float sz, PoseStack poseStack) {
        poseStack.scale(sx, sy, sz);
    }

    public void applyHitAnimation(PoseStack pose, float progress, HumanoidArm arm, float equip) {
        float swing = Mth.clamp(progress * speedSetting.getValue().floatValue(), 0.0f, 1.0f);
        float size = sizeSetting.getValue().floatValue();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float f2 = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        pose.translate(xOffsetSetting.getValue().floatValue() * side,
                yOffsetSetting.getValue().floatValue(), zOffsetSetting.getValue().floatValue());

        String mode = animationModeSetting.getValue();
        switch (mode) {
            case "Slide" -> {
                t(pose, .648f * side, -.55f, -.72f);
                r(pose, 77 * side, 0, 1, 0); r(pose, -10 * side, 0, 0, 1);
                r(pose, -80, 1, 0, 0); r(pose, -f2 * 20, 1, 0, 0); s(pose, 1.2f);
            }
            case "1.7" -> { firstPerson(pose, side, equip, swing); block(pose, side); }
        }
        s(pose, size / (mode.equals("Slide") ? 1.2f : .4f));
    }
    private static void firstPerson(PoseStack pose, int side, float equip, float swing) {
        t(pose, side * .56f, -.52f + equip * -.6f, -.72f); r(pose, side * 45, 0, 1, 0);
        float sq = Mth.sin(swing * swing * (float) Math.PI);
        float root = Mth.sin(Mth.sqrt(Math.max(0, swing)) * (float) Math.PI);
        r(pose, side * sq * -20, 0, 1, 0); r(pose, side * root * -20, 0, 0, 1);
        r(pose, root * -80, 1, 0, 0); s(pose, .4f);
    }

    private static void block(PoseStack pose, int side) {
        t(pose, side * -.5f, .2f, 0); r(pose, side * 30, 0, 1, 0);
        r(pose, -80, 1, 0, 0); r(pose, side * 60, 0, 1, 0);
    }

    private static void t(PoseStack pose, double x, double y, double z) { pose.translate(x, y, z); }
    private static void r(PoseStack pose, float a, float x, float y, float z) { applyRotate(a, x, y, z, pose); }
    private static void s(PoseStack pose, float value) { pose.scale(value, value, value); }
}
