package client.sin30.render.orbit;

import client.sin30.render.orbit.OrbitMotion.Point;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Fits the shared attack track to the displayed item in centered model coordinates. */
public final class BladeOrbit {
    private static final Point DIAGONAL = new Point(Math.sqrt(.5), Math.sqrt(.5), 0);
    private static final double STATION = .655, SWEEP = .12;
    private static final double[] CUTS = {0, .40, .52, .84, 1};
    private record Section(double width, double depth) {}
    public static final BladeOrbit GENERATED = new BladeOrbit(DIAGONAL.scale(.22), DIAGONAL, 1.41,
            List.of(new Section(.36, .032), new Section(.22, .032), new Section(.14, .032), new Section(.14, .032)));
    private final Point center, axis, side, normal;
    private final double length;
    private final List<Section> sections;

    private BladeOrbit(Point center, Point axis, double length, List<Section> sections) {
        this.center = center;
        this.axis = axis;
        this.length = length;
        this.sections = sections;
        side = sideOf(axis);
        normal = axis.cross(side);
    }

    /** Fit once per baked model. Generated items supply their silhouette edges, not the transparent sprite corners. */
    public static BladeOrbit fit(List<Point[]> quads) {
        var vertices = new LinkedHashSet<Point>();
        for (Point[] quad : quads) java.util.Collections.addAll(vertices, quad);
        if (vertices.size() < 4) return GENERATED;
        Point sum = new Point(0, 0, 0);
        for (Point p : vertices) sum = sum.add(p);
        Point origin = sum.scale(1.0 / vertices.size());
        Point direction = DIAGONAL;
        double xx = 0, yy = 0, zz = 0, xy = 0, xz = 0, yz = 0, farthest = 0;
        for (Point p : vertices) {
            Point d = p.subtract(origin);
            if (d.lengthSquared() > farthest) { farthest = d.lengthSquared(); direction = d; }
            xx += d.x() * d.x(); yy += d.y() * d.y(); zz += d.z() * d.z();
            xy += d.x() * d.y(); xz += d.x() * d.z(); yz += d.y() * d.z();
        }
        // Principal axis of the mesh. Starting at a model vertex also handles blades aligned along Z.
        for (int iteration = 0; iteration < 12; iteration++) {
            Point d = new Point(xx * direction.x() + xy * direction.y() + xz * direction.z(),
                    xy * direction.x() + yy * direction.y() + yz * direction.z(),
                    xz * direction.x() + yz * direction.y() + zz * direction.z());
            if (!(d.lengthSquared() > 1e-16)) return GENERATED;
            direction = unit(d);
        }
        double signAxis = Math.abs(direction.y()) > .25 ? direction.y()
                : Math.abs(direction.x()) > .25 ? direction.x() : direction.z();
        if (signAxis < 0) direction = direction.scale(-1);
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (Point p : vertices) {
            double station = p.subtract(origin).dot(direction);
            lo = Math.min(lo, station); hi = Math.max(hi, station);
        }
        double length = hi - lo;
        if (!(length > 1e-5) || !Double.isFinite(length)) return GENERATED;
        Point side = sideOf(direction), normal = direction.cross(side);
        List<Section> sections = new ArrayList<>(CUTS.length - 1);
        for (int i = 1; i < CUTS.length; i++) {
            sections.add(measure(quads, origin, direction, side, normal, lo + CUTS[i-1] * length, lo + CUTS[i] * length));
        }
        return new BladeOrbit(origin.add(direction.scale(lo + STATION * length)), direction, length, sections);
    }

    private static Section measure(List<Point[]> quads, Point origin, Point axis, Point side, Point normal,
                                   double start, double end) {
        double width = 0, depth = 0;
        for (Point[] quad : quads) {
            for (int i = 0; i < quad.length; i++) {
                Point a = quad[i].subtract(origin), b = quad[(i + 1) % quad.length].subtract(origin);
                double ta = a.dot(axis), tb = b.dot(axis);
                if (Math.max(ta, tb) < start || Math.min(ta, tb) > end) continue;
                double first = 0, last = 1;
                if (Math.abs(tb - ta) > 1e-12) {
                    first = Math.max(0, Math.min(1, (start - ta) / (tb - ta)));
                    last = Math.max(0, Math.min(1, (end - ta) / (tb - ta)));
                }
                Point p = a.lerp(b, first), q = a.lerp(b, last);
                width = Math.max(width, Math.max(Math.abs(p.dot(side)), Math.abs(q.dot(side))));
                depth = Math.max(depth, Math.max(Math.abs(p.dot(normal)), Math.abs(q.dot(normal))));
            }
        }
        return new Section(width, depth);
    }

    private static Point unit(Point p) { return p.scale(1 / Math.sqrt(p.lengthSquared())); }
    private static Point sideOf(Point axis) {
        Point ref = Math.abs(axis.z()) < .9 ? new Point(0, 0, 1) : new Point(0, 1, 0);
        return unit(axis.cross(ref));
    }

    public double radius(double heldRadius, double glowInModelUnits) {
        double needed = 0;
        for (int i = 0; i < sections.size(); i++) {
            double axialGap = length * Math.max(0,
                    Math.max(STATION - SWEEP - CUTS[i + 1], CUTS[i] - STATION - SWEEP));
            if (axialGap > glowInModelUnits) continue;
            Section section = sections.get(i);
            double planarGlow = Math.sqrt(Math.max(0, glowInModelUnits * glowInModelUnits - axialGap * axialGap));
            needed = Math.max(needed, Math.hypot(section.width, section.depth) + planarGlow);
        }
        return needed + length * .07 * (heldRadius / .8);
    }

    public Point at(int i, double seconds, double speed, double radius) {
        Point track = OrbitMotion.attackTrack(i, seconds, speed);
        return center.add(axis.scale(SWEEP * length * track.y())).add(side.scale(radius * track.x()))
                .add(normal.scale(radius * track.z()));
    }

}
