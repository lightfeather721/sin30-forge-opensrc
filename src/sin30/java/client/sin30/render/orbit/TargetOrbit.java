package client.sin30.render.orbit;

import client.sin30.render.orbit.OrbitMotion.Point;

/** Place and scale the two lobes of the attack track on the interpolated entity. */
public record TargetOrbit(Point feet, double height, double radius) {
    public static TargetOrbit fit(Point center, double width, double height, double depth, double spacing) {
        double radius = Math.max(.4, 1.35 * Math.max(width, depth)) * spacing;
        return new TargetOrbit(center.add(new Point(0, -height * .5, 0)), height, radius);
    }

    public Point at(int i, double seconds, double speed) {
        return place(OrbitMotion.attackTrack(i, seconds, speed));
    }

    public Point place(Point track) {
        return feet.add(OrbitMotion.targetOffset(track, radius, height));
    }
}
