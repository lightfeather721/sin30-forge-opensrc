package client.sin30.patch;

import asm.patchify.annotation.At;
import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import asm.patchify.annotation.WrapInvoke;
import net.minecraft.client.MouseHandler;
import net.minecraft.world.entity.Entity;
import client.sin30.Sin30Client;
import client.sin30.asm.Invocation;
import client.sin30.modules.impl.render.FreeCam;
import client.sin30.modules.impl.movement.ClickTp;
import client.sin30.modules.impl.world.AutoProtectBed;
import client.sin30.modules.KeyBind;
import client.sin30.event.impl.KeyEvent;


@Patch(MouseHandler.class)
public final class MouseHandlerPatch {
    @Inject(method = "onPress", desc = "(JIII)V", at = @At(At.Type.HEAD))
    public static void onPress(MouseHandler handler, long window, int button, int action, int modifiers,
                               CallbackInfo callbackInfo) {
        if (!Sin30Client.isReady()) return;
        if (ClickTp.INSTANCE != null && ClickTp.INSTANCE.onPhysicalMouse(window, button, action)) {
            callbackInfo.cancel(); return;
        }
        if (AutoProtectBed.INSTANCE != null && AutoProtectBed.INSTANCE.onPhysicalMouse(window, button, action)) {
            callbackInfo.cancel(); return;
        }
        FreeCam freeCam = FreeCam.INSTANCE;
        if (freeCam != null) freeCam.onPhysicalMouse(button, action);
        KeyEvent event = new KeyEvent(KeyBind.mouseCode(button), action != 0);
        Sin30Client.getInstance().getEventBus().call(event);
        if (event.isCancelled()) callbackInfo.cancel();
    }

    @WrapInvoke(
            method = "turnPlayer",
            desc = "()V",
            target = "net/minecraft/world/entity/Entity/turn",
            targetDesc = "(DD)V"
    )
    public static void onTurnPlayer(MouseHandler handler, Invocation<Entity, Void> original) throws Exception {
        if (!Sin30Client.isReady()) {
            original.call();
            return;
        }
        if (!FreeCam.captureMouseTurn(original)) original.call();
    }
}
