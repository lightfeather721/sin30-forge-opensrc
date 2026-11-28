package client.sin30.render.sin30;

import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

/** Replaces RenderSupport_166's LWJGL 2/fixed-function bindings with explicit core attributes. */
public final class Sin30Program implements AutoCloseable {
    public static final String[] ATTRIBUTES = {"Position", "Color", "UV0", "Normal", "UV1"};
    private final Map<String, Integer> locations = new HashMap<>();
    private final String name;
    private final JsonObject definition;
    private int id;

    static Sin30Program core(String name) {
        Sin30Resources.name(name);
        var pairs = Sin30Resources.json("manifest.json").getAsJsonObject("corePrograms");
        if (!pairs.has(name)) throw new IllegalArgumentException("Unknown core shader: " + name);
        return new Sin30Program(name, "core/" + pairs.get(name).getAsString(), "core/" + name, null);
    }

    static Sin30Program post(String name) {
        var definition = Sin30Resources.json("shaders/program/" + Sin30Resources.name(name) + ".json");
        return new Sin30Program(name, "program/" + definition.get("vertex").getAsString(),
                "program/" + definition.get("fragment").getAsString(), definition);
    }

    private Sin30Program(String name, String vertex, String fragment, JsonObject definition) {
        this.name = name;
        this.definition = definition;
        int vs = 0, fs = 0;
        try {
            vs = compile(vertex + ".vsh", GL20.GL_VERTEX_SHADER);
            fs = compile(fragment + ".fsh", GL20.GL_FRAGMENT_SHADER);
            id = GL20.glCreateProgram();
            GL20.glAttachShader(id, vs);
            GL20.glAttachShader(id, fs);
            for (int i = 0; i < ATTRIBUTES.length; i++) GL20.glBindAttribLocation(id, i, ATTRIBUTES[i]);
            org.lwjgl.opengl.GL30.glBindFragDataLocation(id, 0, "Sin30FragColor");
            GL20.glLinkProgram(id);
            if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException("Link " + name + ": " + GL20.glGetProgramInfoLog(id));
        } catch (RuntimeException e) {
            close();
            throw e;
        } finally {
            if (vs != 0) GL20.glDeleteShader(vs);
            if (fs != 0) GL20.glDeleteShader(fs);
        }
    }

    private static int compile(String path, int type) {
        String source = Sin30Resources.text("shaders/" + path);
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("Compile " + path + ": " + log);
        }
        return shader;
    }

    public String name() { return name; }
    public int id() { return id; }

    public void bind() {
        if (id == 0) throw new IllegalStateException("Closed shader: " + name);
        GL20.glUseProgram(id);
    }

    private int location(String uniform) {
        return locations.computeIfAbsent(uniform, key -> GL20.glGetUniformLocation(id, key));
    }

    public void integer(String uniform, int value) { GL20.glUniform1i(location(uniform), value); }

    public void matrix(String uniform, Matrix4f value) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL20.glUniformMatrix4fv(location(uniform), false, value.get(stack.mallocFloat(16)));
        }
    }

    public void uniform(String uniform, float... values) {
        int location = location(uniform);
        switch (values.length) {
            case 1 -> GL20.glUniform1f(location, values[0]);
            case 2 -> GL20.glUniform2f(location, values[0], values[1]);
            case 3 -> GL20.glUniform3f(location, values[0], values[1], values[2]);
            case 4 -> GL20.glUniform4f(location, values[0], values[1], values[2], values[3]);
            case 9 -> GL20.glUniformMatrix3fv(location, false, values);
            case 16 -> GL20.glUniformMatrix4fv(location, false, values);
            default -> throw new IllegalArgumentException("Uniform " + uniform + ": " + values.length);
        }
    }

    /** Vector arrays, including the jump-glass shader's eight lens records. */
    public void vectors(String uniform, int components, float[] values) {
        if (values.length % components != 0) throw new IllegalArgumentException(uniform);
        int location = location(uniform);
        switch (components) {
            case 1 -> GL20.glUniform1fv(location, values);
            case 2 -> GL20.glUniform2fv(location, values);
            case 3 -> GL20.glUniform3fv(location, values);
            case 4 -> GL20.glUniform4fv(location, values);
            default -> throw new IllegalArgumentException("Components: " + components);
        }
    }

    public void matrices(Matrix4f modelView, Matrix4f projection) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL20.glUniformMatrix4fv(location("Sin30ModelView"), false, modelView.get(stack.mallocFloat(16)));
            GL20.glUniformMatrix4fv(location("Sin30Projection"), false, projection.get(stack.mallocFloat(16)));
            GL20.glUniformMatrix3fv(location("Sin30NormalMatrix"), false,
                    modelView.normal(new Matrix3f()).get(stack.mallocFloat(9)));
        }
    }

    /** Reset per-pass defaults so a previous pass's overrides never leak into the next. */
    public void defaults() {
        if (definition == null || !definition.has("uniforms")) return;
        for (var element : definition.getAsJsonArray("uniforms")) {
            var u = element.getAsJsonObject();
            var array = u.getAsJsonArray("values");
            int count = u.get("count").getAsInt();
            float[] values = new float[count];
            for (int i = 0; i < count; i++) values[i] = array.get(array.size() == 1 ? 0 : i).getAsFloat();
            if (u.get("type").getAsString().equals("int")) integer(u.get("name").getAsString(), (int) values[0]);
            else uniform(u.get("name").getAsString(), values);
        }
    }

    JsonObject definition() { return definition; }

    @Override public void close() {
        if (id != 0) GL20.glDeleteProgram(id);
        id = 0;
        locations.clear();
    }
}
