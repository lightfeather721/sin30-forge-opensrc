package client.sin30.gui.panel;

import org.joml.Matrix4f;
import org.joml.Vector2d;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Perspective geometry shared by drawing and picking; coordinates stay relative to the camera. */
public final class PanelGuiMath {
    private PanelGuiMath() {}

    public static float ease(float progress) {
        float t = Math.max(0, Math.min(1, progress));
        return .5f - .5f * (float) Math.cos(Math.PI * t);
    }

    public static Matrix4f quad(Vector3f center, float yaw, float pitch, float scale) {
        return new Matrix4f().translation(center).rotateY((float) Math.toRadians(yaw))
                .rotateX((float) Math.toRadians(pitch)).scale(scale);
    }

    /** Intersect an unprojected physical cursor ray with the exact plane submitted to the GPU. */
    public static Vector2d pick(Matrix4f clipFromQuad, double x, double y, int width, int height,
                                float aspect) {
        if (width <= 0 || height <= 0 || aspect <= 0 || !clipFromQuad.isFinite()
                || Math.abs(clipFromQuad.determinant()) < 1e-9f) return null;
        Matrix4f inverse = new Matrix4f(clipFromQuad).invert();
        float nx = (float) (x / width * 2 - 1), ny = (float) (1 - y / height * 2);
        Vector4f near = inverse.transform(new Vector4f(nx, ny, -1, 1));
        Vector4f far = inverse.transform(new Vector4f(nx, ny, 1, 1));
        if (Math.abs(near.w) < 1e-7f || Math.abs(far.w) < 1e-7f) return null;
        near.div(near.w); far.div(far.w);
        float dz = far.z - near.z;
        if (Math.abs(dz) < 1e-7f) return null;
        float t = -near.z / dz;
        if (t < 0) return null;
        double localX = near.x + (far.x - near.x) * t;
        double localY = near.y + (far.y - near.y) * t;
        double px = (localX / aspect + .5) * width, py = (.5 - localY) * height;
        return Double.isFinite(px) && Double.isFinite(py) ? new Vector2d(px, py) : null;
    }
}
