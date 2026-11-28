package client.sin30.render.orbit;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/** Camera-independent positions and trail samples, shared by the world and held-item passes. */
public final class OrbitMotion {
    public static final int COUNT = 3;
    public static final int MAX_SAMPLES = 160;
    public static final long STALE_NS = 250_000_000L;
    private static final long FLIGHT_NS = 320_000_000L;
    private static final long SAMPLE_NS = 8_333_333L;
    private static final double PHASE = 2 * Math.PI / COUNT;

    public record Point(double x, double y, double z) {
        public Point add(Point offset) { return new Point(x + offset.x, y + offset.y, z + offset.z); }
        public Point subtract(Point other) { return new Point(x - other.x, y - other.y, z - other.z); }
        public Point scale(double factor) { return new Point(x * factor, y * factor, z * factor); }
        public double lengthSquared() { return x * x + y * y + z * z; }
        public double dot(Point other) { return x * other.x + y * other.y + z * other.z; }
        public Point cross(Point other) {
            return new Point(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x);
        }
        public Point lerp(Point end, double t) {
            return new Point(x + (end.x - x) * t, y + (end.y - y) * t, z + (end.z - z) * t);
        }
    }

    public record Sample(Point point, long time, boolean onTarget) {}
    @FunctionalInterface public interface TrailPath { Point at(int particle, long time); }
    private static final Point ZERO = new Point(0, 0, 0);
    private final Point[] heads = new Point[COUNT], before = new Point[COUNT], launch = new Point[COUNT];
    private final Point[] velocity = new Point[COUNT], launchVelocity = new Point[COUNT];
    private final java.util.List<Deque<Sample>> trails =
            java.util.List.of(new ArrayDeque<>(), new ArrayDeque<>(), new ArrayDeque<>());
    private long destination, changed, lastTime, sampled;
    // While holding the sword, newer samples use hand depth. A departure puts all existing history in the scene.
    private long worldTrailThrough = Long.MIN_VALUE;
    private TargetOrbit targetFrame;

    public Point head(int particle) { return heads[particle]; }
    public Iterable<Sample> trail(int particle) { return trails.get(particle); }
    public boolean inHandPass(Sample sample) { return sample.time > worldTrailThrough; }
    public boolean hasReturnTrail() {
        Sample oldest = trails.get(0).peekFirst();
        return oldest != null && !inHandPass(oldest);
    }
    public boolean settledAt(long key, long now) {
        return heads[0] != null && destination == key && now - changed >= FLIGHT_NS;
    }
    public double progress(long now) {
        return Math.max(0, Math.min(1, (now - changed) / (double) FLIGHT_NS));
    }
    public double progressTo(long key, long now) {
        if (heads[0] == null) return 1;
        return destination == key ? progress(now) : 0;
    }
    public void clear() {
        Arrays.fill(heads, null);
        trails.forEach(Deque::clear);
        worldTrailThrough = Long.MIN_VALUE;
        targetFrame = null;
    }

    public static Point aroundPlayer(int i, double seconds, double speed, double radius, double height) {
        double phase = seconds * 2.8 * speed + i * PHASE;
        return new Point(radius * Math.cos(phase), height * (.53 + .36 * Math.sin(phase + i * .48)),
                radius * Math.sin(phase));
    }

    /** Both lobes meet at the model's center. The model's depth determines which parts are visible. */
    public static Point attackTrack(int i, double seconds, double speed) {
        double phase = seconds * 3.8 * speed + i * PHASE;
        double rise = Math.sin(phase), sweep = .72 * Math.sin(phase * 2);
        double angle = seconds * .28 + i * .8;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new Point(rise * cos - sweep * sin, rise, rise * sin + sweep * cos);
    }

    public static Point aroundTarget(int i, double seconds, double speed, double radius, double height) {
        return targetOffset(attackTrack(i, seconds, speed), radius, height);
    }

    static Point targetOffset(Point track, double radius, double height) {
        return new Point(radius * track.x, height * (.5 + .37 * track.y), radius * track.z);
    }

    private void releaseTarget() {
        if (targetFrame == null) return;
        for (Deque<Sample> trail : trails) {
            for (int n = trail.size(); n > 0; n--) {
                Sample sample = trail.removeFirst();
                if (sample.onTarget()) sample = new Sample(targetFrame.place(sample.point), sample.time, false);
                trail.addLast(sample);
            }
        }
        targetFrame = null;
    }

    public Point worldPoint(Sample sample) {
        return sample.onTarget() ? targetFrame.place(sample.point) : sample.point;
    }
    public boolean followsTarget() { return targetFrame != null; }

    public void update(long now, long key, Point[] desired, double lifetime) {
        releaseTarget();
        sampleMotion(now, key, desired, lifetime, null);
        worldTrailThrough = sampled;
    }

    /** Sample between successive displayed world-space heads so a swing leaves a trail behind it. */
    public void updateHand(long now, long key, Point[] worldHeads, double lifetime) {
        releaseTarget();
        sampleMotion(now, key, worldHeads, lifetime, null);
    }

    /** Settled target samples follow the current pose and size, including movement between frames. */
    public void updateTarget(long now, long key, Point[] desired, double lifetime, TargetOrbit target, TrailPath track) {
        if (destination != key) releaseTarget();
        targetFrame = target;
        sampleMotion(now, key, desired, lifetime, track);
        worldTrailThrough = sampled;
    }

    private void sampleMotion(long now, long key, Point[] desired, double lifetime, TrailPath targetTrack) {
        boolean first = heads[0] == null;
        if (first) {
            destination = key;
            changed = now - FLIGHT_NS;
            System.arraycopy(desired, 0, heads, 0, COUNT);
            System.arraycopy(desired, 0, launch, 0, COUNT);
            Arrays.fill(velocity, ZERO);
            Arrays.fill(launchVelocity, ZERO);
        } else if (destination != key) {
            destination = key;
            changed = now;
            System.arraycopy(heads, 0, launch, 0, COUNT);
            System.arraycopy(velocity, 0, launchVelocity, 0, COUNT);
        }
        System.arraycopy(heads, 0, before, 0, COUNT);
        long delta = now - lastTime;
        double t = progress(now), blend = t * t * (3 - 2 * t), carry = .32 * t * (1 - t) * (1 - t);
        for (int i = 0; i < COUNT; i++) {
            heads[i] = t == 1 ? desired[i] : launch[i].lerp(desired[i], blend).add(launchVelocity[i].scale(carry));
            if (!first && delta > 0 && delta < STALE_NS) {
                velocity[i] = heads[i].subtract(before[i]).scale(1e9 / delta);
            }
        }
        if (first || delta > STALE_NS || delta < 0) {
            trails.forEach(Deque::clear);
            Arrays.fill(velocity, ZERO);
            worldTrailThrough = Long.MIN_VALUE;
            sampled = now - SAMPLE_NS;
            delta = 0;
        }
        for (long stamp = sampled + SAMPLE_NS; stamp <= now; stamp += SAMPLE_NS) {
            double fraction = delta == 0 ? 1 : Math.max(0, Math.min(1, 1 - (now - stamp) / (double) delta));
            for (int i = 0; i < COUNT; i++) {
                Point point = targetTrack == null ? before[i].lerp(heads[i], fraction) : targetTrack.at(i, stamp);
                trails.get(i).addLast(new Sample(point, stamp, targetTrack != null));
            }
            sampled = stamp;
        }
        long cutoff = now - (long) (lifetime * 1e9);
        for (Deque<Sample> trail : trails) {
            while (!trail.isEmpty() && (trail.getFirst().time < cutoff || trail.size() > MAX_SAMPLES)) {
                trail.removeFirst();
            }
        }
        lastTime = now;
    }

}
