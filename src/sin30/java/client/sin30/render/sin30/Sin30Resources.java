package client.sin30.render.sin30;

import client.sin30.utils.misc.Assets;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Resources are isolated from Minecraft's own shaders and the ClickGUI renderer. */
public final class Sin30Resources {
    public static final String ROOT = "/assets/sin30/render/";

    private Sin30Resources() {}

    public static byte[] bytes(String path) {
        if (path.contains("..") || path.startsWith("/")) throw new IllegalArgumentException(path);
        try (InputStream stream = Assets.open(ROOT + path)) {
            if (stream == null) throw new IOException("Missing resource " + ROOT + path);
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Loading Sin30 resource: " + path, e);
        }
    }

    public static String text(String path) {
        return new String(bytes(path), StandardCharsets.UTF_8);
    }

    public static JsonObject json(String path) {
        return JsonParser.parseString(text(path)).getAsJsonObject();
    }

    public static List<String> names(String field) {
        return json("manifest.json").getAsJsonArray(field).asList().stream().map(e -> e.getAsString()).toList();
    }

    static String name(String name) {
        if (!name.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid shader name: " + name);
        return name;
    }
}
