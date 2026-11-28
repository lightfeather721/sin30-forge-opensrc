package client.sin30.render.sin30;

import client.sin30.render.orbit.OrbitMotion;
import client.sin30.render.orbit.OrbitMotion.Sample;
import client.sin30.render.orbit.OrbitView;
import java.nio.FloatBuffer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL33.*;

/** Three nested ribbons and three billboard layers per particle, submitted in one additive draw. */
public final class OrbitParticleRenderer implements AutoCloseable {
    public enum Pass { WORLD, HAND, RETURN_TAIL }
    private static final float HALO_WIDTH = 2.9f;
    private static final int SAMPLES = OrbitMotion.MAX_SAMPLES + 1; // Include the live head.
    private static final int MAX_VERTICES = OrbitMotion.COUNT * 3 * (2 * SAMPLES + 4 + 4 + 2);
    private static final Matrix4f IDENTITY = new Matrix4f();
    private final Sin30Render render = new Sin30Render();
    private final FloatBuffer vertices = BufferUtils.createFloatBuffer(MAX_VERTICES * Sin30Mesh.FLOATS_PER_VERTEX);
    private final float[] x = new float[SAMPLES], y = new float[SAMPLES], z = new float[SAMPLES];
    private final float[] sideX = new float[SAMPLES], sideY = new float[SAMPLES], opacity = new float[SAMPLES];
    private final Vector3f eye = new Vector3f();
    private Sin30Texture glow;
    private Sin30Mesh mesh;
    private boolean join;

    public static double worldGlowRadius(double size) { return HALO_WIDTH * size * Math.sqrt(2); }
    public static double handGlowRadius(double size) { return worldGlowRadius(size * OrbitView.HAND_SIZE_SCALE); }

    public void draw(OrbitView view, OrbitMotion motion, Pass pass, long now, double life, double size,
                     int argb, float fade) {
        float alpha = fade * ((argb >>> 24) / 255f);
        if (motion.head(0) == null || alpha <= 0) return;
        boolean hand = pass == Pass.HAND;
        float radius = (float) (hand ? size * OrbitView.HAND_SIZE_SCALE : size);
        int pale = pale(argb);
        Matrix4f toEye = view.toEye(hand);
        vertices.clear();
        for (int i = 0; i < OrbitMotion.COUNT; i++) {
            int count = 0, attachedStart = -1;
            for (Sample sample : motion.trail(i)) {
                if (pass != Pass.WORLD && motion.inHandPass(sample) != hand) continue;
                if (sample.onTarget() && attachedStart < 0) attachedStart = count;
                double remaining = Math.max(0, Math.min(1, 1 - (now - sample.time()) / (life * 1e9)));
                view.project(toEye, motion.worldPoint(sample), eye);
                if (sample(count, remaining)) count++;
            }
            if (pass == Pass.RETURN_TAIL) {
                if (count < 2) continue;
            } else {
                if (motion.followsTarget() && attachedStart < 0) attachedStart = count;
                view.project(toEye, motion.head(i), eye);
                if (!sample(count, 1)) continue;
                count++;
            }
            // A moving target must not pull a diagonal strip out of the older world-space flight trail.
            if (attachedStart > 0) ribbons(0, attachedStart, radius, argb, pale, alpha);
            ribbons(Math.max(0, attachedStart), count, radius, argb, pale, alpha);
            if (pass == Pass.RETURN_TAIL) continue;
            head(count - 1, radius * HALO_WIDTH, argb, alpha * .58f);
            head(count - 1, radius * 1.15f, pale, alpha * .95f);
            head(count - 1, radius * .48f, 0xffffff, alpha);
        }
        if (vertices.position() == 0) return;
        vertices.flip();
        if (glow == null) glow = new Sin30Texture("textures/orbit/glow.png", true);
        if (mesh == null) mesh = render.createMesh();
        render.geometry("sin30_orbit", IDENTITY, view.projection(hand), program -> {
            Sin30GlState.texture(0, glow.id);
            program.integer("Glow", 0);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ONE, GL_ONE);
            glDisable(GL_CULL_FACE);
            glDepthMask(false);
            glDepthFunc(GL_LEQUAL);
            glEnable(GL_DEPTH_TEST);
        }, () -> mesh.draw(GL_TRIANGLE_STRIP, vertices));
    }

    private boolean sample(int index, double remaining) {
        if (!eye.isFinite()) return false;
        x[index] = eye.x; y[index] = eye.y; z[index] = eye.z;
        sideX[index] = (float) Math.pow(remaining, .8);
        opacity[index] = (float) (remaining * remaining);
        return true;
    }

    private void ribbons(int start, int end, float radius, int rgb, int pale, float alpha) {
        if (end - start < 2) return;
        for (int j = start; j < end; j++) {
            int ahead = Math.min(j + 1, end - 1), behind = Math.max(j - 1, start);
            float dx = x[ahead] - x[behind], dy = y[ahead] - y[behind];
            float length = (float) Math.hypot(dx, dy), taper = sideX[j];
            sideX[j] = length > 1e-8f ? -dy * taper / length : taper;
            sideY[j] = length > 1e-8f ? dx * taper / length : 0;
        }
        ribbon(start, end, radius * 2.4f, rgb, alpha * .18f);
        ribbon(start, end, radius * .9f, pale, alpha * .70f);
        ribbon(start, end, radius * .20f, 0xffffff, alpha * .85f);
    }

    private void ribbon(int start, int end, float width, int rgb, float alpha) {
        join = vertices.position() != 0;
        for (int j = start; j < end; j++) {
            float dx = sideX[j] * width, dy = sideY[j] * width, a = alpha * opacity[j];
            vertex(x[j] - dx, y[j] - dy, z[j], 0, .5f, rgb, a);
            vertex(x[j] + dx, y[j] + dy, z[j], 1, .5f, rgb, a);
        }
    }

    private void head(int i, float radius, int rgb, float alpha) {
        join = vertices.position() != 0;
        vertex(x[i] - radius, y[i] - radius, z[i], 0, 0, rgb, alpha);
        vertex(x[i] - radius, y[i] + radius, z[i], 0, 1, rgb, alpha);
        vertex(x[i] + radius, y[i] - radius, z[i], 1, 0, rgb, alpha);
        vertex(x[i] + radius, y[i] + radius, z[i], 1, 1, rgb, alpha);
    }

    private void vertex(float px, float py, float pz, float u, float v, int rgb, float alpha) {
        // A repeated endpoint on each side joins strips without drawing a bridge between wisps.
        boolean first = join;
        if (first) repeatLast();
        vertices.put(px).put(py).put(pz).put(1);
        vertices.put(((rgb >> 16) & 255) / 255f).put(((rgb >> 8) & 255) / 255f).put((rgb & 255) / 255f).put(alpha);
        vertices.put(u).put(v).put(0).put(0).put(1).put(0).put(0);
        if (first) { repeatLast(); join = false; }
    }

    private void repeatLast() {
        int start = vertices.position() - Sin30Mesh.FLOATS_PER_VERTEX;
        for (int j = 0; j < Sin30Mesh.FLOATS_PER_VERTEX; j++) vertices.put(vertices.get(start + j));
    }

    private static int pale(int rgb) {
        int r = (rgb >>> 16) & 255, g = (rgb >>> 8) & 255, b = rgb & 255;
        return (int) (r + (255 - r) * .45) << 16 | (int) (g + (255 - g) * .45) << 8 | (int) (b + (255 - b) * .45);
    }

    @Override public void close() {
        if (mesh != null) { mesh.close(); mesh = null; }
        if (glow != null) { glow.close(); glow = null; }
        render.close();
    }
}
