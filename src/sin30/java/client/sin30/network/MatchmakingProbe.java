package client.sin30.network;

import io.netty.buffer.ByteBuf;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Locale;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Records server-side custom payload metadata without changing packet contents. */
public final class MatchmakingProbe {
    private static final Logger LOGGER = LogManager.getLogger(MatchmakingProbe.class);
    private static final String PROPERTY = "client.sin30.matchmakingProbe";
    private static final int MAX_SAMPLE_BYTES = 4096;
    private static volatile Path output;

    private MatchmakingProbe() {
    }

    public static void observeIncoming(Packet<?> packet) {
        observe("server", packet);
    }

    public static void observeOutgoing(Packet<?> packet) {
        observe("client", packet);
    }

    private static void observe(String direction, Packet<?> packet) {
        if (packet == null || !enabled() || !isCandidate(packet)) {
            return;
        }
        String identifier = identifier(packet);
        Object payload = payload(packet);
        String payloadType = payload == null ? "none" : payload.getClass().getName();
        int length = -1;
        String digest = "";
        if (payload instanceof ByteBuf buffer) {
            length = buffer.readableBytes();
            digest = digest(buffer);
        } else if (payload instanceof byte[] bytes) {
            length = bytes.length;
            digest = digest(bytes, 0, bytes.length);
        } else if (payload != null) {
            byte[] text = payload.toString().getBytes(StandardCharsets.UTF_8);
            length = text.length;
            digest = digest(text, 0, text.length);
        }
        String line = Instant.now() + " direction=" + direction + " class=" + packet.getClass().getName()
                + " identifier=" + safe(identifier) + " payloadType=" + payloadType
                + " length=" + length + " sha256=" + digest;
        LOGGER.info("[MatchmakingProbe] {}", line);
        write(line);
    }

    private static boolean enabled() {
        // Probing is diagnostic-only. It must be opt-in so a normal injected
        // session does not add per-packet hashing, file I/O, or extra stack
        // work to the game's network path.
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "false"));
    }

    private static boolean isCandidate(Packet<?> packet) {
        String name = packet.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("custompayload") || name.contains("customquery")
                || name.contains("pluginmessage") || name.contains("serverboundcustom");
    }

    private static String identifier(Object packet) {
        if (packet instanceof ClientboundCustomPayloadPacket inbound) {
            return inbound.getIdentifier().toString();
        }
        if (packet instanceof ServerboundCustomPayloadPacket outbound) {
            return outbound.getIdentifier().toString();
        }
        for (String name : new String[]{"getIdentifier", "identifier", "getName", "id", "type"}) {
            try {
                Method method = packet.getClass().getMethod(name);
                if (method.getParameterCount() == 0) {
                    Object value = method.invoke(packet);
                    if (value != null) return value.toString();
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        return "unknown";
    }

    private static Object payload(Object packet) {
        if (packet instanceof ClientboundCustomPayloadPacket inbound) {
            return inbound.getData();
        }
        if (packet instanceof ServerboundCustomPayloadPacket outbound) {
            return outbound.getData();
        }
        for (String name : new String[]{"getData", "data", "getPayload", "payload", "getContents"}) {
            try {
                Method method = packet.getClass().getMethod(name);
                if (method.getParameterCount() == 0) {
                    Object value = method.invoke(packet);
                    if (value != null) return value;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        return null;
    }

    private static String digest(ByteBuf buffer) {
        int length = Math.min(buffer.readableBytes(), MAX_SAMPLE_BYTES);
        byte[] sample = new byte[length];
        buffer.getBytes(buffer.readerIndex(), sample);
        return digest(sample, 0, sample.length);
    }

    private static String digest(byte[] data, int offset, int length) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(data, offset, length);
            byte[] hash = digest.digest();
            StringBuilder result = new StringBuilder(hash.length * 2);
            for (byte value : hash) result.append(String.format("%02x", value));
            return result.toString();
        } catch (Exception exception) {
            return "error";
        }
    }

    private static String safe(String value) {
        return value == null ? "unknown" : value.replace('\r', '_').replace('\n', '_');
    }

    private static void write(String line) {
        try {
            Path file = output;
            if (file == null) {
                file = Path.of(System.getProperty("java.io.tmpdir"),
                        "client.sin30-matchmaking-probe-" + ProcessHandle.current().pid() + ".log");
                output = file;
            }
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
        } catch (Exception exception) {
            LOGGER.debug("[MatchmakingProbe] unable to persist probe event", exception);
        }
    }
}
