package client.sin30.patch;

import asm.patchify.annotation.Inject;
import asm.patchify.annotation.Patch;
import net.minecraft.client.KeyboardHandler;
import client.sin30.Sin30Client;
import client.sin30.event.impl.KeyEvent;

@Patch(KeyboardHandler.class)
public class KeyboardHandlerPatch {
    @Inject(method = "keyPress", desc = "(JIIII)V")
    public static void onKeyPress(KeyboardHandler handler, long window, int keyCode, int scanCode, int action, int modifiers, CallbackInfo callbackInfo) {
        if (handler == null || !Sin30Client.isReady()) return;
        if (Sin30Client.handleKey(keyCode, action)) { callbackInfo.cancel(); return; }
        if (action == 2) return;
        KeyEvent event = new KeyEvent(keyCode, action != 0);
        Sin30Client.getInstance().getEventBus().call(event);
        if (event.isCancelled()) {
            callbackInfo.cancelled = true;
        }
    }
}
