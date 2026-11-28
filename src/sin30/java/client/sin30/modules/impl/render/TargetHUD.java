package client.sin30.modules.impl.render;

import client.sin30.Sin30Client;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.AttackEntityEvent;
import client.sin30.event.impl.DisconnectEvent;
import client.sin30.event.impl.EntityHurtEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.gui.click.TargetHudLayoutScreen;
import client.sin30.gui.click.TargetHudCard;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.modules.impl.combat.KillAura;
import client.sin30.settings.impl.ActionSetting;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ColorSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.MultiSelectSetting;
import client.sin30.settings.impl.NumberSetting;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import client.sin30.utils.render.ProjectionUtil;
import client.sin30.utils.math.Vector2f;
import client.sin30.render.esp.EspLayout;

/** Sin30 TargetHUD behaviour expressed through the sin30 module/settings system. */
public final class TargetHUD extends Module {
    public static TargetHUD INSTANCE;

    public final ModeSetting position = new ModeSetting("Position", "Screen", "World").withDefault("Screen");
    public final ActionSetting editLayout = new ActionSetting("Edit layout", () -> {
        if (mc != null) mc.setScreen(new TargetHudLayoutScreen(mc.screen, this));
    });
    public final NumberSetting linger = new NumberSetting("Linger", 1.0, 0.0, 3.0, 0.1);
    public final NumberSetting heightOffset = new NumberSetting("Height offset", 0.6000000000000001, -3.0, 3.0, 0.1,
            () -> position.is("World"));
    /** World projected offset, expressed in projected entity heights. Hidden from the normal settings panel. */
    public final NumberSetting worldOffsetX = new NumberSetting("World offset X", 0.0, -3.0, 3.0, 0.01,
            () -> false);
    public final NumberSetting worldOffsetY = new NumberSetting("World offset Y", 0.0, -3.0, 3.0, 0.01,
            () -> false);
    /** World layout editor state; hidden from the regular settings list and saved with the module. */
    public final NumberSetting worldZone = new NumberSetting("World zone", 0, 0, 3, 1,
            () -> false);
    public final BooleanSetting worldFreeLayout = new BooleanSetting("World free layout", false,
            () -> false);
    public final NumberSetting opacity = new NumberSetting("Opacity", 100.0, 5.0, 100.0, 1.0);
    public final MultiSelectSetting elements = new MultiSelectSetting("Elements",
            "Avatar", "Name", "Health", "Distance", "Status")
            .withDefaults("Avatar", "Name", "Health", "Distance", "Status");
    public final BooleanSetting absorption = new BooleanSetting("Absorption", true);
    public final ColorSetting accent = new ColorSetting("Accent", 0xFFFF615A);

    private LivingEntity displayedTarget;
    private long lastTargetNanos;
    private long lastStateNanos;
    private float visibility;
    private float animatedHealth;
    private float healthTrail;
    // The last real health change stays readable for a short window instead of being recomputed on
    // every call: currentTarget() runs more than once per frame (HudRenderer.arrange() calls it to
    // decide whether the card is worth arranging, then TargetHudCard.draw() calls it again), so a
    // per-call delta would always read 0 by the time the text is drawn.
    private static final long HEALTH_DELTA_HOLD_NANOS = 600_000_000L;
    private float healthDelta;
    private long healthDeltaNanos;
    private float playerHealthDelta;
    private long playerHealthDeltaNanos;
    private float lastMeasuredHealth = Float.NaN;
    private float lastPlayerHealth = Float.NaN;
    private float worldFollowX;
    private float worldFollowY;
    private LivingEntity worldFollowTarget;
    private boolean worldFollowInitialized;

    public record WorldFollowPoint(float x, float y) { }

    public TargetHUD() {
        super("TargetHUD", Category.RENDER);
        INSTANCE = this;
        editLayout.setVisibility(() -> position.is("World"));
    }

    public static TargetHUD active() { return INSTANCE; }

    public void resetWorldLayout() {
        worldOffsetX.setValue(0.0);
        worldOffsetY.setValue(0.0);
        worldZone.setValue(0);
        worldFreeLayout.setValue(false);
    }

    /** Clears target and health interpolation state after a profile reset. */
    public void resetRuntimeState() {
        clearTargetState();
        client.sin30.gui.click.TargetHudCard.resetAnimation();
    }

    /** AttackReduce-style projected anchor with the same four slots used by the world-layout editor. */
    public WorldFollowPoint worldFollow(LivingEntity target, float partialTick, float unitScale) {
        if (mc == null || mc.gameRenderer == null || target == null) return null;
        double x = target.xOld + (target.getX() - target.xOld) * partialTick;
        double feetY = target.yOld + (target.getY() - target.yOld) * partialTick;
        double z = target.zOld + (target.getZ() - target.zOld) * partialTick;
        Vector2f feet = ProjectionUtil.project(x, feetY, z, partialTick);
        Vector2f head = ProjectionUtil.project(x, feetY + target.getBbHeight(), z, partialTick);
        if (!validProjection(feet) || !validProjection(head)) return null;

        float projectedHeight = Math.max(1.0f, Math.abs(feet.y - head.y));
        float projectedWidth = Math.max(1.0f,
                projectedHeight * target.getBbWidth() / Math.max(0.1f, target.getBbHeight()));
        float entityCenterX = (feet.x + head.x) * 0.5f;
        float entityTopY = Math.min(feet.y, head.y);
        float entityBottomY = Math.max(feet.y, head.y);
        float cardWidth = TargetHudCard.TOTAL_WIDTH * unitScale;
        float cardHeight = TargetHudCard.HEIGHT * unitScale;
        float gap = 8.0f * unitScale;
        float defaultX = entityCenterX - cardWidth * 0.5f;
        float defaultY = entityTopY - cardHeight - gap;
        float cardX;
        float cardY;
        if (worldFreeLayout.getValue()) {
            // The editor's free layout is relative to the top anchor.  A
            // previous snapped zone remains stored for the next lock action,
            // so it must not influence the live free-layout position.
            cardX = defaultX;
            cardY = defaultY;
        } else {
            int zone = Math.max(EspLayout.TOP, Math.min(EspLayout.BOTTOM, worldZone.getValue().intValue()));
            switch (zone) {
                case EspLayout.LEFT -> {
                    cardX = entityCenterX - projectedWidth * 0.5f - cardWidth - gap;
                    cardY = (entityTopY + entityBottomY) * 0.5f - cardHeight * 0.5f;
                }
                case EspLayout.RIGHT -> {
                    cardX = entityCenterX + projectedWidth * 0.5f + gap;
                    cardY = (entityTopY + entityBottomY) * 0.5f - cardHeight * 0.5f;
                }
                case EspLayout.BOTTOM -> {
                    cardX = defaultX;
                    cardY = entityBottomY + gap;
                }
                default -> {
                    cardX = defaultX;
                    cardY = defaultY;
                }
            }
        }
        float wantedX = cardX + cardWidth * 0.5f
                + worldOffsetX.getValue().floatValue() * projectedHeight;
        float wantedY = cardY + cardHeight * 0.5f
                + worldOffsetY.getValue().floatValue() * projectedHeight;
        if (!worldFollowInitialized || worldFollowTarget != target || visibility < 0.1f) {
            worldFollowX = wantedX;
            worldFollowY = wantedY;
            worldFollowInitialized = true;
            worldFollowTarget = target;
        } else {
            worldFollowX += (wantedX - worldFollowX) * 0.2f;
            worldFollowY += (wantedY - worldFollowY) * 0.2f;
        }
        return new WorldFollowPoint(worldFollowX, worldFollowY);
    }

    private static boolean validProjection(Vector2f point) {
        return point != null && Float.isFinite(point.x) && Float.isFinite(point.y)
                && point.x != Float.MAX_VALUE && point.y != Float.MAX_VALUE;
    }

    /** Returns the selected target and keeps it visible for the configured linger interval. */
    public LivingEntity currentTarget() {
        long now = System.nanoTime();
        float dt = lastStateNanos == 0L ? 1.0f / 60.0f
                : Math.min(0.1f, Math.max(0.0f, (now - lastStateNanos) / 1_000_000_000.0f));
        lastStateNanos = now;
        LivingEntity live = findLiveTarget();
        if (displayedTarget != null && isDead(displayedTarget)) {
            displayedTarget = null;
            attackedTarget = null;
            lastAttackNanos = 0L;
            lastTargetNanos = 0L;
            lastMeasuredHealth = Float.NaN;
            healthDelta = 0.0f;
            healthDeltaNanos = 0L;
            playerHealthDelta = 0.0f;
            playerHealthDeltaNanos = 0L;
            lastPlayerHealth = Float.NaN;
            animatedHealth = 0.0f;
            visibility = 0.0f;
        }
        if (live != null) {
            if (displayedTarget != live) {
                displayedTarget = live;
                float measured = displayHealth(live);
                animatedHealth = clampHealthRatio(measured / maxHealth(live));
                healthTrail = animatedHealth;
                lastMeasuredHealth = measured;
                healthDelta = 0.0f;
                healthDeltaNanos = 0L;
                visibility = 0.0f;
            }
            // An attack snapshot has one fixed deadline.  KillAura still keeps its
            // target live when it owns the same entity, so that path can refresh normally.
            lastTargetNanos = live == attackedTarget && killAuraTarget() != live ? lastAttackNanos : now;
        }
        if (displayedTarget == null) return null;

        boolean held = live == displayedTarget
                || now - lastTargetNanos <= (long) (linger.getValue().doubleValue() * 1_000_000_000.0);
        float wantedVisibility = held ? 1.0f : 0.0f;
        visibility = approach(visibility, wantedVisibility, dt * 8.0f);
        float measured = displayHealth(displayedTarget);
        float ratio = Math.max(0.0f, Math.min(1.0f, measured / maxHealth(displayedTarget)));
        animatedHealth = advanceHealthProgress(animatedHealth, ratio, dt, 10.0f);
        healthTrail = advanceHealthProgress(healthTrail, animatedHealth, dt, 4.5f);
        if (Float.isFinite(lastMeasuredHealth)) {
            float delta = measured - lastMeasuredHealth;
            if (Math.abs(delta) > 1.0e-3f) {
                healthDelta = delta;
                healthDeltaNanos = now;
            }
        }
        lastMeasuredHealth = measured;
        float playerMeasured = mc != null && mc.player != null ? mc.player.getHealth() : Float.NaN;
        if (Float.isFinite(lastPlayerHealth) && Float.isFinite(playerMeasured)) {
            float delta = playerMeasured - lastPlayerHealth;
            if (Math.abs(delta) > 1.0e-3f) {
                playerHealthDelta = delta;
                playerHealthDeltaNanos = now;
            }
        }
        lastPlayerHealth = playerMeasured;
        if (wantedVisibility == 0.0f && visibility <= 0.001f) {
            displayedTarget = null;
            lastMeasuredHealth = Float.NaN;
            return null;
        }
        return displayedTarget;
    }

    public float visibility() { return visibility; }
    public float healthProgress() { return animatedHealth; }
    /** The slower background fill leaves a visible tail during health changes. */
    public float healthTrailProgress() { return healthTrail; }

    private LivingEntity findLiveTarget() {
        if (mc == null || mc.player == null || mc.level == null) return null;
        if (mc.screen instanceof ChatScreen) return mc.player;
        LivingEntity auraTarget = killAuraTarget();
        if (auraTarget != null) return auraTarget;
        if (attackedTarget != null
                && System.nanoTime() - lastAttackNanos <= (long) (linger.getValue().doubleValue() * 1_000_000_000.0)
                && validAttackSnapshot(attackedTarget)) return attackedTarget;
        return null;
    }

    private boolean validTarget(LivingEntity living) {
        return living != mc.player && living.isAlive() && !living.isDeadOrDying() && displayHealth(living) > 0.0f;
    }

    private boolean validAttackSnapshot(LivingEntity living) {
        return living != mc.player && living.isAlive() && !living.isDeadOrDying();
    }

    private static boolean isDead(LivingEntity living) {
        return living == null || !living.isAlive() || living.isDeadOrDying();
    }

    private LivingEntity killAuraTarget() {
        if (KillAura.INSTANCE == null || !KillAura.INSTANCE.isEnabled()) return null;
        Entity candidate = KillAura.aimingTarget != null ? KillAura.aimingTarget : KillAura.target;
        return candidate instanceof LivingEntity living && validTarget(living) ? living : null;
    }

    private LivingEntity attackedTarget;
    private long lastAttackNanos;

    /** Captures both hand attacks and combat-module attacks before the game mode sends them. */
    @EventTarget
    public void onAttack(AttackEntityEvent event) {
        if (!(event.entity() instanceof LivingEntity living)
                || (mc != null && living == mc.player) || !living.isAlive()) return;
        attackedTarget = living;
        lastAttackNanos = System.nanoTime();
    }

    @EventTarget
    public void onEntityHurt(EntityHurtEvent event) {
        if (mc == null || mc.player == null || event.entity() == mc.player) return;
        if (event.damageSource() == null || event.damageSource().getEntity() != mc.player) return;
        if (event.entity().isAlive()) {
            attackedTarget = event.entity();
            lastAttackNanos = System.nanoTime();
        }
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        clearTargetState();
    }

    @EventTarget
    public void onDisconnect(DisconnectEvent event) {
        clearTargetState();
    }

    public float health(LivingEntity target) {
        if (target == null) return 0.0f;
        if (Sin30Client.instance != null && Sin30Client.instance.getPlayerHealthTracker() != null) {
            return Math.max(0.0f, Sin30Client.instance.getPlayerHealthTracker().health(target));
        }
        return Math.max(0.0f, target.getHealth());
    }

    public float displayHealth(LivingEntity target) {
        if (target == null) return 0.0f;
        return health(target) + (absorption.getValue() ? Math.max(0.0f, target.getAbsorptionAmount()) : 0.0f);
    }

    public float maxHealth(LivingEntity target) {
        return target == null ? 1.0f : Math.max(1.0f, target.getMaxHealth());
    }

    public float distance(LivingEntity target) {
        return mc == null || mc.player == null || target == null ? 0.0f : mc.player.distanceTo(target);
    }

    public String status(LivingEntity target) {
        if (target == null || mc == null || mc.player == null || mc.screen instanceof ChatScreen) return "Even";
        long now = System.nanoTime();
        boolean targetFresh = healthDeltaNanos != 0L && now - healthDeltaNanos <= HEALTH_DELTA_HOLD_NANOS;
        boolean playerFresh = playerHealthDeltaNanos != 0L && now - playerHealthDeltaNanos <= HEALTH_DELTA_HOLD_NANOS;
        if (!targetFresh && !playerFresh) return "Even";
        // Positive when the exchange is in our favour: damage dealt minus damage taken.
        float advantage = (playerFresh ? playerHealthDelta : 0.0f) - (targetFresh ? healthDelta : 0.0f);
        if (advantage > 0.05f) return "Winning";
        if (advantage < -0.05f) return "Losing";
        return "Even";
    }

    public boolean element(String name) { return elements.isSelected(name); }

    private static float approach(float current, float target, float amount) {
        float delta = target - current;
        if (Math.abs(delta) <= amount) return target;
        return current + Math.copySign(amount, delta);
    }

    public static float advanceHealthProgress(float current, float target, float deltaSeconds, float speed) {
        float safeCurrent = clampHealthRatio(current);
        float safeTarget = clampHealthRatio(target);
        float amount = Math.max(0.0f, deltaSeconds) * Math.max(0.0f, speed);
        return approach(safeCurrent, safeTarget, Math.min(1.0f, amount));
    }

    private static float clampHealthRatio(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    @Override
    protected void onDisable() {
        resetRuntimeState();
    }

    private void clearTargetState() {
        displayedTarget = null;
        attackedTarget = null;
        lastAttackNanos = 0L;
        lastTargetNanos = 0L;
        lastStateNanos = 0L;
        visibility = 0.0f;
        animatedHealth = 0.0f;
        healthTrail = 0.0f;
        healthDelta = 0.0f;
        healthDeltaNanos = 0L;
        playerHealthDelta = 0.0f;
        playerHealthDeltaNanos = 0L;
        lastMeasuredHealth = Float.NaN;
        lastPlayerHealth = Float.NaN;
        worldFollowTarget = null;
        worldFollowInitialized = false;
        worldFollowX = worldFollowY = 0.0f;
    }
}
