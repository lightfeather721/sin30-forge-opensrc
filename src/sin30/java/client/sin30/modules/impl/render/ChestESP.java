package client.sin30.modules.impl.render;

import client.sin30.event.EventTarget;
import client.sin30.event.impl.MotionEvent;
import client.sin30.event.impl.PacketEvent;
import client.sin30.event.impl.RenderEvent;
import client.sin30.event.impl.WorldChangeEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.render.BlockGlowCapture;
import client.sin30.render.GlowBloomShader;
import client.sin30.settings.impl.BooleanSetting;
import client.sin30.settings.impl.ModeSetting;
import client.sin30.settings.impl.NumberSetting;
import client.sin30.utils.game.BlockUtil;
import client.sin30.utils.game.ChunkUtil;
import client.sin30.utils.render.RenderUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/** ChestESP behavior rendered through the sin30 world-box renderer. */
public final class ChestESP extends Module {
    public final ModeSetting mode = new ModeSetting("Mode", "Box", "Glow").withDefault("Glow");
    /** Matches GlowESP's bright core-outline switch; the soft halo stays when disabled. */
    public final BooleanSetting outline = new BooleanSetting("Outline", true,
            () -> mode.is("Glow"));
    public final NumberSetting glowRadius = new NumberSetting("Glow Radius", 14.0, 1.0, 30.0, 1.0,
            () -> mode.is("Glow"));
    public final NumberSetting glowCompression = new NumberSetting("Glow Compression", 2.0, 1.0, 10.0, 0.1,
            () -> mode.is("Glow"));
    public final NumberSetting glowIntensity = new NumberSetting("Glow Intensity", 2.0, 0.1, 2.0, 0.05,
            () -> mode.is("Glow"));
    public final NumberSetting saturation = new NumberSetting("Saturation", 0.55, 0.0, 1.0, 0.05);

    /**
     * Positions that have been opened during the current world session.
     *
     * ChestESP uses red as the visited/opened marker.  A close block event is
     * therefore not a reason to remove a position: the vanilla open counter
     * describes the current lid animation, while this set describes the
     * persistent ESP state shown to the player.
     */
    private final java.util.Set<BlockPos> openedChestPositions = ConcurrentHashMap.newKeySet();
    private final List<AABB> renderBoundingBoxes = new CopyOnWriteArrayList<>();
    private final BlockGlowCapture glowCapture = new BlockGlowCapture();
    private final GlowBloomShader bloomShader = new GlowBloomShader();

    public ChestESP() {
        super("ChestESP", Category.RENDER);
    }

    @EventTarget
    public void onWorldChange(WorldChangeEvent event) {
        openedChestPositions.clear();
        renderBoundingBoxes.clear();
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (!event.isIncoming() || !(event.getPacket() instanceof ClientboundBlockEventPacket packet)
                || packet.getB0() != 1) return;
        BlockPos pos = packet.getPos();
        boolean chestPacket = packet.getBlock() == Blocks.CHEST || packet.getBlock() == Blocks.TRAPPED_CHEST;
        boolean chestState = mc.level != null && mc.level.getBlockState(pos).getBlock() instanceof ChestBlock;
        if (!chestPacket && !chestState) return;
        if (packet.getB1() == 1) openedChestPositions.add(pos.immutable());
    }

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (!event.isPost()) return;
        List<BlockEntity> loaded = ChunkUtil.getLoadedBlockEntities().collect(Collectors.toCollection(ArrayList::new));
        renderBoundingBoxes.clear();
        for (BlockEntity blockEntity : loaded) {
            if (blockEntity instanceof ChestBlockEntity chest) {
                AABB box = getChestAabb(chest);
                if (box != null) renderBoundingBoxes.add(box);
            }
        }
    }

    private AABB getChestAabb(ChestBlockEntity chest) {
        BlockState state = chest.getBlockState();
        if (!state.hasProperty(ChestBlock.TYPE)) return null;
        ChestType type = state.getValue((Property<ChestType>) ChestBlock.TYPE);
        if (type == ChestType.LEFT) return null;
        BlockPos pos = chest.getBlockPos();
        AABB box = BlockUtil.getBoundingBox(pos);
        if (type != ChestType.SINGLE) {
            BlockPos connected = pos.relative(ChestBlock.getConnectedDirection(state));
            if (BlockUtil.canBeClicked(connected)) box = box.minmax(BlockUtil.getBoundingBox(connected));
        }
        return box;
    }

    @EventTarget
    public void onRender(RenderEvent event) {
        if (mc.level == null || mc.gameRenderer == null || renderBoundingBoxes.isEmpty()) return;
        PoseStack poseStack = event.poseStack();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        if (mode.is("Glow")) {
            try {
                List<AABB> closedBoxes = new ArrayList<>();
                List<AABB> openedBoxes = new ArrayList<>();
                for (AABB box : renderBoundingBoxes) {
                    if (isOpenedChest(box)) openedBoxes.add(box);
                    else closedBoxes.add(box);
                }
                renderGlowGroup(poseStack, closedBoxes, chestColor(1.0f / 3.0f), true);
                renderGlowGroup(poseStack, openedBoxes, chestColor(0.0f), closedBoxes.isEmpty());
                if (outline.getValue()) renderGlowOutline(poseStack);
            } finally {
                poseStack.popPose();
            }
            return;
        }
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionShader);
            for (AABB box : renderBoundingBoxes) {
                Color color = isOpenedChest(box) ? chestColor(0.0f) : chestColor(1.0f / 3.0f);
                RenderSystem.setShaderColor(color.getRed() / 255.0f, color.getGreen() / 255.0f,
                        color.getBlue() / 255.0f, 0.22f);
                RenderUtil.drawSolidBox(box, poseStack);
                RenderSystem.setShaderColor(color.getRed() / 255.0f, color.getGreen() / 255.0f,
                        color.getBlue() / 255.0f, 0.9f);
                RenderUtil.drawOutlineBox(box, poseStack);
            }
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    private void renderGlowGroup(PoseStack poseStack, List<AABB> boxes, Color color, boolean clearTarget) {
        if (boxes.isEmpty()) return;
        glowCapture.capture(poseStack, boxes, color, clearTarget);
        if (!glowCapture.isReady()) return;
        bloomShader.render(glowCapture.getTextureId(), glowCapture.getWidth(), glowCapture.getHeight(),
                glowRadius.getValue().floatValue(), glowCompression.getValue().floatValue(),
                glowIntensity.getValue().floatValue());
    }

    private void renderGlowOutline(PoseStack poseStack) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        for (AABB box : renderBoundingBoxes) {
            Color color = isOpenedChest(box) ? chestColor(0.0f) : chestColor(1.0f / 3.0f);
            RenderSystem.setShaderColor(color.getRed() / 255.0f, color.getGreen() / 255.0f,
                    color.getBlue() / 255.0f, 0.9f);
            RenderUtil.drawOutlineBox(box, poseStack);
        }
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    private boolean isOpenedChest(AABB box) {
        int minX = (int) Math.floor(box.minX + 1.0E-4);
        int minY = (int) Math.floor(box.minY + 1.0E-4);
        int minZ = (int) Math.floor(box.minZ + 1.0E-4);
        int maxX = (int) Math.ceil(box.maxX - 1.0E-4) - 1;
        int maxY = (int) Math.ceil(box.maxY - 1.0E-4) - 1;
        int maxZ = (int) Math.ceil(box.maxZ - 1.0E-4) - 1;
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (openedChestPositions.contains(pos)) return true;
            if (mc.level != null && mc.level.getBlockEntity(pos) instanceof ChestBlockEntity
                    && ChestBlockEntity.getOpenCount(mc.level, pos) > 0) return true;
        }
        return false;
    }

    private Color chestColor(float hue) {
        return new Color(Color.HSBtoRGB(hue, saturation.getValue().floatValue(), 1.0f));
    }

    @Override
    protected void onDisable() {
        openedChestPositions.clear();
        renderBoundingBoxes.clear();
        glowCapture.close();
        bloomShader.close();
    }
}
