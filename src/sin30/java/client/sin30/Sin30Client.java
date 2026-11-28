package client.sin30;

import asm.patchify.loader.PatchRegistry;
import client.sin30.patch.*;
import client.sin30.event.EventBus;
import client.sin30.event.impl.TickEvent;
import client.sin30.gui.click.Sin30ClickGui;
import client.sin30.manager.*;
import client.sin30.modules.impl.render.ClickGui;
import client.sin30.render.sin30.Sin30Effects;
import client.sin30.render.sin30.Sin30Render;
import client.sin30.render.esp.EntityPreview;
import client.sin30.modules.impl.render.GlowESP;
import client.sin30.gui.click.HotkeysCard;
import client.sin30.utils.rotation.RotationHandler;
import client.sin30.account.AccountService;
import java.io.File;
import lombok.Getter;
import net.minecraft.client.Minecraft;

public final class Sin30Client extends ClientBase {
    @Getter public static Sin30Client instance;
    public static final String CLIENT_NAME = "sin30", VERSION = "2.0";
    public static boolean isMCPMapped;
    public static float serverTickRate = 1.0f;
    public static String configDir = System.getProperty("user.home") + File.separator + ".sin30-forge-1.20.1";
    public static String username = System.getProperty("user.name", "Player");
    @Getter private final EventBus eventBus = new EventBus();
    @Getter private final ModuleManager moduleManager = new ModuleManager();
    @Getter private final LagManager lagManager = new LagManager();
    @Getter private final TargetManager targetManager = new TargetManager();
    @Getter private final PlayerHealthTracker playerHealthTracker = new PlayerHealthTracker();
    @Getter private final NotificationManager notificationManager = new NotificationManager();
    @Getter private final PlaytimeTracker playtimeTracker = new PlaytimeTracker();
    @Getter private final RuntimeConfig configManager = new RuntimeConfig(moduleManager);
    @Getter private final Sin30Render sin30Render = new Sin30Render();
    @Getter private final Sin30Effects sin30Effects = new Sin30Effects(sin30Render);
    @Getter private final EntityPreview entityPreview = new EntityPreview(sin30Render);
    private long lastSave;
    private boolean initialized;

    private Sin30Client() {
        instance = this;
        eventBus.register(new RotationHandler()); eventBus.register(lagManager); eventBus.register(targetManager);
        eventBus.register(playerHealthTracker);
        eventBus.register(playtimeTracker);
        eventBus.register(new client.sin30.manager.WorldPortCommands());
        eventBus.register(new ConfigCommands(configManager));
        eventBus.register(new AccountCommands());
        moduleManager.initModules();
        initialized = true;
        moduleManager.enableDefaults();
        configManager.captureDefaults();
        configManager.loadAll(); lastSave = System.currentTimeMillis();
        AccountService.start();
        notificationManager.enableModuleNotices();
        logger.info("sin30 ready: {} modules; clickgui=RShift", moduleManager.getModules().size());
    }

    public static void tick(Minecraft minecraft) {
        mc = minecraft;
        if (instance == null && minecraft.player != null && minecraft.level != null && minecraft.player.tickCount > 5) new Sin30Client();
        var tracker = instance == null ? null : instance.getPlaytimeTracker();
        if (tracker != null) tracker.update(minecraft);
        if (!isReady()) return;
        yaw = minecraft.player.getYRot(); instance.eventBus.call(new TickEvent());
        if (System.currentTimeMillis() - instance.lastSave >= 15000L) {
            instance.configManager.saveAll(); instance.playtimeTracker.save(); instance.lastSave = System.currentTimeMillis();
        }
    }
    public static boolean isReady() { return instance != null && instance.initialized && mc != null && mc.player != null && mc.level != null; }
    public static Minecraft getMcInstance() { return Minecraft.getInstance(); }
    public void resetRenderResources() {
        client.sin30.modules.impl.render.OrbitParticles.resetResources();
        client.sin30.gui.panel.PanelClickGui.reset();
        client.sin30.gui.click.ScaffoldCounterCard.resetAnimation();
        client.sin30.gui.click.TargetHudCard.resetAnimation();
        client.sin30.gui.click.ModuleStatusPanel.resetAnimation();
        HotkeysCard.resetAnimation();
        client.sin30.gui.click.HudItemRenderer.reset();
        moduleManager.getModule(GlowESP.class).resetRenderer();
        entityPreview.close(); sin30Effects.close(); sin30Render.close();
    }
    public void shutdown() { AccountService.stop(); configManager.saveAll(); playtimeTracker.save(); resetRenderResources(); }
    public static boolean handleKey(int key, int action) {
        if (!isReady() || action != 1) return false;
        ClickGui clickGui = instance.moduleManager.getModule(ClickGui.class);
        // ClickGUI is a normal module.  Read its current bind so changing the key removes
        // the default RShift trigger immediately instead of leaving a second hard-coded path.
        if (clickGui != null && key != 0 && key == clickGui.getKey()) {
            if (mc.screen instanceof Sin30ClickGui gui) {
                gui.toggleRequested();
            } else if (mc.screen == null) {
                if (!clickGui.isEnabled()) clickGui.setEnabled(true);
                else mc.setScreen(new Sin30ClickGui());
            } else {
                return false;
            }
            return true;
        }
        if (mc.screen == null) for (var m : instance.moduleManager.getModules()) {
            if (key != 0 && m.getKey() == key) {
                m.toggle();
            }
        }
        return false;
    }

    public static void registerPatches() {
        PatchRegistry.register(GameRendererPatch.class);
        PatchRegistry.register(ModuleRendererPatch.class);
        PatchRegistry.register(MinecraftPatch.class); PatchRegistry.register(MultiPlayerGameModePatch.class);
        PatchRegistry.register(MouseHandlerPatch.class); PatchRegistry.register(LocalPlayerPatch.class);
        PatchRegistry.register(LivingEntityPatch.class); PatchRegistry.register(EntityPatch.class);
        PatchRegistry.register(PlayerPatch.class); PatchRegistry.register(ClientPacketListenerPatch.class);
        PatchRegistry.register(ConnectionPatch.class); PatchRegistry.register(PacketUtilsPatch.class);
        PatchRegistry.register(NetworkFiltersPatch.class);
        PatchRegistry.register(KeyboardHandlerPatch.class); PatchRegistry.register(KeyboardInputPatch.class);
        PatchRegistry.register(ClientLevelPatch.class); PatchRegistry.register(AbstractContainerScreenPatch.class);
        PatchRegistry.register(CameraPatch.class); PatchRegistry.register(LevelRendererPatch.class);
        PatchRegistry.register(ShaderInstancePatch.class);
        PatchRegistry.register(ItemInHandRendererPatch.class); PatchRegistry.register(ItemInHandLayerPatch.class);
        PatchRegistry.register(HumanoidModelPatch.class); PatchRegistry.register(LivingEntityRendererPatch.class);
        PatchRegistry.register(ItemPatch.class); PatchRegistry.register(PlayerTabOverlayPatch.class);
        PatchRegistry.register(FontPatch.class);
        PatchRegistry.register(StringSplitterPatch.class);
        PatchRegistry.register(GuiPatch.class);
        PatchRegistry.register(HwidGlxPatch.class);
        PatchRegistry.register(HwidGlStatePatch.class);
    }
}



