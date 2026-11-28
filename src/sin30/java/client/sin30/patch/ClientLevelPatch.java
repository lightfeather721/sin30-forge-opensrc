package client.sin30.patch;

import asm.patchify.annotation.Patch;
import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Slice;
import asm.patchify.annotation.WrapInvoke;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import client.sin30.ClientBase;
import client.sin30.asm.Invocation;
import client.sin30.modules.impl.world.GrimDisabler;

@Patch(ClientLevel.class)
public class ClientLevelPatch {
    @Inject(method = "setBlock", desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At(At.Type.HEAD))
    public static void onSetBlock(ClientLevel level, BlockPos pos, BlockState state, int flags, int recursion,
                                   CallbackInfo callbackInfo) {
        GrimDisabler.recordGhostBlockChange(level, pos, state);
    }

    @Inject(method = "setServerVerifiedBlockState", desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)V", at = @At(At.Type.HEAD))
    public static void onServerBlockUpdate(ClientLevel level, BlockPos pos, BlockState state, int flags,
                                            CallbackInfo callbackInfo) {
        if (GrimDisabler.updateGhostServerState(level, pos, state)) callbackInfo.cancel();
    }

    @Inject(method = "syncBlockState", desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V", at = @At(At.Type.HEAD))
    public static void onPredictionSync(ClientLevel level, BlockPos pos, BlockState state, Vec3 playerPosition,
                                         CallbackInfo callbackInfo) {
        if (GrimDisabler.holdGhostPrediction(level, pos)) callbackInfo.cancel();
    }

    @Inject(method = "onChunkLoaded", desc = "(Lnet/minecraft/world/level/ChunkPos;)V", at = @At(At.Type.HEAD))
    public static void onChunkLoaded(ClientLevel level, ChunkPos chunk, CallbackInfo callbackInfo) {
        GrimDisabler.forgetGhostChunk(level, chunk);
    }

    @Inject(method = "unload", desc = "(Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At(At.Type.HEAD))
    public static void onChunkUnloaded(ClientLevel level, LevelChunk chunk, CallbackInfo callbackInfo) {
        GrimDisabler.forgetGhostChunk(level, chunk.getPos());
    }

    @WrapInvoke(
            method = "tickNonPassenger",
            desc = "(Lnet/minecraft/world/entity/Entity;)V",
            target = "net/minecraft/world/entity/Entity/tick",
            targetDesc = "()V",
            slice = @Slice(startIndex = 2, endIndex = 2)
    )
    public static void onTickEntity(ClientLevel level, Entity entity, Invocation<Entity, Void> original) throws Exception {
        if (!ClientBase.delayPackets.isEmpty() && entity == ClientBase.mc.player) {
            Runnable delayed = ClientBase.delayPackets.poll();
            if (delayed != null) {
                delayed.run();
            }
        } else {
            original.call();
        }
    }
}
