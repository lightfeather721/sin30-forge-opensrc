package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.WrapInvoke;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.asm.Invocation;
import client.sin30.event.impl.*;
import client.sin30.utils.game.PlayerUtil;
import client.sin30.utils.misc.ReflectionUtil;
import client.sin30.utils.rotation.RotationHandler;
import client.sin30.modules.impl.movement.NoDelay;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.render.FullBright;
import client.sin30.modules.impl.render.NoBlinded;

@Patch(LivingEntity.class)
public class LivingEntityPatch {
    @Inject(method = "aiStep", desc = "()V", at = @At(At.Type.HEAD))
    public static void onAiStep(LivingEntity entity, CallbackInfo callbackInfo) {
        if (shouldFastDig(entity)) {
            ReflectionUtil.setJumpDelay(entity, 0);
        }
    }

    private static boolean shouldFastDig(LivingEntity entity) {
        return Sin30Client.isReady() && entity == ClientBase.mc.player
                && NoDelay.INSTANCE != null && NoDelay.INSTANCE.isEnabled() && NoDelay.INSTANCE.fastDig.getValue()
                && (client.sin30.modules.impl.movement.Scaffold.INSTANCE == null || !client.sin30.modules.impl.movement.Scaffold.INSTANCE.isEnabled());
    }

    @Inject(method = "hasEffect", desc = "(Lnet/minecraft/world/effect/MobEffect;)Z", at = @At(At.Type.HEAD))
    public static void onHasEffect(LivingEntity entity, MobEffect effect, CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady() || entity != ClientBase.mc.player) return;
        if (effect == MobEffects.BLINDNESS && NoBlinded.INSTANCE != null && NoBlinded.INSTANCE.isEnabled()) {
            callbackInfo.result = false;
            callbackInfo.cancel();
        } else if (effect == MobEffects.NIGHT_VISION && (FreeCam.shouldUseFullBrightness()
                || FullBright.INSTANCE != null && FullBright.INSTANCE.isEnabled())) {
            callbackInfo.result = true;
            callbackInfo.cancel();
        }
    }

    @WrapInvoke(method = "tickHeadTurn", desc = "(FF)F", target = "net/minecraft/world/entity/Entity/getYRot", targetDesc = "()F")
    public static float onTickHeadTurn(LivingEntity entity, float yaw, float partial, Invocation<LivingEntity, Float> original) throws Exception {
        float currentYaw = original.call();
        RotationAnimationEvent event = new RotationAnimationEvent(currentYaw, 0, 0, 0);
        if (Sin30Client.isReady() && entity == ClientBase.mc.player) {
            Sin30Client.getInstance().getEventBus().call(event);
        }
        return event.getYaw();
    }

    @WrapInvoke(method = "tick", desc = "()V", target = "net/minecraft/world/entity/Entity/getYRot", targetDesc = "()F")
    public static float onTickGetYRot(LivingEntity entity, Invocation<LivingEntity, Float> original) throws Exception {
        return Sin30Client.isReady() && entity == ClientBase.mc.player ? ClientBase.yaw : original.call();
    }

    @WrapInvoke(method = "jumpFromGround", desc = "()V", target = "net/minecraft/world/entity/Entity/getYRot", targetDesc = "()F")
    public static float onJumpGetYRot(LivingEntity entity, Invocation<LivingEntity, Float> original) throws Exception {
        float yaw = original.call();
        JumpMarkerEvent event = new JumpMarkerEvent(yaw);
        if (Sin30Client.isReady() && entity == ClientBase.mc.player) {
            Sin30Client.getInstance().getEventBus().call(event);
            ClientBase.yaw = event.getYaw();
        }
        return event.getYaw();
    }

    @Inject(method = "travel", desc = "(Lnet/minecraft/world/phys/Vec3;)V", at = @At(At.Type.HEAD))
    public static void onTravel(LivingEntity entity, Vec3 movement, CallbackInfo callbackInfo) throws Exception {
        if (!Sin30Client.isReady() || entity == null || entity != ClientBase.mc.player) return;
        JumpEvent event = new JumpEvent();
        Sin30Client.getInstance().getEventBus().call(event);
        if (event.isCancelled()) {
            PlayerUtil.updateWalkAnim();
        }
        callbackInfo.cancelled = event.isCancelled();
    }

    @WrapInvoke(method = "travel", desc = "(Lnet/minecraft/world/phys/Vec3;)V", target = "net/minecraft/world/entity/Entity/getXRot", targetDesc = "()F")
    public static float onTravelGetXRot(LivingEntity entity, Vec3 movement, Invocation<LivingEntity, Float> original) throws Exception {
        float pitch = original.call();
        FallFlyingEvent event = new FallFlyingEvent(pitch);
        if (Sin30Client.isReady()) {
            Sin30Client.getInstance().getEventBus().call(event);
        }
        return event.getPitch();
    }

    @Inject(method = "hurt", desc = "(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At(At.Type.HEAD))
    public static void onHurt(LivingEntity entity, DamageSource source, float amount, CallbackInfo callbackInfo) {
        if (Sin30Client.isReady()) {
            Sin30Client.getInstance().getEventBus().call(new EntityHurtEvent(entity, source, amount));
        }
    }
}
