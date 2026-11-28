package client.sin30.render.sin30;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import client.sin30.render.sin30.Sin30Framebuffer.Surface;

/** Render-thread-owned entry point. No effects or modules are enabled by creating this library. */
public final class Sin30Render implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final Map<String, Sin30Program> programs = new LinkedHashMap<>();
    private final Map<String, Sin30PostChain> chains = new LinkedHashMap<>();
    private Sin30Mesh mesh;

    void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Sin30 requires its render thread");
    }

    public Sin30Program core(String name) {
        checkThread();
        return programs.computeIfAbsent("core/" + name, key -> Sin30Program.core(name));
    }

    public Sin30Program postProgram(String name) {
        checkThread();
        return programs.computeIfAbsent("program/" + name, key -> Sin30Program.post(name));
    }

    public Sin30PostChain chain(String name) {
        checkThread();
        return chains.computeIfAbsent(name, key -> new Sin30PostChain(this, name));
    }

    Sin30Mesh mesh() {
        checkThread();
        if (mesh == null) mesh = new Sin30Mesh();
        return mesh;
    }

    /** Full-screen core shader pass, with named samplers and caller-supplied effect uniforms. */
    public void pass(String name, Surface output, Map<String, Integer> textures, Consumer<Sin30Program> uniforms) {
        fullscreen(name, output, textures, uniforms, false);
    }

    public void composite(String name, Surface output, Map<String, Integer> textures, Consumer<Sin30Program> uniforms) {
        fullscreen(name, output, textures, uniforms, true);
    }

    private void fullscreen(String name, Surface output, Map<String, Integer> textures, Consumer<Sin30Program> uniforms, boolean blend) {
        checkThread();
        if (textures.containsValue(output.texture())) throw new IllegalArgumentException("Shader reads its output");
        try (var state = new Sin30GlState()) {
            Sin30GlState.prepare();
            output.bind();
            Sin30Program program = core(name);
            program.bind();
            program.matrices(new Matrix4f(), new Matrix4f());
            program.uniform("uResolution", output.width(), output.height());
            int unit = 0;
            for (var entry : textures.entrySet()) {
                Sin30GlState.texture(unit, entry.getValue());
                program.integer(entry.getKey(), unit++);
            }
            uniforms.accept(program);
            if (blend) {
                org.lwjgl.opengl.GL33.glEnable(org.lwjgl.opengl.GL33.GL_BLEND);
                org.lwjgl.opengl.GL33.glBlendEquation(org.lwjgl.opengl.GL33.GL_FUNC_ADD);
                org.lwjgl.opengl.GL33.glBlendFuncSeparate(org.lwjgl.opengl.GL33.GL_SRC_ALPHA,
                        org.lwjgl.opengl.GL33.GL_ONE_MINUS_SRC_ALPHA, org.lwjgl.opengl.GL33.GL_ONE,
                        org.lwjgl.opengl.GL33.GL_ONE_MINUS_SRC_ALPHA);
            }
            mesh().quad(-1, -1, 1, 1);
        }
    }

    /** Geometry pass for chams, glint, sky, shapes, wings and hand masks. */
    public void geometry(String name, Matrix4f modelView, Matrix4f projection, Consumer<Sin30Program> uniforms, Runnable draw) {
        checkThread();
        try (var state = new Sin30GlState()) {
            var program = core(name);
            program.bind();
            program.matrices(modelView, projection);
            uniforms.accept(program);
            draw.run();
        }
    }

    public Sin30Mesh createMesh() { checkThread(); return new Sin30Mesh(); }

    public void resetHistory() { checkThread(); chains.values().forEach(Sin30PostChain::resetHistory); }

    /** Call on resource reload/unload while the context is current; the library is reusable. */
    @Override public void close() {
        checkThread();
        chains.values().forEach(Sin30PostChain::close);
        programs.values().forEach(Sin30Program::close);
        if (mesh != null) mesh.close();
        chains.clear(); programs.clear(); mesh = null;
    }
}
