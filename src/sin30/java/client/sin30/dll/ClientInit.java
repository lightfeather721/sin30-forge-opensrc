package client.sin30.dll;

import asm.patchify.loader.ClassAgent;
import client.sin30.Sin30Client;
import client.sin30.asm.Bootstrap;
import net.minecraft.client.renderer.GameRenderer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

public final class ClientInit {
    static {
        trace("ClientInit <clinit> entered");
    }
    private static final Logger LOGGER = LogManager.getLogger("Sin30");
    private static volatile boolean started;

    private ClientInit() {
    }

    public static synchronized void start(String jarPath) throws Exception {
        trace("ClientInit.start entered jar=" + jarPath);
        if (started) return;
        if (ClassAgent.getInstrumentation() == null
                || !ClassAgent.getInstrumentation().isRetransformClassesSupported()) {
            trace("ClientInit instrumentation check failed");
            throw new IllegalStateException("Instrumentation with retransformation is required");
        }
        trace("ClientInit instrumentation check passed");
        Bootstrap.init();
        trace("Bootstrap.init returned");
        String renderName = Bootstrap.remapMethod("net/minecraft/client/renderer/GameRenderer", "render", "(FJZ)V");
        trace("GameRenderer method name=" + renderName);
        GameRenderer.class.getDeclaredMethod(renderName, float.class, long.class, boolean.class);
        trace("GameRenderer method resolved");
        if (!ClassAgent.getInstrumentation().isModifiableClass(GameRenderer.class)) {
            trace("GameRenderer is not modifiable");
            throw new IllegalStateException("Minecraft GameRenderer is not modifiable");
        }
        Sin30Client.registerPatches();
        trace("Sin30Client.registerPatches returned");
        ClassAgent.installPatchesAndRetransform();
        trace("ClassAgent.installPatchesAndRetransform returned");
        started = true;
        LOGGER.info("Sin30 HUD installed: target=GameRenderer.{}; font=Google Sans; jar={}", renderName, jarPath);
        LOGGER.info("sin30 module hooks installed: patches={}; clickgui=RShift; module initialization waits for a world",
                asm.patchify.loader.PatchRegistry.getPatches().size());
    }

    private static void trace(String message) {
        trace(message, null);
    }

    private static void trace(String message, Throwable failure) {
        StringBuilder out = new StringBuilder(message).append('\n');
        if (failure != null) {
            StringWriter sw = new StringWriter();
            failure.printStackTrace(new PrintWriter(sw));
            out.append(sw);
        }
        String line = out.toString();
        try {
            Path file = Paths.get(System.getProperty("java.io.tmpdir"), "sin30-bootstrap-java.log");
            Files.writeString(file, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        try {
            System.err.print("[sin30-bootstrap] " + line);
        } catch (Throwable ignored) {
        }
    }
}
