package client.sin30.modules.impl.misc;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.Sin30Client;
import client.sin30.settings.impl.ActionSetting;
import com.sun.jna.Function;
import com.sun.jna.Pointer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;

/** One stable preset shared by Minecraft getters and process-local native hardware queries. */
public final class HwidSpoof extends Module {
    public static HwidSpoof INSTANCE;
    private static final int GL_VENDOR = 7936;
    private static final int GL_RENDERER = 7937;
    private static final Path STATE_FILE = Path.of(System.getProperty("user.home"), ".sin30-forge-1.20.1", "hwid-spoofer.properties");
    private static final Profile[] PRESETS = {
            new Profile("24x 13th Gen Intel(R) Core(TM) i7-13700K", "NVIDIA GeForce RTX 4070 SUPER/PCIe/SSE2", "NVIDIA Corporation"),
            new Profile("16x 12th Gen Intel(R) Core(TM) i5-12600K", "NVIDIA GeForce RTX 3060 Ti/PCIe/SSE2", "NVIDIA Corporation"),
            new Profile("16x AMD Ryzen 7 5800X3D 8-Core Processor", "AMD Radeon RX 6800 XT", "ATI Technologies Inc."),
            new Profile("32x AMD Ryzen 9 7950X 16-Core Processor", "AMD Radeon RX 7900 XTX", "ATI Technologies Inc."),
            new Profile("32x Intel(R) Core(TM) i9-14900K", "NVIDIA GeForce RTX 4080 SUPER/PCIe/SSE2", "NVIDIA Corporation"),
            new Profile("16x AMD Ryzen 7 7800X3D 8-Core Processor", "NVIDIA GeForce RTX 4070 Ti SUPER/PCIe/SSE2", "NVIDIA Corporation")
    };
    private volatile Profile profile;
    private volatile String hardwareError = "";
    public final ActionSetting randomizeProfile = new ActionSetting("Randomize profile", HwidSpoof::randomize);

    public HwidSpoof() {
        super("HWID Spoof", Category.MISC);
        profile = loadProfile();
        INSTANCE = this;
    }

    public String hardwareError() { return hardwareError; }

    public static boolean enabled() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    public static String cpuInfo() {
        String original = readOriginalCpu();
        return enabled() ? INSTANCE.profile.cpu() : original;
    }

    public static String renderer(int name, String original) {
        if (!enabled()) return original;
        return name == GL_RENDERER ? INSTANCE.profile.renderer() : original;
    }

    public static String vendor(int name, String original) {
        if (!enabled()) return original;
        return name == GL_VENDOR ? INSTANCE.profile.vendor() : original;
    }

    public static void randomize() {
        if (INSTANCE == null) return;
        Profile next;
        do {
            next = Profile.create();
        } while (next.cpu().equals(INSTANCE.profile.cpu()));
        if (enabled()) {
            try { INSTANCE.syncHardware(next, true); }
            catch (IllegalStateException error) { INSTANCE.reportHardwareError(); return; }
        }
        INSTANCE.profile = next;
        INSTANCE.saveProfile();
    }

    @Override
    protected void onEnable() {
        try { syncHardware(profile, true); }
        catch (IllegalStateException error) {
            setEnabled(false);
            reportHardwareError();
            return;
        }
        saveProfile();
    }

    @Override
    protected void onDisable() {
        syncHardware(profile, false);
        saveProfile();
    }

    private void syncHardware(Profile next, boolean enabled) {
        String address = System.getProperty("sin30.hwid.configure", "");
        if (address.isEmpty() && !enabled) return;
        try {
            if (address.isEmpty()) throw new IllegalStateException("Use the matching native injector to enable HWID Spoof");
            Function configure = Function.getFunction(new Pointer(Long.parseUnsignedLong(address, 16)));
            String payload = "seed=" + next.seed() + "\nenabled=" + enabled;
            if (enabled) {
                int separator = next.cpu().indexOf("x ");
                if (separator < 1) throw new IllegalStateException("Invalid CPU preset; use Randomize profile");
                payload += "\ncpu.name=" + next.cpu().substring(separator + 2)
                        + "\nvalue.cpu.threads=" + next.cpu().substring(0, separator)
                        + "\ngpu.name=" + next.renderer().replace("/PCIe/SSE2", "");
            }
            int result = configure.invokeInt(new Object[]{payload});
            if (result < 0 || (enabled && result != 18))
                throw new IllegalStateException("Native hardware update failed (" + result + ")");
            if (enabled) hardwareError = "";
        } catch (RuntimeException | LinkageError error) {
            hardwareError = error.getMessage();
            logger.warn("HWID native queries could not be configured", error);
            throw new IllegalStateException(hardwareError, error);
        }
    }

    private void reportHardwareError() {
        if (Sin30Client.instance != null && Sin30Client.instance.getNotificationManager() != null)
            Sin30Client.instance.getNotificationManager().pushStatus("HWID Spoof", hardwareError, 0xFFFF615A);
    }

    private static String readOriginalCpu() {
        try {
            var field = com.mojang.blaze3d.platform.GLX.class.getDeclaredField("cpuInfo");
            field.setAccessible(true);
            Object value = field.get(null);
            return value instanceof String text && !text.isBlank() ? text : "<unknown>";
        } catch (ReflectiveOperationException ignored) {
            return "<unknown>";
        }
    }

    private void saveProfile() {
        try {
            Files.createDirectories(STATE_FILE.getParent());
            Properties properties = new Properties();
            properties.setProperty("cpu", profile.cpu());
            properties.setProperty("renderer", profile.renderer());
            properties.setProperty("vendor", profile.vendor());
            properties.setProperty("seed", Long.toString(profile.seed()));
            try (var output = Files.newOutputStream(STATE_FILE)) {
                properties.store(output, "sin30 Forge HWID Spoof profile");
            }
        } catch (Exception error) {
            logger.warn("Unable to save HWID Spoof profile", error);
        }
    }

    private static Profile loadProfile() {
        try {
            if (Files.isRegularFile(STATE_FILE)) {
                Properties properties = new Properties();
                try (var input = Files.newInputStream(STATE_FILE)) {
                    properties.load(input);
                }
                String cpu = properties.getProperty("cpu", "").trim();
                String renderer = properties.getProperty("renderer", "").trim();
                String vendor = properties.getProperty("vendor", "").trim();
                if (!cpu.isEmpty() && !renderer.isEmpty() && !vendor.isEmpty()) {
                    long seed;
                    try { seed = Long.parseLong(properties.getProperty("seed", "0")); }
                    catch (NumberFormatException ignored) { seed = 0; }
                    if (seed <= 0) seed = Profile.newSeed();
                    // Correct the old preset's logical processor count on migration.
                    if (cpu.equals("20x 12th Gen Intel(R) Core(TM) i5-12600K"))
                        cpu = "16x 12th Gen Intel(R) Core(TM) i5-12600K";
                    return new Profile(cpu, renderer, vendor, seed);
                }
            }
        } catch (Exception error) {
            if (INSTANCE != null) INSTANCE.logger.warn("Unable to read HWID Spoof profile", error);
        }
        return Profile.create();
    }

    private record Profile(String cpu, String renderer, String vendor, long seed) {
        private Profile(String cpu, String renderer, String vendor) {
            this(cpu, renderer, vendor, newSeed());
        }
        private static long newSeed() { return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE); }
        private static Profile create() {
            Profile preset = PRESETS[ThreadLocalRandom.current().nextInt(PRESETS.length)];
            return new Profile(preset.cpu(), preset.renderer(), preset.vendor());
        }
    }
}
