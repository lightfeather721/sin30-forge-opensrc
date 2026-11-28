package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.WrapInvoke;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import client.sin30.Sin30Client;
import client.sin30.event.impl.AttackEntityEvent;
import client.sin30.asm.Invocation;
import client.sin30.modules.impl.world.GrimDisabler;

@Patch(MultiPlayerGameMode.class)
public class MultiPlayerGameModePatch {
    @WrapInvoke(
            method = "startDestroyBlock",
            desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
            target = "net/minecraft/client/multiplayer/MultiPlayerGameMode/startPrediction",
            targetDesc = "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"
    )
    public static void onStartDestroyBlock(MultiPlayerGameMode gameMode, BlockPos pos, Direction direction,
                                           Invocation<MultiPlayerGameMode, Void> original) throws Exception {
        if (!Sin30Client.isReady() || !GrimDisabler.tryBreakGhost(original)) original.call();
    }

    @WrapInvoke(
            method = "continueDestroyBlock",
            desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
            target = "net/minecraft/client/multiplayer/MultiPlayerGameMode/startPrediction",
            targetDesc = "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"
    )
    public static void onContinueDestroyBlock(MultiPlayerGameMode gameMode, BlockPos pos, Direction direction,
                                              Invocation<MultiPlayerGameMode, Void> original) throws Exception {
        if (!Sin30Client.isReady() || !GrimDisabler.tryBreakGhost(original)) original.call();
    }

    @WrapInvoke(
            method = "useItemOn",
            desc = "(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
            target = "net/minecraft/client/multiplayer/MultiPlayerGameMode/startPrediction",
            targetDesc = "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"
    )
    public static void onUseItemOn(MultiPlayerGameMode gameMode, LocalPlayer player, InteractionHand hand,
                                   BlockHitResult hit, Invocation<MultiPlayerGameMode, Void> original) throws Exception {
        if (!Sin30Client.isReady() || !GrimDisabler.tryPlaceGhost(player, hand, original)) original.call();
    }

    @Inject(
            method = "attack",
            desc = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onAttack(MultiPlayerGameMode gameMode, Player player, Entity target,
                                CallbackInfo callbackInfo) {
        if (Sin30Client.isReady()) {
            AttackEntityEvent event = new AttackEntityEvent(target);
            Sin30Client.getInstance().getEventBus().call(event);
            if (event.isCancelled()) {
                callbackInfo.cancel();
            }
        }
    }
}
