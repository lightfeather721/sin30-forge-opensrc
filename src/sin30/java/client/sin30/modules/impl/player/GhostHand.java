package client.sin30.modules.impl.player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import client.sin30.event.impl.PreMotionEvent;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.utils.game.BlockUtil;
import client.sin30.utils.game.ChunkUtil;
import client.sin30.event.EventTarget;

public class GhostHand
extends Module {
    public GhostHand() {
        super("GhostHand", Category.PLAYER);
    }

    @EventTarget
    public void onPreMotion(PreMotionEvent preMotionEvent) {
        if (mc.options.keyUse.isDown() && this.isChestOpen()) {
            preMotionEvent.setCancelled(true);
        }
    }

    public boolean isChestOpen() {
        if (mc.player == null || mc.level == null) {
            return false;
        }
        Vec3 eyePos = mc.player.getEyePosition(1.0f);
        Vec3 lookVec = mc.player.getViewVector(1.0f);
        Vec3 endPos = eyePos.add(lookVec.scale(4.5));
        ChestBlockEntity targetChest = null;
        BlockHitResult chestHit = null;
        double closestDist = Double.MAX_VALUE;
        ArrayList<BlockEntity> blockEntities = ChunkUtil.getLoadedBlockEntities().collect(Collectors.toCollection(ArrayList::new));
        for (BlockEntity blockEntity : blockEntities) {
            double dist;
            Optional<Vec3> clipResult;
            ChestBlockEntity candidateChest;
            AABB chestBox;
            if (!(blockEntity instanceof ChestBlockEntity) || (chestBox = this.getChestAABB(candidateChest = (ChestBlockEntity)blockEntity)) == null || !(clipResult = chestBox.clip(eyePos, endPos)).isPresent() || !((dist = clipResult.get().distanceTo(eyePos)) < closestDist)) continue;
            closestDist = dist;
            targetChest = candidateChest;
            Vec3 hitPoint = clipResult.get();
            
            
            
            BlockPos hitPos = BlockPos.containing(hitPoint.x, hitPoint.y, hitPoint.z);
            if (!(mc.level.getBlockEntity(hitPos) instanceof ChestBlockEntity)) {
                hitPos = candidateChest.getBlockPos();
            }
            AABB hitBox = BlockUtil.getBoundingBox(hitPos);
            Direction face = this.rayEntryFace(hitPoint, hitBox, eyePos);
            chestHit = new BlockHitResult(hitPoint, face, hitPos, false);
        }
        if (targetChest != null && chestHit != null) {
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, chestHit);
            mc.player.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    
    private Direction rayEntryFace(Vec3 hit, AABB box, Vec3 eye) {
        double epsilon = 1.0E-4;
        if (Math.abs(hit.x - box.minX) <= epsilon) return Direction.WEST;
        if (Math.abs(hit.x - box.maxX) <= epsilon) return Direction.EAST;
        if (Math.abs(hit.y - box.minY) <= epsilon) return Direction.DOWN;
        if (Math.abs(hit.y - box.maxY) <= epsilon) return Direction.UP;
        if (Math.abs(hit.z - box.minZ) <= epsilon) return Direction.NORTH;
        if (Math.abs(hit.z - box.maxZ) <= epsilon) return Direction.SOUTH;

        
        
        double[] distance = {Math.abs(hit.x - box.minX), Math.abs(hit.x - box.maxX),
                Math.abs(hit.y - box.minY), Math.abs(hit.y - box.maxY),
                Math.abs(hit.z - box.minZ), Math.abs(hit.z - box.maxZ)};
        Direction[] faces = {Direction.WEST, Direction.EAST, Direction.DOWN,
                Direction.UP, Direction.NORTH, Direction.SOUTH};
        int best = 0;
        for (int i = 1; i < distance.length; i++) if (distance[i] < distance[best]) best = i;
        return faces[best];
    }

    private AABB getChestAABB(ChestBlockEntity chestBlockEntity) {
        BlockPos pairedPos;
        BlockState blockState = chestBlockEntity.getBlockState();
        if (!blockState.hasProperty((Property)ChestBlock.TYPE)) return null;
        ChestType chestType = (ChestType)blockState.getValue((Property)ChestBlock.TYPE);
        if (chestType == ChestType.LEFT) return null;
        BlockPos chestPos = chestBlockEntity.getBlockPos();
        AABB chestBox = BlockUtil.getBoundingBox(chestPos);
        if (chestType != ChestType.SINGLE
                && BlockUtil.canBeClicked(pairedPos = chestPos.relative(ChestBlock.getConnectedDirection(blockState)))) {
            chestBox = chestBox.minmax(BlockUtil.getBoundingBox(pairedPos));
        }
        return chestBox;
    }

    static {
        new HashSet<>();
    }
}
