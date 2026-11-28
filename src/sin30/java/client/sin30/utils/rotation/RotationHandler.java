package client.sin30.utils.rotation;

import client.sin30.ClientBase;
import client.sin30.Sin30Client;
import client.sin30.modules.impl.combat.*;
import client.sin30.modules.impl.world.Nuker;
import client.sin30.modules.impl.world.BlockIn;
import client.sin30.modules.impl.world.AutoProtectBed;
import client.sin30.modules.impl.world.PacketBreak;
import client.sin30.modules.impl.player.*;
import client.sin30.modules.impl.movement.Scaffold;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.CameraPitchEvent;
import client.sin30.event.impl.ChatEvent;
import client.sin30.event.impl.FallFlyingEvent;
import client.sin30.event.impl.JumpMarkerEvent;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.RayTraceEvent;
import client.sin30.event.impl.RotationAnimationEvent;
import client.sin30.event.impl.RotationEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.event.impl.UseItemRayTraceEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.utils.animation.TickTimer;
import client.sin30.utils.misc.ReflectionUtil;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

import java.util.Random;

/** Resolves combat rotation ownership before the movement packet is emitted. */
public final class RotationHandler extends ClientBase {
    public static Rotation targetRotation;
    public static Rotation prevRotation;
    public static Rotation sentRotation;
    public static Rotation prevSentRotation;
    public static boolean isRotating;
    private static Rotation requestedRotation;
    private static float lastWireYaw = Float.NaN;
    private static float lastWirePitch = Float.NaN;
    private static final double[] ROTATION_STEPS = {0.0, 5.625, 11.25, 16.875, 22.5, 28.125, 33.75, 39.375, 45.0,
            50.625, 56.25, 61.875, 67.5, 73.125, 78.75, 84.375, 90.0};
    private static final Random NATURAL_RANDOM = new Random();

    public static void setTargetRotation(Rotation rotation) {
        if (rotation == null || !Float.isFinite(rotation.getYaw()) || !Float.isFinite(rotation.getPitch())) return;
        rotation.setPitch(Mth.clamp(rotation.getPitch(), -90.0f, 90.0f));
        targetRotation = rotation;
        float base = sentRotation == null ? rotation.getYaw() : sentRotation.getYaw();
        float yaw = sentRotation == null ? rotation.getYaw() : base + Mth.wrapDegrees(rotation.getYaw() - base);
        ClientBase.yaw = naturalizeYaw(yaw, base);
    }

    public static void requestRotation(Rotation rotation) {
        requestedRotation = rotation;
    }

    public static float toServerYaw(float yaw) {
        return yaw < 360.0f && yaw > -360.0f ? yaw + 720.0f : yaw;
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        prevRotation = null;
        targetRotation = null;
        sentRotation = null;
        prevSentRotation = null;
        requestedRotation = null;
        lastWireYaw = Float.NaN;
        lastWirePitch = Float.NaN;
        isRotating = false;
    }

    @EventTarget(value = 0)
    public void onTick(TickEvent event) {
        TickTimer.tickAll();
    }

    @EventTarget(value = 0)
    public void onPacket(PacketEvent event) {
        Object packet = event.getPacket();
        if (packet instanceof ServerboundMovePlayerPacket move) {
            float yaw = move.getYRot(0.0f);
            float serverYaw = toServerYaw(yaw);
            if (Float.floatToIntBits(serverYaw) != Float.floatToIntBits(yaw)) ReflectionUtil.setYRot(move, serverYaw);
        }
        if (packet instanceof ServerboundChatPacket chat && Sin30Client.isReady()) {
            ChatEvent chatEvent = new ChatEvent(chat.message());
            Sin30Client.getInstance().getEventBus().call(chatEvent);
            if (chatEvent.isCancelled()) event.setCancelled(true);
        }
    }

    @EventTarget(value = 4)
    public void onTickHigh(TickEvent event) {
        if (mc == null || mc.player == null) return;
        Rotation requested = requestedRotation;
        requestedRotation = null;
        Displace displace = Displace.INSTANCE;
        CrystalAura crystal = CrystalAura.INSTANCE;
        AutoThrow autoThrow = AutoThrow.INSTANCE;
        KillAura aura = KillAura.INSTANCE;
        AntiKB antiKB = AntiKB.INSTANCE;
        if (displace != null && displace.isEnabled() && displace.getActiveRotation() != null) {
            requested = displace.getActiveRotation();
        } else if (AutoMLG.INSTANCE != null && AutoMLG.INSTANCE.isEnabled() && AutoMLG.INSTANCE.targetRotation != null) {
            requested = AutoMLG.INSTANCE.targetRotation; AutoMLG.INSTANCE.targetRotation = null;
        } else if (crystal != null && crystal.isEnabled() && CrystalAura.aimRotation != null) {
            requested = CrystalAura.aimRotation;
        } else if (MidPearl.INSTANCE != null && MidPearl.INSTANCE.isEnabled() && MidPearl.targetRotation != null) {
            requested = MidPearl.targetRotation;
        } else if (Helper.INSTANCE != null && Helper.INSTANCE.isEnabled() && Helper.INSTANCE.hasTargetRotation()) {
            requested = Helper.targetRotation;
        } else if (AutoWeb.INSTANCE != null && AutoWeb.INSTANCE.isEnabled() && AutoWeb.targetRotation != null) {
            requested = AutoWeb.targetRotation;
        } else if (autoThrow != null && autoThrow.isEnabled() && autoThrow.targetRotation != null) {
            requested = autoThrow.targetRotation;
        } else if (PacketBreak.INSTANCE != null && PacketBreak.INSTANCE.isEnabled()
                && PacketBreak.INSTANCE.targetRotation != null) {
            requested = PacketBreak.INSTANCE.targetRotation;
        } else if (Nuker.INSTANCE != null && Nuker.INSTANCE.isEnabled() && Nuker.INSTANCE.targetRotation != null) {
            requested = Nuker.INSTANCE.targetRotation;
        } else if (BlockIn.INSTANCE != null && BlockIn.INSTANCE.isEnabled() && BlockIn.INSTANCE.targetRotation != null) {
            requested = BlockIn.INSTANCE.targetRotation;
        } else if (AutoProtectBed.INSTANCE != null && AutoProtectBed.INSTANCE.isEnabled()
                && AutoProtectBed.INSTANCE.getTargetRotation() != null) {
            requested = AutoProtectBed.INSTANCE.getTargetRotation();
        } else if (Scaffold.INSTANCE != null && Scaffold.INSTANCE.isEnabled() && Scaffold.INSTANCE.rots != null
                && (aura == null || !aura.shouldTakeScaffoldRotation())) {
            requested = Scaffold.INSTANCE.rots;
        } else if (aura != null && aura.isEnabled() && KillAura.target != null && aura.rotation != null) {
            requested = aura.rotation;
        } else if (Scaffold.INSTANCE != null && Scaffold.INSTANCE.isEnabled() && Scaffold.INSTANCE.rots != null) {
            requested = Scaffold.INSTANCE.rots;
        } else if (antiKB != null && antiKB.isEnabled() && AntiKB.rotation != null) {
            requested = AntiKB.rotation;
        }
        targetRotation = null;
        if (requested != null) setTargetRotation(requested);
        isRotating = targetRotation != null;
        if (!isRotating) {
            ClientBase.yaw = mc.player.getYRot();
            sentRotation = sentRotation == null ? new Rotation(mc.player.getYRot(), mc.player.getXRot()) : sentRotation;
        }
    }

    @EventTarget
    public void onHeadTurn(RotationAnimationEvent event) {
        if (sentRotation != null && prevSentRotation != null && mc != null && mc.player != null && isRotating) {
            event.setYaw(sentRotation.getYaw());
            event.setLastYaw(prevSentRotation.getYaw());
            event.setPitch(sentRotation.getPitch());
            event.setLastPitch(prevSentRotation.getPitch());
        }
    }

    @EventTarget
    public void onCameraPitch(CameraPitchEvent event) {
        if (isRotating && sentRotation != null && prevSentRotation != null) event.setPitch(sentRotation.getPitch());
    }

    @EventTarget(value = 4)
    public void onMotion(MotionEvent event) {
        // sendPosition reads these fields after the PRE callback. POST runs
        // after packet construction and must not change the recorded rotation.
        if (!event.isPre() || mc == null || mc.player == null) return;
        if (mc.player.tickCount <= 1 && Sin30Client.isReady()) Sin30Client.getInstance().getEventBus().call(new WorldChangeEvent());
        prevSentRotation = sentRotation;
        float vanillaYaw = event.getYaw();
        float vanillaPitch = event.getPitch();
        if (!isRotating || targetRotation == null) {
            float baseYaw = sentRotation == null ? vanillaYaw : sentRotation.getYaw();
            float accumulatedYaw = sentRotation == null ? vanillaYaw : baseYaw + Mth.wrapDegrees(vanillaYaw - baseYaw);
            float yaw = naturalizeYaw(accumulatedYaw, baseYaw);
            float pitch = naturalizePitch(vanillaPitch, sentRotation == null ? vanillaPitch : sentRotation.getPitch());
            event.setYaw(yaw); event.setPitch(pitch); guardDuplicateRotation(event);
            prevRotation = sentRotation = new Rotation(event.getYaw(), Mth.clamp(event.getPitch(), -90.0f, 90.0f));
            ClientBase.yaw = sentRotation.getYaw();
            return;
        }
        float baseYaw = sentRotation == null ? vanillaYaw : sentRotation.getYaw();
        float yaw = naturalizeYaw(baseYaw + Mth.wrapDegrees(targetRotation.getYaw() - baseYaw), baseYaw);
        float pitch = naturalizePitch(Mth.clamp(targetRotation.getPitch(), -90.0f, 90.0f),
                sentRotation == null ? targetRotation.getPitch() : sentRotation.getPitch());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            event.setYaw(yaw); event.setPitch(pitch); guardDuplicateRotation(event);
        }
        sentRotation = new Rotation(event.getYaw(), Mth.clamp(event.getPitch(), -90.0f, 90.0f));
        prevRotation = sentRotation.clone();
        ClientBase.yaw = sentRotation.getYaw();
    }

    @EventTarget
    public void onRayTrace(RayTraceEvent event) {
        if (targetRotation != null && mc != null && event.entity == mc.player && isRotating) {
            event.setYaw(targetRotation.getYaw()); event.setPitch(targetRotation.getPitch());
        }
    }

    @EventTarget
    public void onUseItemRayTrace(UseItemRayTraceEvent event) {
        if (targetRotation != null && isRotating) {
            event.setYaw(targetRotation.getYaw()); event.setPitch(targetRotation.getPitch());
        }
    }

    @EventTarget
    public void onRotation(RotationEvent event) {
        if (isRotating && targetRotation != null) event.setYaw(targetRotation.getYaw());
    }

    @EventTarget
    public void onJump(JumpMarkerEvent event) {
        if (isRotating && targetRotation != null) event.setYaw(targetRotation.getYaw());
    }

    @EventTarget
    public void onFallFlying(FallFlyingEvent event) {
        if (isRotating && targetRotation != null) event.setPitch(targetRotation.getPitch());
    }

    private static boolean landsOnKnownStep(double delta) {
        if (!Double.isFinite(delta)) return false;
        for (double step : ROTATION_STEPS) {
            if (step == 0.0 ? Math.abs(delta) <= 1.0E-10 : Math.abs(delta / step - Math.rint(delta / step)) <= 1.0E-10) return true;
        }
        return false;
    }

    private static float naturalizeYaw(float value, float reference) {
        double delta = Math.abs(Mth.wrapDegrees(value - reference));
        double mod = Math.abs(value % 360.0f);
        boolean quantized = landsOnKnownStep(delta) || mod <= 1.0E-4 || Math.abs(mod - 360.0) <= 1.0E-4;
        return quantized ? value + (float) (NATURAL_RANDOM.nextGaussian() * 0.005) : value;
    }

    private static float naturalizePitch(float value, float reference) {
        return landsOnKnownStep(Math.abs(value - reference)) || Math.abs(Math.abs(value) - 90.0f) <= 1.0E-4
                ? Mth.clamp(value + (float) (NATURAL_RANDOM.nextGaussian() * 0.005), -90.0f, 90.0f) : value;
    }

    private static void guardDuplicateRotation(MotionEvent event) {
        float value = event.getYaw();
        float pitch = Mth.clamp(event.getPitch(), -90.0f, 90.0f);
        if (value == lastWireYaw && pitch == lastWirePitch) value += 0.0025f + NATURAL_RANDOM.nextFloat() * 0.005f;
        event.setYaw(value);
        lastWireYaw = value;
        lastWirePitch = pitch;
    }
}
