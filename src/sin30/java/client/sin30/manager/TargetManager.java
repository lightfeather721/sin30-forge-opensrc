package client.sin30.manager;

import client.sin30.ClientBase;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.GameTickEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.impl.combat.KillAura;
import client.sin30.utils.game.RotationUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Shared, live combat candidates, filtered by KillAura's target settings. */
public final class TargetManager extends ClientBase {
    public static TargetManager INSTANCE;
    private final List<LivingEntity> targets = new ArrayList<>();

    public TargetManager() {
        INSTANCE = this;
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        targets.clear();
    }

    @EventTarget
    public void onGameTick(GameTickEvent event) {
        targets.clear();
        if (mc == null || mc.player == null || mc.level == null || KillAura.INSTANCE == null) return;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && KillAura.INSTANCE.isValidTarget(living)) targets.add(living);
        }
    }

    public Stream<LivingEntity> getTargetsStream(float range) {
        if (mc == null || mc.player == null) return Stream.empty();
        var eye = mc.player.getEyePosition();
        return new ArrayList<>(targets).stream().filter(LivingEntity::isAlive)
                .filter(entity -> RotationUtil.closestPoint(eye, entity.getBoundingBox()).distanceTo(eye) <= range);
    }

    public List<LivingEntity> getTargets(float range) {
        return getTargetsStream(range).toList();
    }

    public List<LivingEntity> getTargetList() {
        return List.copyOf(targets);
    }
}
