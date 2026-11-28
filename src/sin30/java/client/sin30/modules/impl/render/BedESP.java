package client.sin30.modules.impl.render;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.render.BlockGlowCapture;
import client.sin30.render.GlowBloomShader;
import client.sin30.render.esp.GlowAabbRenderer;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ColorSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.BlockUtil;
import client.sin30.utils.game.ChunkUtil;
import client.sin30.modules.impl.world.GrimDisabler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * BedESP: the sin30 bed scanner, rendered with sin30 world-box
 * glow primitives. Beds are stored as the head block so the paired foot is
 * never rendered twice. The public snapshots are intentionally immutable to
 * let the AABB glow renderer consume them without duplicating world scanning.
 */
public final class BedESP extends Module {
    public record BedTarget(BlockPos head, BlockPos foot, AABB bounds, boolean own) { }
    public record DefenseTarget(BlockPos position, AABB bounds, int color) { }

    public final BooleanSetting ownBed = new BooleanSetting("Own bed", true);
    public final BooleanSetting enemyBeds = new BooleanSetting("Enemy beds", true);
    public final ColorSetting ownColor = new ColorSetting("Own color", 0xFF6A8AFF);
    public final ColorSetting enemyColor = new ColorSetting("Enemy color", 0xFFFF5A52);
    public final BooleanSetting defense = new BooleanSetting("Defense", false);
    public final NumberSetting defenseRadius = new NumberSetting("Defense radius", 3.0, 1.0, 6.0, 1.0,
            () -> defense.getValue());
    public final NumberSetting defenseOpacity = new NumberSetting("Defense opacity", 70.0, 10.0, 100.0, 5.0,
            () -> defense.getValue());
    public final BooleanSetting defenseTags = new BooleanSetting("Defense tags", false,
            () -> defense.getValue());
    public final NumberSetting refresh = new NumberSetting("Refresh", 500.0, 100.0, 2000.0, 50.0);
    public final NumberSetting glowRadius = new NumberSetting("Glow Radius", 14.0, 1.0, 30.0, 1.0);
    public final NumberSetting glowCompression = new NumberSetting("Glow Compression", 2.0, 1.0, 10.0, 0.1);
    public final NumberSetting glowIntensity = new NumberSetting("Glow Intensity", 2.0, 0.1, 2.0, 0.05);

    private final List<BedTarget> beds = new CopyOnWriteArrayList<>();
    private final List<DefenseTarget> defenses = new CopyOnWriteArrayList<>();
    private final BlockGlowCapture glowCapture = new BlockGlowCapture();
    private final GlowBloomShader bloomShader = new GlowBloomShader();
    private final GlowAabbRenderer sin30GlowRenderer = new GlowAabbRenderer();
    private long nextScan;

    public BedESP() {
        super("BedESP", Category.RENDER);
        ownColor.setVisibility(ownBed::getValue);
        enemyColor.setVisibility(enemyBeds::getValue);
    }

    public List<BedTarget> getBeds() { return List.copyOf(beds); }
    public List<DefenseTarget> getDefenses() { return List.copyOf(defenses); }

    /** The merged two-block volume used by both the box and glow renderers. */
    public static AABB bedBounds(BlockPos head, BlockPos foot) {
        if (head == null || foot == null) return null;
        return new AABB(Math.min(head.getX(), foot.getX()) - 0.003,
                Math.min(head.getY(), foot.getY()) - 0.003,
                Math.min(head.getZ(), foot.getZ()) - 0.003,
                Math.max(head.getX(), foot.getX()) + 1.003,
                Math.max(head.getY(), foot.getY()) + 0.565,
                Math.max(head.getZ(), foot.getZ()) + 1.003);
    }

    /** Returns the paired half for a bed block at {@code pos}. */
    public static BlockPos pairedBed(BlockPos pos, BlockState state) {
        if (pos == null || state == null || !(state.getBlock() instanceof BedBlock)) return null;
        var facing = state.getValue(BedBlock.FACING);
        return state.getValue(BedBlock.PART) == BedPart.HEAD
                ? pos.relative(facing.getOpposite()) : pos.relative(facing);
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        clearSnapshots();
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPost() || mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now < nextScan) return;
        nextScan = now + refresh.getValue().longValue();
        scanWorld();
    }

    private void scanWorld() {
        if (mc.level == null || mc.player == null) {
            clearSnapshots();
            return;
        }
        Set<BlockPos> heads = new HashSet<>();
        ChunkUtil.getLoadedChunks().forEach(chunk -> {
            var sections = chunk.getSections();
            for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                var section = sections[sectionIndex];
                if (section == null || !section.maybeHas(state -> state.getBlock() instanceof BedBlock)) continue;
                int baseY = mc.level.getMinBuildHeight() + sectionIndex * 16;
                int baseX = chunk.getPos().getMinBlockX();
                int baseZ = chunk.getPos().getMinBlockZ();
                for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (!(state.getBlock() instanceof BedBlock)
                            || state.getValue(BedBlock.PART) != BedPart.HEAD) continue;
                    heads.add(new BlockPos(baseX + x, baseY + y, baseZ + z).immutable());
                }
            }
        });
        List<BedTarget> nextBeds = new ArrayList<>();
        List<DefenseTarget> nextDefenses = new ArrayList<>();
        for (BlockPos head : heads) {
            BlockState state = mc.level.getBlockState(head);
            BlockPos foot = pairedBed(head, state);
            if (foot == null || !(mc.level.getBlockState(foot).getBlock() instanceof BedBlock)) continue;
            AABB bounds = bedBounds(head, foot);
            if (bounds == null) continue;
            boolean own = isOwnBed(head, foot);
            if ((own && !ownBed.getValue()) || (!own && !enemyBeds.getValue())) continue;
            nextBeds.add(new BedTarget(head, foot, bounds, own));
            if (defense.getValue()) collectDefense(head, foot, nextDefenses);
        }
        beds.clear(); beds.addAll(nextBeds);
        defenses.clear(); defenses.addAll(nextDefenses);
    }

    private boolean isOwnBed(BlockPos head, BlockPos foot) {
        if (mc.player == null) return false;
        BlockPos respawn = reflectedRespawnPosition();
        return respawn != null && (respawn.equals(head) || respawn.equals(foot));
    }

    /** Forge 1.20.1's client player does not expose the server respawn field;
     * use it when a compatible mapping supplies the accessor without making
     * the active payload depend on a later-version method. */
    private BlockPos reflectedRespawnPosition() {
        try {
            var method = mc.player.getClass().getMethod("getRespawnPosition");
            Object value = method.invoke(mc.player);
            return value instanceof BlockPos position ? position : null;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private void collectDefense(BlockPos head, BlockPos foot, List<DefenseTarget> output) {
        int radius = defenseRadius.getValue().intValue();
        int minX = Math.min(head.getX(), foot.getX()) - radius;
        int maxX = Math.max(head.getX(), foot.getX()) + radius;
        int minZ = Math.min(head.getZ(), foot.getZ()) - radius;
        int maxZ = Math.max(head.getZ(), foot.getZ()) + radius;
        int minY = Math.min(head.getY(), foot.getY());
        int maxY = minY + radius;
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (pos.equals(head) || pos.equals(foot)) continue;
            BlockState state = mc.level.getBlockState(pos);
            if (!BlockUtil.isSolid(state) || state.getBlock() instanceof BedBlock) continue;
            output.add(new DefenseTarget(pos.immutable(), BlockUtil.getBoundingBox(pos).inflate(0.003), defenseColor(state)));
        }
    }

    private int defenseColor(BlockState state) {
        if (state.is(Blocks.OBSIDIAN)) return 0xFF252535;
        if (state.is(Blocks.GLASS)) return 0xFF79D9FF;
        return 0xFFC5C5C5;
    }

    @EventTarget
    public void onRender(RenderEvent event) {
        List<BlockPos> restricted = GrimDisabler.restrictedBlocks();
        boolean showRestricted = !restricted.isEmpty();
        if (mc.level == null || mc.gameRenderer == null || (beds.isEmpty() && !showRestricted)) return;
        List<GlowAabbRenderer.Box> sin30Boxes = new ArrayList<>(restricted.size());
        for (BlockPos pos : restricted) sin30Boxes.add(new GlowAabbRenderer.Box(blockWarningBounds(pos), 0xFFFF0000));
        if (!sin30Boxes.isEmpty()) {
            float compression = glowCompression.getValue().floatValue();
            float shaderRadius = glowRadius.getValue().floatValue() / (0.75f + compression * 0.25f);
            sin30GlowRenderer.render(event, sin30Boxes, true, false, shaderRadius,
                    glowIntensity.getValue().floatValue() * 50.0f);
        }
        if (beds.isEmpty()) return;
        PoseStack poses = event.poseStack();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        try {
            List<AABB> ownBeds = new ArrayList<>();
            List<AABB> enemyBeds = new ArrayList<>();
            for (BedTarget bed : beds) (bed.own() ? ownBeds : enemyBeds).add(bed.bounds());
            Map<Integer, List<AABB>> defenseGroups = new LinkedHashMap<>();
            if (defense.getValue()) for (DefenseTarget block : defenses) {
                defenseGroups.computeIfAbsent(block.color(), ignored -> new ArrayList<>()).add(block.bounds());
            }

            boolean captured = false;
            captured |= renderGlowGroup(poses, ownBeds, ownColor.getValue(), !captured);
            captured |= renderGlowGroup(poses, enemyBeds, enemyColor.getValue(), !captured);
            for (Map.Entry<Integer, List<AABB>> group : defenseGroups.entrySet()) {
                captured |= renderGlowGroup(poses, group.getValue(), group.getKey(), !captured);
            }
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            poses.popPose();
        }
    }

    private boolean renderGlowGroup(PoseStack poses, List<AABB> boxes, int color, boolean clearTarget) {
        if (boxes.isEmpty()) return false;
        int rendered = glowCapture.capture(poses, boxes, new Color(color, true), clearTarget, false);
        if (rendered == 0 || !glowCapture.isReady()) return rendered > 0;
        bloomShader.render(glowCapture.getTextureId(), glowCapture.getWidth(), glowCapture.getHeight(),
                glowRadius.getValue().floatValue(), glowCompression.getValue().floatValue(),
                glowIntensity.getValue().floatValue());
        return true;
    }

    private static AABB blockWarningBounds(BlockPos pos) {
        return new AABB(pos.getX() - 0.003, pos.getY() - 0.003, pos.getZ() - 0.003,
                pos.getX() + 1.003, pos.getY() + 1.003, pos.getZ() + 1.003);
    }

    private void clearSnapshots() {
        beds.clear(); defenses.clear(); nextScan = 0L;
    }

    @Override protected void onDisable() {
        clearSnapshots();
        glowCapture.close();
        bloomShader.close();
        sin30GlowRenderer.close();
    }
}
