package client.sin30.network;

import java.lang.reflect.Method;
import java.util.Locale;
import net.minecraft.network.protocol.Packet;








public final class NativeProtocolCompatibility {
    private static final String[] NATIVE_CLASS_MARKERS = {
            "com.netease.mc.mod.network.common.Library",
            "com.netease.mc.mod.authlib.AuthenticationCpp",
            "nativeTransformer.CustomGenericFutureListener"
    };

    private static volatile int environmentState;

    private NativeProtocolCompatibility() {
    }

    public static boolean isNativeLauncherEnvironment() {
        int cached = environmentState;
        if (cached != 0) {
            return cached > 0;
        }

        boolean detected = hasText(System.getProperty("launcherControlPort"))
                || containsIgnoreCase(System.getProperty("sun.java.command"), "GameType:2")
                || containsIgnoreCase(System.getProperty("sun.java.command"), "netease")
                || hasNativeMarkerClass();
        environmentState = detected ? 1 : -1;
        return detected;
    }

    



    public static boolean isProtectedPacket(Packet<?> packet) {
        if (packet == null || !isNativeLauncherEnvironment()) {
            return false;
        }

        String className = packet.getClass().getName();
        if (className.contains("CustomQueryPacket")) {
            return true;
        }
        if (!className.contains("CustomPayloadPacket")) {
            return false;
        }

        String identifier = readIdentifier(packet);
        if (identifier == null || identifier.isBlank()) {
            
            
            return true;
        }

        String lower = identifier.toLowerCase(Locale.ROOT);
        // These channels belong to the launcher's transport/session layer.
        // Let them pass through untouched; feeding them into module listeners
        // can change ordering, cancellation, or payload handling.
        return lower.equals("floodgate:netease")
                || lower.startsWith("netease:")
                || lower.startsWith("floodgate:")
                || lower.startsWith("heypixel:")
                || lower.equals("minecraft:register")
                || lower.equals("minecraft:brand")
                || lower.equals("vv:server_details");
    }

    private static String readIdentifier(Object packet) {
        String[] accessors = {"getIdentifier", "identifier", "getName", "id", "type"};
        for (String accessor : accessors) {
            try {
                Method method = packet.getClass().getMethod(accessor);
                if (method.getParameterCount() != 0) {
                    continue;
                }
                Object value = method.invoke(packet);
                if (value != null) {
                    return value.toString();
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                
            }
        }
        return null;
    }

    private static boolean hasNativeMarkerClass() {
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        for (String marker : NATIVE_CLASS_MARKERS) {
            try {
                Class.forName(marker, false, context);
                return true;
            } catch (ClassNotFoundException | LinkageError ignored) {
                
            }
        }
        return false;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean containsIgnoreCase(String value, String marker) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(marker.toLowerCase(Locale.ROOT));
    }
}
