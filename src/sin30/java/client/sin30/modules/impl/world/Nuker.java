package client.sin30.modules.impl.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import client.sin30.event.EventTarget;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.Render2DEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.TickEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.render.Paint;
import client.sin30.render.Renderer;
import client.sin30.render.RoundedRectangle;
import client.sin30.utils.game.RotationUtil;
import client.sin30.utils.math.Vector2f;
import client.sin30.utils.render.ProjectionUtil;
import client.sin30.utils.render.RenderUtil;
import client.sin30.utils.rotation.Rotation;
import client.sin30.utils.rotation.RotationHandler;






public final class Nuker extends Module {
    public static Nuker INSTANCE;

    public final NumberSetting range = new NumberSetting("Range", 5.0, 1.0, 6.0, 0.1);
    public final NumberSetting switchDelay = new NumberSetting("Switch Delay", 0, 0, 10, 1);
    public final BooleanSetting throughWalls = new BooleanSetting("Through Walls", false);
    public final BooleanSetting breakAdjacentFirst = new BooleanSetting(
            "Break Adjacent First", false, () -> this.throughWalls.getValue());
    public final BooleanSetting rotate = new BooleanSetting("Rotate", true);
    public final BooleanSetting render = new BooleanSetting("Render", true);

    public Rotation targetRotation;
    
    private BlockPos currentTarget;
    
    private BlockPos activeTarget;
    private BlockPos breakingTarget;
    private Direction breakingDirection = Direction.DOWN;
    private float breakingProgress;
    private boolean breakStarted;
    private BlockPos completedTarget;
    private BlockPos adjacentTarget;
    private BlockPos preparedBed;
    private int completionWaitTicks;
    private BlockHitResult targetHit;
    private int delayTicks;
    
    private int vanillaBreakDelayTicks;
    
    private final List<BlockPos> manualBeds = new ArrayList<>();
    private final Map<BlockPos, Float> manualVisibility = new HashMap<>();
    private BlockPos manualSelectedBed;
    
    private BlockPos manualLockedBed;
    private BlockPos manualPressBed;
    private int manualPressTicks;
    private boolean manualPressActive;
    private boolean manualHoldMode;
    private int manualScanTicks;
    private boolean lastManualMode;
    
    private final LinkedHashSet<Block> targetBlocks = new LinkedHashSet<>();

    public Nuker() {
        super("Nuker", Category.WORLD);
        INSTANCE = this;
        BuiltInRegistries.BLOCK.stream()
                .filter(block -> block instanceof BedBlock)
                .forEach(this.targetBlocks::add);
    }

    @EventTarget public void onWorldChange(client.sin30.event.impl.WorldChangeEvent event) { this.clearTarget(); }
    @EventTarget public void onDisconnect(client.sin30.event.impl.DisconnectEvent event) { this.clearTarget(); }

    @Override
    protected void onEnable() {
        this.clearTarget();
    }

    @Override
    protected void onDisable() {
        this.stopBreaking();
        this.clearTarget();
    }

    
    @EventTarget
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            this.clearTarget();
            return;
        }
        if (mc.screen != null) { this.resetAutomaticBreakState(); return; }
        if (this.delayTicks > 0) {
            this.delayTicks--;
        }
        if (this.completionWaitTicks > 0) {
            this.completionWaitTicks--;
        }

        BlockPos previousBed = this.currentTarget;
        if (!this.isValidTarget(this.currentTarget)) {
            this.currentTarget = this.findNearestBed();
        }
        if (previousBed != null && !previousBed.equals(this.currentTarget)) {
            this.stopBreaking();
            this.activeTarget = null;
            this.adjacentTarget = null;
            this.preparedBed = null;
            this.delayTicks = this.switchDelay.getValue().intValue();
        }
        if (!this.throughWalls.getValue() || !this.breakAdjacentFirst.getValue()) {
            this.adjacentTarget = null;
            this.preparedBed = null;
        }

        BlockPos nextTarget = this.resolveBreakTarget(this.currentTarget);
        BlockPos previousActive = this.activeTarget;
        this.activeTarget = nextTarget;
        if (this.completedTarget != null && !this.completedTarget.equals(this.activeTarget)) {
            this.completedTarget = null;
            this.completionWaitTicks = 0;
        }
        this.targetHit = this.activeTarget == null ? null : this.createTargetHit(this.activeTarget);
        if (previousActive != null && !previousActive.equals(this.activeTarget)) {
            this.stopBreaking();
            this.delayTicks = this.switchDelay.getValue().intValue();
        }
        if (this.currentTarget == null || this.activeTarget == null || this.targetHit == null) {
            this.targetRotation = null;
            this.stopBreaking();
            return;
        }

        this.targetRotation = this.rotate.getValue()
                ? RotationUtil.exactRotation(mc.player.getEyePosition(), this.targetHit.getLocation())
                : null;
    }

    





    @EventTarget(value = 4)
    public void onMotion(MotionEvent event) {
        if (!event.isPost() || this.delayTicks > 0
                || mc.player == null || mc.level == null || mc.gameMode == null || mc.screen != null) {
            return;
        }
        if (!this.isValidTarget(this.currentTarget) || !this.isBreakableTarget(this.activeTarget)) {
            this.stopBreaking();
            return;
        }
        if (this.completionWaitTicks > 0 && this.activeTarget.equals(this.completedTarget)) {
            return;
        }

        BlockHitResult hit = this.createTargetHit(this.activeTarget);
        if (hit == null) {
            this.stopBreaking();
            return;
        }
        
        
        
        
        if (this.rotate.getValue() && !this.isPreviousServerRotationReady()) {
            return;
        }
        if (this.breakingTarget == null || !this.breakingTarget.equals(this.activeTarget)) {
            this.stopBreaking();
            this.breakingTarget = this.activeTarget.immutable();
            this.breakingDirection = hit.getDirection();
            this.breakingProgress = 0.0f;
        }

        if (AutoTools.INSTANCE != null && AutoTools.INSTANCE.isEnabled()) {
            AutoTools.INSTANCE.equipBestTool(this.activeTarget);
        }

        if (this.vanillaBreakDelayTicks > 0) {
            
            
            
            mc.gameMode.continueDestroyBlock(this.breakingTarget, this.breakingDirection);
            this.vanillaBreakDelayTicks--;
            return;
        }

        BlockState state = mc.level.getBlockState(this.breakingTarget);
        if (!this.breakStarted) {
            this.breakStarted = mc.gameMode.startDestroyBlock(
                    this.breakingTarget, this.breakingDirection);
            if (!this.breakStarted) return;
        } else {
            mc.gameMode.continueDestroyBlock(this.breakingTarget, this.breakingDirection);
        }

        this.breakingProgress += state.getDestroyProgress(mc.player, mc.level, this.breakingTarget);
        int crackStage = Math.min(9, Math.max(0, (int)(this.breakingProgress * 10.0f)));
        mc.level.destroyBlockProgress(mc.player.getId(), this.breakingTarget, crackStage);
        mc.player.swing(InteractionHand.MAIN_HAND);

        
        
        
        
        if (mc.level.getBlockState(this.breakingTarget).getBlock() != state.getBlock()) {
            boolean finishedAdjacent = this.adjacentTarget != null
                    && this.breakingTarget.equals(this.adjacentTarget);
            mc.level.destroyBlockProgress(mc.player.getId(), this.breakingTarget, -1);
            this.completedTarget = this.breakingTarget.immutable();
            this.completionWaitTicks = 5;
            
            
            this.vanillaBreakDelayTicks = 5;
            this.breakStarted = false;
            this.breakingProgress = 0.0f;
            this.breakingTarget = null;
            if (finishedAdjacent) {
                this.preparedBed = this.currentTarget == null ? null : this.currentTarget.immutable();
                this.adjacentTarget = null;
            }
        }
    }

    private boolean isPreviousServerRotationReady() {
        if (this.targetRotation == null) return true;
        Rotation previous = RotationHandler.prevSentRotation;
        if (previous == null) return false;
        float yawDelta = Math.abs(Mth.wrapDegrees(
                previous.getYaw() - this.targetRotation.getYaw()));
        float pitchDelta = Math.abs(Mth.wrapDegrees(
                previous.getPitch() - this.targetRotation.getPitch()));
        return yawDelta <= 4.0f && pitchDelta <= 4.0f;
    }

    @EventTarget
    public void onRender(RenderEvent event) {
        if (!this.render.getValue() || this.activeTarget == null || mc.gameRenderer == null) {
            return;
        }
        PoseStack poseStack = event.poseStack();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        AABB box = new AABB(this.activeTarget).inflate(0.002);
        Color color = new Color(255, 75, 92);
        RenderSystem.setShaderColor(color.getRed() / 255.0f, color.getGreen() / 255.0f, color.getBlue() / 255.0f, 0.18f);
        RenderUtil.drawSolidBox(box, poseStack);
        RenderSystem.setShaderColor(color.getRed() / 255.0f, color.getGreen() / 255.0f, color.getBlue() / 255.0f, 0.9f);
        RenderUtil.drawOutlineBox(box, poseStack);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        poseStack.popPose();
    }

    public record Status(ItemStack block, String name, String time, float progress) { }
    public Status statusCard() {
        if (!isEnabled() || !render.getValue() || activeTarget == null || mc.player == null || mc.level == null) return null;
        BlockState state = mc.level.getBlockState(activeTarget);
        float seconds = estimateRemainingSeconds();
        return new Status(state.getBlock().asItem().getDefaultInstance().copy(), state.getBlock().getName().getString(),
                seconds >= 99.9f ? "--" : String.format(java.util.Locale.ROOT, "%.1fs", seconds),
                Math.min(.99f, Mth.clamp(breakingProgress, 0, 1)));
    }

    private float estimateRemainingSeconds() {
        if (this.activeTarget == null || mc.player == null || mc.level == null) return 0.0f;
        BlockState activeState = mc.level.getBlockState(this.activeTarget);
        float activeDelta = activeState.getDestroyProgress(mc.player, mc.level, this.activeTarget);
        if (activeDelta <= 0.0f) return 99.9f;
        float ticks = Math.max(0.0f, 1.0f - this.breakingProgress) / activeDelta;
        if (this.currentTarget != null && !this.activeTarget.equals(this.currentTarget)) {
            BlockState bedState = mc.level.getBlockState(this.currentTarget);
            float bedDelta = bedState.getDestroyProgress(mc.player, mc.level, this.currentTarget);
            if (bedDelta > 0.0f) ticks += 1.0f / bedDelta;
        }
        return Math.min(99.9f, ticks / 20.0f);
    }

    
    public boolean handleBedNukerClick() {
        return false;
    }

    



    public boolean handleBedNukerHold(boolean attacking) {
        return false;
    }

    private void clearManualPress() {
        this.manualPressBed = null;
        this.manualPressTicks = 0;
        this.manualPressActive = false;
        this.manualHoldMode = false;
    }

    private void updateManualTargets() {
        if (++this.manualScanTicks < 4 && !this.manualBeds.isEmpty()) {
            this.manualBeds.removeIf(pos -> !this.isManualBed(pos));
            if (!this.isManualBed(this.manualSelectedBed)) this.manualSelectedBed = null;
            return;
        }
        this.manualScanTicks = 0;
        this.manualBeds.clear();
        int radius = (int)Math.ceil(this.range.getValue().doubleValue());
        BlockPos center = mc.player.blockPosition();
        BlockPos.betweenClosedStream(center.offset(-radius, -radius, -radius),
                        center.offset(radius, radius, radius))
                .map(BlockPos::immutable)
                .filter(this::isManualBed)
                .filter(pos -> mc.level.getBlockState(pos).getValue(BedBlock.PART) == BedPart.HEAD)
                .sorted(Comparator.comparingDouble(pos ->
                        mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))))
                .limit(32)
                .forEach(this.manualBeds::add);
        HashSet<BlockPos> live = new HashSet<>(this.manualBeds);
        this.manualVisibility.keySet().removeIf(pos -> !live.contains(pos));
        if (!this.isManualBed(this.manualSelectedBed)) this.manualSelectedBed = null;
    }

    private boolean isManualBed(BlockPos pos) {
        if (pos == null || mc.player == null || mc.level == null) return false;
        BlockState state = mc.level.getBlockState(pos);
        if (!(state.getBlock() instanceof BedBlock)
                || !this.isConfiguredTarget(state)
                || state.getDestroySpeed(mc.level, pos) < 0.0f) return false;
        double max = this.range.getValue().doubleValue();
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= max * max;
    }

    private void renderManualBedIndicators(Render2DEvent event) {
        if (!this.render.getValue() || mc.player == null || mc.level == null) return;
        List<ManualIndicator> indicators = new ArrayList<>();
        float reticleX = mc.getWindow().getGuiScaledWidth() * 0.5f;
        float reticleY = mc.getWindow().getGuiScaledHeight() * 0.5f;
        ManualIndicator selected = null;
        float bestReticleDistance = Float.MAX_VALUE;
        for (BlockPos bed : this.manualBeds) {
            ManualIndicator indicator = this.projectManualIndicator(bed, event.partialTick());
            if (indicator == null) continue;
            indicators.add(indicator);
            float dx = indicator.centerX - reticleX;
            float dy = indicator.centerY - reticleY;
            float reticleDistance = (float)Math.sqrt(dx * dx + dy * dy);
            if (reticleDistance <= indicator.baseSize * 0.5f
                    && reticleDistance < bestReticleDistance) {
                selected = indicator;
                bestReticleDistance = reticleDistance;
            }
        }
        this.manualSelectedBed = selected == null ? null : selected.pos;
        for (ManualIndicator indicator : indicators) {
            boolean hovered = this.manualSelectedBed != null
                    && this.manualSelectedBed.equals(indicator.pos);
            boolean active = this.manualLockedBed != null
                    && this.manualLockedBed.equals(indicator.pos);
            float visibility = this.manualVisibility.getOrDefault(indicator.pos, 0.0f);
            boolean emphasized = hovered || active;
            visibility = Mth.lerp(0.28f, visibility, emphasized ? 1.0f : 0.0f);
            if (Math.abs(visibility - (emphasized ? 1.0f : 0.0f)) < 0.01f) {
                visibility = emphasized ? 1.0f : 0.0f;
            }
            this.manualVisibility.put(indicator.pos, visibility);
            this.drawManualIndicator(event, indicator, hovered, active, visibility);
        }
    }

    private ManualIndicator projectManualIndicator(BlockPos pos, float partialTick) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        int projected = 0;
        double[] horizontal = {0.2, 0.8};
        double[] vertical = {0.4, 1.2};
        for (double x : horizontal) {
            for (double y : vertical) {
                for (double z : horizontal) {
                    Vector2f point = ProjectionUtil.project(pos.getX() + x,
                            pos.getY() + y, pos.getZ() + z, partialTick);
                    if (point == null || point.x == Float.MAX_VALUE) continue;
                    minX = Math.min(minX, point.x);
                    minY = Math.min(minY, point.y);
                    maxX = Math.max(maxX, point.x);
                    maxY = Math.max(maxY, point.y);
                    projected++;
                }
            }
        }
        if (projected == 0) return null;
        float size = Math.max(8.0f, Math.min(maxX - minX, maxY - minY));
        
        
        return new ManualIndicator(pos, (minX + maxX) * 0.5f,
                (minY + maxY) * 0.5f, size);
    }

    private void drawManualIndicator(Render2DEvent event, ManualIndicator indicator,
                                     boolean hovered, boolean active, float visibility) {
        float size = indicator.baseSize + 20.0f * visibility;
        float left = indicator.centerX - size * 0.5f;
        float top = indicator.centerY - size * 0.5f;
        float progress = active && indicator.pos.equals(this.currentTarget)
                ? Mth.clamp(this.breakingProgress, 0.0f, 1.0f) : 0.0f;
        event.poseStack().pushPose();
        event.poseStack().translate(0.0f, 0.0f, 200.0f);
        Renderer.render(event.guiGraphics(), drawContext -> {
            try (Paint paint = new Paint()) {
                paint.setAntialias(true);
                paint.setColor(0x8C0A0A0A);
                paint.setStrokeCap(Paint.StrokeCap.FILL);
                drawContext.drawArc(left, top, left + size, top + size,
                        -90.0f, 360.0f, false, paint);
                paint.setStrokeCap(Paint.StrokeCap.STROKE);
                paint.setStrokeWidth(Math.max(1.5f, size * 0.10f));
                paint.setColor(active ? 0xFF21D85B : (hovered ? 0xFF0AAF0A : 0xAA0A0A0A));
                drawContext.drawArc(left, top, left + size, top + size,
                        -90.0f, 360.0f, false, paint);
                if (active && progress > 0.0f && progress < 1.0f) {
                    paint.setStrokeWidth(Math.max(1.8f, size * 0.12f));
                    paint.setColor(0xFF2DDF52);
                    drawContext.drawArc(left, top, left + size, top + size,
                            -90.0f, -360.0f * progress, false, paint);
                }
            }
        });
        event.poseStack().popPose();
    }

    private record ManualIndicator(BlockPos pos, float centerX, float centerY, float baseSize) { }

    private BlockPos findNearestBed() {
        int radius = (int)Math.ceil(this.range.getValue().doubleValue());
        BlockPos center = mc.player.blockPosition();
        return BlockPos.betweenClosedStream(
                        center.offset(-radius, -radius, -radius),
                        center.offset(radius, radius, radius))
                .map(BlockPos::immutable)
                .filter(this::isValidTarget)
                .filter(pos -> this.throughWalls.getValue() || this.resolveBreakTarget(pos) != null)
                .min(Comparator.comparingDouble(pos ->
                        mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))))
                .orElse(null);
    }

    private boolean isValidTarget(BlockPos pos) {
        if (pos == null || mc.player == null || mc.level == null) {
            return false;
        }
        BlockState state = mc.level.getBlockState(pos);
        if (!this.isConfiguredTarget(state) || state.getDestroySpeed(mc.level, pos) < 0.0f) {
            return false;
        }
        double max = this.range.getValue().doubleValue();
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= max * max;
    }

    




    private BlockPos resolveBreakTarget(BlockPos bedPos) {
        if (!this.isValidTarget(bedPos)) return null;
        if (this.throughWalls.getValue()) {
            
            
            if (!(mc.level.getBlockState(bedPos).getBlock() instanceof BedBlock)) return bedPos;
            if (!this.breakAdjacentFirst.getValue()) return bedPos;
            if (bedPos.equals(this.preparedBed)) return bedPos;
            if (!this.isFullyCovered(bedPos)) {
                this.adjacentTarget = null;
                this.preparedBed = bedPos.immutable();
                return bedPos;
            }
            if (this.adjacentTarget == null
                    || !this.requiredCoverPositions(bedPos).contains(this.adjacentTarget)
                    || !this.isCoverBlock(this.adjacentTarget)) {
                this.adjacentTarget = this.findAdjacentCover(bedPos);
            }
            if (this.adjacentTarget == null) {
                this.preparedBed = bedPos.immutable();
                return bedPos;
            }
            return this.adjacentTarget;
        }

        BlockHitResult hit = mc.level.clip(new ClipContext(
                mc.player.getEyePosition(), Vec3.atCenterOf(bedPos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos hitPos = hit.getBlockPos().immutable();
        return this.isBreakableTarget(hitPos) ? hitPos : null;
    }

    private boolean isBreakableTarget(BlockPos pos) {
        if (pos == null || mc.player == null || mc.level == null) return false;
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(mc.level, pos) < 0.0f) return false;
        double max = this.range.getValue().doubleValue();
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= max * max;
    }

    private BlockPos findAdjacentCover(BlockPos bedPos) {
        return this.requiredCoverPositions(bedPos).stream()
                .filter(this::isCoverBlock)
                .min(Comparator.comparingDouble(pos ->
                        mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))))
                .map(BlockPos::immutable)
                .orElse(null);
    }

    private boolean isFullyCovered(BlockPos bedPos) {
        List<BlockPos> covers = this.requiredCoverPositions(bedPos);
        return !covers.isEmpty() && covers.stream().allMatch(this::isSolidCoverBlock);
    }

    
    private List<BlockPos> requiredCoverPositions(BlockPos bedPos) {
        if (bedPos == null || mc.level == null) return List.of();
        BlockState state = mc.level.getBlockState(bedPos);
        if (!(state.getBlock() instanceof BedBlock)) return List.of();
        Direction facing = state.getValue(BedBlock.FACING);
        BlockPos head;
        BlockPos foot;
        if (state.getValue(BedBlock.PART) == BedPart.HEAD) {
            head = bedPos;
            foot = bedPos.relative(facing.getOpposite());
        } else {
            foot = bedPos;
            head = bedPos.relative(facing);
        }
        Direction left = facing.getCounterClockWise();
        Direction right = facing.getClockWise();
        LinkedHashSet<BlockPos> positions = new LinkedHashSet<>();
        positions.add(head.relative(facing));
        positions.add(foot.relative(facing.getOpposite()));
        positions.add(head.above());
        positions.add(foot.above());
        positions.add(head.relative(left));
        positions.add(foot.relative(left));
        positions.add(head.relative(right));
        positions.add(foot.relative(right));
        return new ArrayList<>(positions);
    }

    private boolean isCoverBlock(BlockPos pos) {
        return this.isSolidCoverBlock(pos) && this.isBreakableTarget(pos);
    }

    private boolean isSolidCoverBlock(BlockPos pos) {
        if (pos == null || mc.level == null) return false;
        BlockState state = mc.level.getBlockState(pos);
        return !state.isAir() && !state.is(BlockTags.BEDS)
                && state.getDestroySpeed(mc.level, pos) >= 0.0f;
    }

    private BlockHitResult createTargetHit(BlockPos pos) {
        if (!this.isBreakableTarget(pos)) {
            return null;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        if (this.throughWalls.getValue()) {
            return this.createGhostHit(pos, eye, center);
        }
        BlockHitResult visible = mc.level.clip(new ClipContext(
                eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return visible.getType() == HitResult.Type.BLOCK && visible.getBlockPos().equals(pos)
                ? visible
                : null;
    }

    




    private BlockHitResult createGhostHit(BlockPos pos, Vec3 eye, Vec3 center) {
        BlockState state = mc.level.getBlockState(pos);
        AABB targetBox;
        try {
            net.minecraft.world.phys.shapes.VoxelShape shape = state.getShape(mc.level, pos);
            targetBox = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        } catch (RuntimeException ignored) {
            targetBox = new AABB(pos);
        }
        Vec3 delta = center.subtract(eye);
        if (delta.lengthSqr() < 1.0E-8) {
            return new BlockHitResult(center, Direction.UP, pos, true);
        }
        double rayLength = Math.max(this.range.getValue().doubleValue() + 1.0, delta.length() + 0.5);
        Vec3 end = eye.add(delta.normalize().scale(rayLength));
        Optional<Vec3> intersection = targetBox.clip(eye, end);
        Vec3 hit = intersection.orElse(center);
        Direction face = this.resolveHitFace(targetBox, hit, eye, center);
        return new BlockHitResult(hit, face, pos, targetBox.contains(eye));
    }

    private Direction resolveHitFace(AABB box, Vec3 hit, Vec3 eye, Vec3 center) {
        double epsilon = 1.0E-4;
        if (Math.abs(hit.x - box.minX) < epsilon) return Direction.WEST;
        if (Math.abs(hit.x - box.maxX) < epsilon) return Direction.EAST;
        if (Math.abs(hit.y - box.minY) < epsilon) return Direction.DOWN;
        if (Math.abs(hit.y - box.maxY) < epsilon) return Direction.UP;
        if (Math.abs(hit.z - box.minZ) < epsilon) return Direction.NORTH;
        if (Math.abs(hit.z - box.maxZ) < epsilon) return Direction.SOUTH;
        return Direction.getNearest(eye.x - center.x, eye.y - center.y, eye.z - center.z);
    }

    private void stopBreaking() {
        if (this.breakingTarget != null && mc.player != null && mc.level != null) {
            if (this.breakStarted && mc.gameMode != null) {
                mc.gameMode.stopDestroyBlock();
            }
            mc.level.destroyBlockProgress(mc.player.getId(), this.breakingTarget, -1);
        }
        this.breakingTarget = null;
        this.breakingProgress = 0.0f;
        this.breakStarted = false;
    }

    private void resetAutomaticBreakState() {
        this.stopBreaking();
        this.currentTarget = null;
        this.activeTarget = null;
        this.completedTarget = null;
        this.adjacentTarget = null;
        this.preparedBed = null;
        this.completionWaitTicks = 0;
        this.targetHit = null;
        this.targetRotation = null;
        this.delayTicks = 0;
        this.vanillaBreakDelayTicks = 0;
    }

    private void clearTarget() {
        this.currentTarget = null;
        this.activeTarget = null;
        this.breakingTarget = null;
        this.breakingDirection = Direction.DOWN;
        this.breakingProgress = 0.0f;
        this.breakStarted = false;
        this.completedTarget = null;
        this.adjacentTarget = null;
        this.preparedBed = null;
        this.completionWaitTicks = 0;
        this.targetHit = null;
        this.targetRotation = null;
        this.delayTicks = 0;
        this.vanillaBreakDelayTicks = 0;
        this.manualBeds.clear();
        this.manualVisibility.clear();
        this.manualSelectedBed = null;
        this.manualLockedBed = null;
        this.clearManualPress();
        this.manualScanTicks = 0;
    }

    
    public TargetChangeResult changeTargetBlock(String rawId, boolean add) {
        if (rawId == null || rawId.isBlank()) {
            return new TargetChangeResult(false, "方块 ID 不能为空");
        }
        String normalized = rawId.trim().toLowerCase(java.util.Locale.ROOT);
        if (!normalized.contains(":")) normalized = "minecraft:" + normalized;
        ResourceLocation id = ResourceLocation.tryParse(normalized);
        if (id == null) {
            return new TargetChangeResult(false, "无效的方块 ID: " + rawId);
        }
        Optional<Block> resolved = BuiltInRegistries.BLOCK.getOptional(id);
        if (resolved.isEmpty() || resolved.get() == Blocks.AIR) {
            return new TargetChangeResult(false, "找不到方块: " + id);
        }
        Block block = resolved.get();
        boolean changed;
        if (add) {
            changed = this.targetBlocks.add(block);
        } else {
            changed = this.targetBlocks.remove(block);
        }
        if (changed) {
            this.stopBreaking();
            this.clearTarget();
        }
        String action = add ? (changed ? "added" : "already exists")
                : (changed ? "deleted" : "not in list");
        return new TargetChangeResult(true, id + " (" + action + ")");
    }

    public List<String> getTargetBlockIds() {
        return this.targetBlocks.stream()
                .map(BuiltInRegistries.BLOCK::getKey)
                .filter(java.util.Objects::nonNull)
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    private boolean isConfiguredTarget(BlockState state) {
        return this.targetBlocks.contains(state.getBlock());
    }

    public record TargetChangeResult(boolean success, String message) { }
}
