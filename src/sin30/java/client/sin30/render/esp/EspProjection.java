package client.sin30.render.esp;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public final class EspProjection {
    private EspProjection() { }
    public static EspLayout.Bounds project(AABB box, Vec3 camera, Matrix4f matrix, int width, int height) {
        Vector4f[] corners = new Vector4f[8];
        for (int i = 0; i < 8; i++) corners[i] = new Vector4f(
                (float)((i & 1) == 0 ? box.minX - camera.x : box.maxX - camera.x),
                (float)((i & 2) == 0 ? box.minY - camera.y : box.maxY - camera.y),
                (float)((i & 4) == 0 ? box.minZ - camera.z : box.maxZ - camera.z), 1).mul(matrix);
        float minX = Float.POSITIVE_INFINITY, minY = minX, maxX = Float.NEGATIVE_INFINITY, maxY = maxX;
        java.util.List<Vector4f> points = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Vector4f a = corners[i];
            if (a.z + a.w >= 0 && a.w > .00001f) points.add(a);
            for (int bit : new int[]{1, 2, 4}) {
                if ((i & bit) != 0) continue;
                Vector4f b = corners[i | bit];
                float da = a.z + a.w, db = b.z + b.w;
                if ((da < 0) != (db < 0)) {
                    Vector4f point = new Vector4f(a).lerp(b, da / (da - db));
                    if (point.w > .00001f) points.add(point);
                }
            }
        }
        for (Vector4f p : points) {
            float x = (p.x / p.w + 1) * width / 2, y = (1 - p.y / p.w) * height / 2;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        }
        if (points.isEmpty() || maxX < 0 || maxY < 0 || minX > width || minY > height) return null;
        minX = Math.max(0, minX); minY = Math.max(0, minY); maxX = Math.min(width, maxX); maxY = Math.min(height, maxY);
        return maxX > minX && maxY > minY ? new EspLayout.Bounds(minX, minY, maxX - minX, maxY - minY) : null;
    }
}
