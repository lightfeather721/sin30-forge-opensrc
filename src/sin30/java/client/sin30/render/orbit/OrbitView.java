package client.sin30.render.orbit;

import client.sin30.render.orbit.OrbitMotion.Point;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Shares world-space history across the game's separate world and first-person projections. */
public final class OrbitView {
    public static final float HAND_SIZE_SCALE = .28f;
    private final Matrix4f worldView = new Matrix4f(), worldProjection = new Matrix4f();
    private final Matrix4f worldClip = new Matrix4f(), inverseWorld = new Matrix4f();
    private final Matrix4f handProjection = new Matrix4f(), inverseHand = new Matrix4f();
    private final Matrix4f inverseBlade = new Matrix4f(), worldToHand = new Matrix4f();
    private final Matrix4f bladeModel = new Matrix4f(), bladeToWorld = new Matrix4f();
    private final Vector3f work = new Vector3f();
    private final Vector3f scaleX = new Vector3f(), scaleY = new Vector3f(), scaleZ = new Vector3f();
    private Point camera = new Point(0, 0, 0);
    private Point lastBladeCamera = camera;
    private double eyeToModelScale;
    private boolean worldReady, handReady;

    public void reset() { worldReady = handReady = false; }
    public void forgetHand() { handReady = false; }

    public boolean world(Matrix4f view, Matrix4f projection, Point eye) {
        camera = eye;
        worldView.set(view);
        worldProjection.set(projection);
        worldClip.set(projection).mul(view);
        worldReady = invert(worldClip, inverseWorld);
        return worldReady;
    }

    public boolean blade(Matrix4f model, Matrix4f projection) {
        bladeModel.set(model);
        handProjection.set(projection);
        handReady = worldReady && invert(projection, inverseHand) && invert(model, inverseBlade);
        if (handReady) {
            // Upper bound on eye-to-model stretch, exact for uniform scale even while swinging.
            inverseBlade.transformDirection(scaleX.set(1, 0, 0));
            inverseBlade.transformDirection(scaleY.set(0, 1, 0));
            inverseBlade.transformDirection(scaleZ.set(0, 0, 1));
            double xy = Math.abs(scaleX.dot(scaleY)), xz = Math.abs(scaleX.dot(scaleZ)), yz = Math.abs(scaleY.dot(scaleZ));
            eyeToModelScale = Math.sqrt(Math.max(scaleX.lengthSquared() + xy + xz,
                    Math.max(scaleY.lengthSquared() + xy + yz, scaleZ.lengthSquared() + xz + yz)));
            updateBladeWorld();
        }
        return handReady;
    }

    private static boolean invert(Matrix4f matrix, Matrix4f result) {
        float determinant = matrix.determinant();
        return Float.isFinite(determinant) && Math.abs(determinant) > 1e-10f && matrix.invert(result).isFinite();
    }

    public double glowInModel(double eyeRadius) { return eyeRadius * eyeToModelScale; }

    private void updateBladeWorld() {
        bladeToWorld.set(inverseWorld).mul(handProjection).mul(bladeModel);
        lastBladeCamera = camera;
    }

    public Point bladeWorld(Point local) {
        work.set((float) local.x(), (float) local.y(), (float) local.z());
        bladeToWorld.transformProject(work);
        return new Point(lastBladeCamera.x() + work.x, lastBladeCamera.y() + work.y, lastBladeCamera.z() + work.z);
    }

    public boolean swordHomes(Point[] out, BladeOrbit orbit, double seconds, double speed, double radius) {
        if (!worldReady || !handReady) return false;
        updateBladeWorld();
        for (int i = 0; i < OrbitMotion.COUNT; i++) {
            out[i] = bladeWorld(orbit.at(i, seconds, speed, radius));
            if (!work.isFinite()) return false;
        }
        return true;
    }

    public double handWorldSize(double size) {
        return size * HAND_SIZE_SCALE * Math.abs(handProjection.m00() / worldProjection.m00());
    }

    public Matrix4f toEye(boolean hand) {
        return hand ? worldToHand.set(inverseHand).mul(worldClip) : worldView;
    }
    public Matrix4f projection(boolean hand) { return hand ? handProjection : worldProjection; }
    public void project(Matrix4f toEye, Point point, Vector3f eye) {
        // Subtract in double precision before converting coordinates at the edge of the world.
        eye.set((float) (point.x() - camera.x()), (float) (point.y() - camera.y()), (float) (point.z() - camera.z()));
        toEye.transformProject(eye);
    }
}
