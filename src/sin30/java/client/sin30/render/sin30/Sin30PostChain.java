package client.sin30.render.sin30;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL33.*;
import client.sin30.render.sin30.Sin30Framebuffer.Surface;

/** Executes all upstream post JSONs, including scaled targets, aux samplers and temporal feedback. */
public final class Sin30PostChain implements AutoCloseable {
    private record Target(JsonObject spec, Sin30Framebuffer buffer) {}
    private record Pass(JsonObject spec, Sin30Program program) {}
    private final Sin30Render library;
    private final Map<String, Target> targets = new LinkedHashMap<>();
    private final Map<String, Sin30Texture> textures = new LinkedHashMap<>();
    private final Map<String, Map<String, float[]>> overrides = new LinkedHashMap<>();
    private final List<Pass> passes = new ArrayList<>();
    private int width, height;
    private boolean closed;

    Sin30PostChain(Sin30Render library, String name) {
        this.library = library;
        try {
            var definition = Sin30Resources.json("shaders/post/" + Sin30Resources.name(name) + ".json");
            for (var element : definition.getAsJsonArray("targets")) {
                var spec = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
                if (!element.isJsonObject()) spec.addProperty("name", element.getAsString());
                String targetName = spec.get("name").getAsString();
                if (targetName.equals("minecraft:main") || targets.containsKey(targetName))
                    throw new IllegalArgumentException("Duplicate target: " + targetName);
                targets.put(targetName, new Target(spec, new Sin30Framebuffer(!spec.has("depth") || spec.get("depth").getAsBoolean())));
            }
            for (var element : definition.getAsJsonArray("passes")) {
                var spec = element.getAsJsonObject();
                requireTarget(spec.get("intarget").getAsString());
                requireTarget(spec.get("outtarget").getAsString());
                if (spec.get("intarget").equals(spec.get("outtarget")))
                    throw new IllegalArgumentException("Read/write feedback in " + name);
                passes.add(new Pass(spec, library.postProgram(spec.get("name").getAsString())));
                if (!spec.has("auxtargets")) continue;
                for (var auxiliary : spec.getAsJsonArray("auxtargets")) {
                    var aux = auxiliary.getAsJsonObject();
                    String id = aux.get("id").getAsString();
                    if (!isTarget(id)) textures.computeIfAbsent(id, key -> new Sin30Texture(
                            "textures/effect/" + Sin30Resources.name(key) + ".png",
                            aux.has("bilinear") && aux.get("bilinear").getAsBoolean()));
                }
            }
        } catch (RuntimeException e) { close(); throw e; }
    }

    private boolean isTarget(String id) { return id.equals("minecraft:main") || targets.containsKey(id); }
    private void requireTarget(String id) {
        if (!isTarget(id)) throw new IllegalArgumentException("Unknown target: " + id);
    }

    public void resize(int width, int height) {
        if (closed) throw new IllegalStateException("Closed post chain");
        if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid chain size");
        if (this.width == width && this.height == height) return;
        for (var entry : targets.values()) {
            var spec = entry.spec();
            float scale = spec.has("scale") ? spec.get("scale").getAsFloat() : 1;
            int w = spec.has("width") ? spec.get("width").getAsInt() : Math.max(1, (int) (width * scale));
            int h = spec.has("height") ? spec.get("height").getAsInt() : Math.max(1, (int) (height * scale));
            entry.buffer().resize(w, h);
        }
        this.width = width; this.height = height;
    }

    /** Borrowed target: capture entity silhouettes here before process(), as GlowESP does upstream. */
    public Sin30Framebuffer target(String name) {
        var entry = targets.get(name);
        if (entry == null) throw new IllegalArgumentException("Unknown owned target: " + name);
        return entry.buffer();
    }

    public void uniform(String program, String uniform, float... values) {
        overrides.computeIfAbsent(program, k -> new LinkedHashMap<>()).put(uniform, values.clone());
    }

    public void resetHistory() { targets.values().forEach(t -> t.buffer().clear()); }

    private Surface resolve(String name, Surface main) {
        return name.equals("minecraft:main") ? main : target(name).surface();
    }

    public void process(Surface main, float seconds) {
        resize(main.width(), main.height());
        try (var state = new Sin30GlState()) {
            Sin30GlState.prepare();
            for (var pass : passes) {
                var spec = pass.spec();
                var program = pass.program();
                Surface input = resolve(spec.get("intarget").getAsString(), main);
                Surface output = resolve(spec.get("outtarget").getAsString(), main);
                output.bind();
                glClearColor(0, 0, 0, 0);
                glClear(GL_COLOR_BUFFER_BIT);
                program.bind();
                program.defaults();
                program.uniform("ProjMat", new Matrix4f().setOrtho(0, output.width(), output.height(), 0, -1, 1).get(new float[16]));
                program.uniform("InSize", input.width(), input.height());
                program.uniform("OutSize", output.width(), output.height());
                program.uniform("ScreenSize", width, height);
                program.uniform("Time", (seconds % 20) / 20);
                Sin30GlState.texture(0, input.texture());
                program.integer("DiffuseSampler", 0);
                int unit = 1;
                if (spec.has("auxtargets")) for (var auxiliary : spec.getAsJsonArray("auxtargets")) {
                    var aux = auxiliary.getAsJsonObject();
                    String id = aux.get("id").getAsString();
                    int texture, w, h;
                    if (isTarget(id)) {
                        Surface surface = resolve(id, main);
                        if (surface.texture() == output.texture()) throw new IllegalStateException("Auxiliary reads output: " + id);
                        texture = surface.texture(); w = surface.width(); h = surface.height();
                    } else {
                        Sin30Texture resource = textures.get(id);
                        texture = resource.id; w = resource.width; h = resource.height;
                    }
                    Sin30GlState.texture(unit, texture);
                    program.integer(aux.get("name").getAsString(), unit);
                    program.uniform("AuxSize" + (unit - 1), w, h);
                    unit++;
                }
                if (spec.has("uniforms")) for (var element : spec.getAsJsonArray("uniforms")) {
                    var u = element.getAsJsonObject();
                    var values = u.getAsJsonArray("values");
                    float[] data = new float[values.size()];
                    for (int i = 0; i < data.length; i++) data[i] = values.get(i).getAsFloat();
                    program.uniform(u.get("name").getAsString(), data);
                }
                overrides.getOrDefault(program.name(), Map.of()).forEach(program::uniform);
                applyBlend(program.definition());
                library.mesh().quad(0, 0, output.width(), output.height());
            }
        }
    }

    private static int blendFactor(String name) {
        return switch (name) {
            case "one" -> GL_ONE;
            case "zero" -> GL_ZERO;
            case "srcalpha" -> GL_SRC_ALPHA;
            case "1-srcalpha" -> GL_ONE_MINUS_SRC_ALPHA;
            case "dstalpha" -> GL_DST_ALPHA;
            case "1-dstalpha" -> GL_ONE_MINUS_DST_ALPHA;
            case "srccolor" -> GL_SRC_COLOR;
            case "1-srccolor" -> GL_ONE_MINUS_SRC_COLOR;
            case "dstcolor" -> GL_DST_COLOR;
            case "1-dstcolor" -> GL_ONE_MINUS_DST_COLOR;
            default -> throw new IllegalArgumentException("Blend factor: " + name);
        };
    }

    private static void applyBlend(JsonObject definition) {
        if (!definition.has("blend")) { glDisable(GL_BLEND); return; }
        var blend = definition.getAsJsonObject("blend");
        glEnable(GL_BLEND);
        glBlendEquation(switch (blend.get("func").getAsString()) {
            case "add" -> GL_FUNC_ADD;
            case "subtract" -> GL_FUNC_SUBTRACT;
            case "reversesubtract" -> GL_FUNC_REVERSE_SUBTRACT;
            case "min" -> GL_MIN;
            case "max" -> GL_MAX;
            default -> throw new IllegalArgumentException("Blend equation");
        });
        int src = blendFactor(blend.get("srcrgb").getAsString());
        int dst = blendFactor(blend.get("dstrgb").getAsString());
        glBlendFuncSeparate(src, dst, blend.has("srcalpha") ? blendFactor(blend.get("srcalpha").getAsString()) : src,
                blend.has("dstalpha") ? blendFactor(blend.get("dstalpha").getAsString()) : dst);
    }

    @Override public void close() {
        targets.values().forEach(t -> t.buffer().close());
        textures.values().forEach(Sin30Texture::close);
        targets.clear(); textures.clear(); passes.clear();
        closed = true;
    }
}
