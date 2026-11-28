package client.sin30.utils.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.Target;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Plans collision-checked airborne waypoints without changing the shared TP sender. */
public final class ClickTeleportPathPlanner {
    public enum Failure { NONE, INVALID_INPUT, START_BLOCKED, TARGET_BLOCKED, OUTSIDE_WORLD, SEARCH_LIMIT, NO_ROUTE }

    public record Result(List<Vec3> waypoints, Failure failure) {
        public Result {
            waypoints = List.copyOf(waypoints);
        }

        public boolean success() {
            return this.failure == Failure.NONE;
        }
    }

    /** Collision boxes are world-space voxel parts; bounds must be fully loaded and permitted. */
    public interface CollisionWorld {
        boolean permits(AABB bounds);
        Iterable<AABB> collisions(AABB bounds);
        PathNavigationRegion navigationRegion();
    }

    private static final double MAX_DISTANCE = 512.0;
    private static final double SWEEP_LENGTH = 4.0;
    private static final int MAX_SWEEPS = 32768;
    private static final int MAX_VISITED = 4096;
    private static final long MAX_PLAN_NANOS = 100_000_000L;
    private static final int SIDE_MARGIN = 16;
    private static final int DOWN_MARGIN = 8;
    private static final int UP_MARGIN = 32;
    private static final int[][] DIRECTIONS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0},
            {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private ClickTeleportPathPlanner() {}

    public static CollisionWorld world(ClientLevel level, Entity player) {
        return new CollisionWorld() {
            @Override
            public boolean permits(AABB bounds) {
                if (bounds.minY < level.getMinBuildHeight() || bounds.maxY > level.getMaxBuildHeight()
                        || bounds.minX < level.getWorldBorder().getMinX()
                        || bounds.maxX > level.getWorldBorder().getMaxX()
                        || bounds.minZ < level.getWorldBorder().getMinZ()
                        || bounds.maxZ > level.getWorldBorder().getMaxZ()) return false;
                // Vanilla also reads neighboring blocks for shapes protruding beyond their cell.
                int minX = Mth.floor(bounds.minX - 1.0) >> 4;
                int maxX = Mth.floor(bounds.maxX + 1.0) >> 4;
                int minZ = Mth.floor(bounds.minZ - 1.0) >> 4;
                int maxZ = Mth.floor(bounds.maxZ + 1.0) >> 4;
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        if (!level.hasChunk(x, z)) return false;
                    }
                }
                return true;
            }

            @Override
            public Iterable<AABB> collisions(AABB bounds) {
                List<AABB> boxes = new ArrayList<>();
                for (VoxelShape shape : level.getBlockCollisions(player, bounds)) boxes.addAll(shape.toAabbs());
                // Empty context conservatively covers position-dependent platforms such as scaffolding.
                for (VoxelShape shape : level.getBlockCollisions(null, bounds)) boxes.addAll(shape.toAabbs());
                for (VoxelShape shape : level.getEntityCollisions(player, bounds)) boxes.addAll(shape.toAabbs());
                return boxes;
            }

            @Override
            public PathNavigationRegion navigationRegion() {
                BlockPos pos = player.blockPosition();
                return new PathNavigationRegion(level, pos, pos);
            }
        };
    }

    /** relativeBody is the complete player box translated so the player's feet are at the origin. */
    public static Result plan(CollisionWorld world, AABB relativeBody, Vec3 from, Vec3 target) {
        if (!valid(world, relativeBody, from, target)) return failed(Failure.INVALID_INPUT);
        if (from.distanceToSqr(target) > MAX_DISTANCE * MAX_DISTANCE) return failed(Failure.SEARCH_LIMIT);
        Checker checker = new Checker(world, relativeBody);
        if (!world.permits(relativeBody.move(from)) || !world.permits(relativeBody.move(target))) {
            return failed(Failure.OUTSIDE_WORLD);
        }
        if (!checker.clear(from, from)) return failed(checker.exhausted ? Failure.SEARCH_LIMIT : Failure.START_BLOCKED);
        if (!checker.clear(target, target)) return failed(checker.exhausted ? Failure.SEARCH_LIMIT : Failure.TARGET_BLOCKED);
        if (checker.clear(from, target)) return new Result(List.of(target), Failure.NONE);

        double baseY = Math.max(from.y, target.y);
        for (int step = 1; step <= UP_MARGIN && !checker.exhausted; step++) {
            Vec3 aboveStart = new Vec3(from.x, baseY + step, from.z);
            Vec3 aboveTarget = new Vec3(target.x, baseY + step, target.z);
            if (checker.clear(from, aboveStart) && checker.clear(aboveStart, aboveTarget)
                    && checker.clear(aboveTarget, target)) {
                return new Result(List.of(aboveStart, aboveTarget, target), Failure.NONE);
            }
        }
        if (checker.exhausted) return failed(Failure.SEARCH_LIMIT);

        PlayerEvaluator evaluator = new PlayerEvaluator(checker, from, target);
        Path path = new PathFinder(evaluator, MAX_VISITED).findPath(world.navigationRegion(), null,
                Set.of(evaluator.goalKey), (float)(from.distanceTo(target) + 2 * SIDE_MARGIN + 2 * UP_MARGIN + 16),
                0, 1.0F);
        if (path == null || !path.canReach()) {
            return failed(checker.exhausted || evaluator.expansions >= MAX_VISITED - 1
                    ? Failure.SEARCH_LIMIT : Failure.NO_ROUTE);
        }
        List<Vec3> points = new ArrayList<>();
        for (int i = 1; i < path.getNodeCount(); i++) points.add(evaluator.point(path.getNode(i)));
        List<Vec3> waypoints = smooth(checker, from, points);
        return checker.exhausted ? failed(Failure.SEARCH_LIMIT) : new Result(waypoints, Failure.NONE);
    }

    public static boolean canTravel(CollisionWorld world, AABB relativeBody, Vec3 from, Vec3 to) {
        return valid(world, relativeBody, from, to) && from.distanceToSqr(to) <= MAX_DISTANCE * MAX_DISTANCE
                && new Checker(world, relativeBody).clear(from, to);
    }

    private static boolean valid(CollisionWorld world, AABB body, Vec3 from, Vec3 to) {
        return world != null && body != null && finite(from) && finite(to)
                && finite(new Vec3(body.minX, body.minY, body.minZ))
                && finite(new Vec3(body.maxX, body.maxY, body.maxZ))
                && body.getXsize() > 0.0 && body.getXsize() <= 8.0
                && body.getYsize() > 0.0 && body.getYsize() <= 16.0
                && body.getZsize() > 0.0 && body.getZsize() <= 8.0;
    }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z)
                && Math.abs(point.x) <= 3.0E7 && Math.abs(point.z) <= 3.0E7 && Math.abs(point.y) <= 3.0E7;
    }

    private static Result failed(Failure failure) {
        return new Result(List.of(), failure);
    }

    private static List<Vec3> smooth(Checker checker, Vec3 from, List<Vec3> points) {
        List<Vec3> result = new ArrayList<>();
        int index = 0;
        while (index < points.size()) {
            int next = index;
            // A fixed look-ahead keeps smoothing bounded even for winding paths.
            for (int candidate = Math.min(points.size() - 1, index + 32); candidate > index; candidate--) {
                if (checker.clear(from, points.get(candidate))) {
                    next = candidate;
                    break;
                }
            }
            from = points.get(next);
            result.add(from);
            index = next + 1;
        }
        return result;
    }

    private static final class Checker {
        private final CollisionWorld world;
        private final AABB body;
        private final long deadline = System.nanoTime() + MAX_PLAN_NANOS;
        private int sweeps;
        private boolean exhausted;

        private Checker(CollisionWorld world, AABB body) {
            this.world = world;
            this.body = body;
        }

        private boolean clear(Vec3 from, Vec3 to) {
            int pieces = Math.max(1, (int)Math.ceil(from.distanceTo(to) / SWEEP_LENGTH));
            Vec3 delta = to.subtract(from);
            Vec3 start = from;
            for (int i = 1; i <= pieces; i++) {
                if (++this.sweeps > MAX_SWEEPS || System.nanoTime() > this.deadline) {
                    this.exhausted = true;
                    return false;
                }
                Vec3 end = i == pieces ? to : from.add(delta.scale((double)i / pieces));
                AABB bounds = this.body.move(start).minmax(this.body.move(end));
                if (!this.world.permits(bounds)) return false;
                for (AABB obstacle : this.world.collisions(bounds)) {
                    if (intersectsSweep(this.body, start, end, obstacle)) return false;
                }
                if (System.nanoTime() > this.deadline) {
                    this.exhausted = true;
                    return false;
                }
                start = end;
            }
            return true;
        }
    }

    /** Continuous slab test against a voxel part expanded by the entire moving body. */
    static boolean intersectsSweep(AABB body, Vec3 from, Vec3 to, AABB obstacle) {
        double entry = Double.NEGATIVE_INFINITY;
        double exit = Double.POSITIVE_INFINITY;
        double[] starts = {from.x, from.y, from.z};
        double[] moves = {to.x - from.x, to.y - from.y, to.z - from.z};
        double[] lows = {obstacle.minX - body.maxX, obstacle.minY - body.maxY, obstacle.minZ - body.maxZ};
        double[] highs = {obstacle.maxX - body.minX, obstacle.maxY - body.minY, obstacle.maxZ - body.minZ};
        for (int axis = 0; axis < 3; axis++) {
            if (moves[axis] == 0.0) {
                if (starts[axis] <= lows[axis] || starts[axis] >= highs[axis]) return false;
            } else {
                double first = (lows[axis] - starts[axis]) / moves[axis];
                double second = (highs[axis] - starts[axis]) / moves[axis];
                entry = Math.max(entry, Math.min(first, second));
                exit = Math.min(exit, Math.max(first, second));
                if (entry >= exit) return false;
            }
        }
        return exit > 0.0 && entry < 1.0;
    }

    private static final class PlayerEvaluator extends NodeEvaluator {
        private final Checker checker;
        private final Vec3 from;
        private final Vec3 target;
        private final List<Double> elevations;
        private final BlockPos min;
        private final BlockPos max;
        private final BlockPos startKey;
        private final BlockPos goalKey;
        private final Map<BlockPos, PathNode> pathNodes = new HashMap<>();
        private int expansions;

        private PlayerEvaluator(Checker checker, Vec3 from, Vec3 target) {
            this.checker = checker;
            this.from = from;
            this.target = target;
            TreeSet<Double> bands = new TreeSet<>();
            bands.add(0.0);
            bands.add(0.5);
            bands.add(from.y - Math.floor(from.y));
            bands.add(target.y - Math.floor(target.y));
            this.elevations = List.copyOf(bands);
            this.min = BlockPos.containing(Math.min(from.x, target.x) - SIDE_MARGIN,
                    Math.floor(Math.min(from.y, target.y) - DOWN_MARGIN) * this.elevations.size(),
                    Math.min(from.z, target.z) - SIDE_MARGIN);
            this.max = BlockPos.containing(Math.max(from.x, target.x) + SIDE_MARGIN,
                    Math.ceil(Math.max(from.y, target.y) + UP_MARGIN) * this.elevations.size()
                            + this.elevations.size() - 1,
                    Math.max(from.z, target.z) + SIDE_MARGIN);
            this.startKey = new BlockPos(this.min.getX() - 2, this.min.getY(), this.min.getZ());
            this.goalKey = new BlockPos(this.max.getX() + 2, this.min.getY(), this.min.getZ());
        }

        @Override
        public void prepare(PathNavigationRegion region, Mob ignored) {
            this.pathNodes.clear();
        }

        @Override
        public void done() {}

        private Vec3 point(Node node) {
            return ((PathPoint)node).point();
        }

        @Override
        protected Node getNode(int x, int y, int z) {
            BlockPos key = new BlockPos(x, y, z);
            return this.pathNodes.computeIfAbsent(key, pos -> {
                Vec3 point = pos.equals(this.startKey) ? this.from : pos.equals(this.goalKey) ? this.target
                        : new Vec3(x + 0.5, Math.floorDiv(y, this.elevations.size())
                                + this.elevations.get(Math.floorMod(y, this.elevations.size())), z + 0.5);
                return new PathNode(pos, point);
            });
        }

        @Override
        public Node getStart() {
            return this.getNode(this.startKey);
        }

        @Override
        public Target getGoal(double x, double y, double z) {
            return new PathTarget(this.goalKey, this.target);
        }

        @Override
        public int getNeighbors(Node[] neighbors, Node node) {
            this.expansions++;
            if (this.checker.exhausted) return 0;
            Vec3 point = this.point(node);
            int count = 0;
            if (point.distanceToSqr(this.target) <= 4.0 && this.checker.clear(point, this.target)) {
                neighbors[count++] = this.getNode(this.goalKey);
            }
            if (node.asBlockPos().equals(this.startKey)) {
                int yIndex = (int)Math.floor(this.from.y) * this.elevations.size()
                        + this.elevations.indexOf(this.from.y - Math.floor(this.from.y));
                BlockPos center = BlockPos.containing(this.from.x, yIndex, this.from.z);
                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            count = this.add(neighbors, count, node, center.offset(x, y, z));
                        }
                    }
                }
            } else {
                for (int[] direction : DIRECTIONS) {
                    count = this.add(neighbors, count, node, node.asBlockPos().offset(
                            direction[0], direction[1], direction[2]));
                }
            }
            return count;
        }

        private int add(Node[] neighbors, int count, Node source, BlockPos key) {
            if (key.getX() < this.min.getX() || key.getX() > this.max.getX()
                    || key.getY() < this.min.getY() || key.getY() > this.max.getY()
                    || key.getZ() < this.min.getZ() || key.getZ() > this.max.getZ()) return count;
            Node next = this.getNode(key);
            if (!next.closed && this.checker.clear(this.point(source), this.point(next))) neighbors[count++] = next;
            return count;
        }

        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z, Mob mob) {
            return BlockPathTypes.OPEN;
        }

        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z) {
            return BlockPathTypes.OPEN;
        }
    }

    private interface PathPoint {
        Vec3 point();
    }

    private static final class PathNode extends Node implements PathPoint {
        private final Vec3 point;

        private PathNode(BlockPos key, Vec3 point) {
            super(key.getX(), key.getY(), key.getZ());
            this.point = point;
            this.type = BlockPathTypes.OPEN;
        }

        @Override
        public Vec3 point() {
            return this.point;
        }

        @Override
        public float distanceTo(Node other) {
            return (float)this.point.distanceTo(((PathPoint)other).point());
        }

        @Override
        public float distanceManhattan(Node other) {
            Vec3 delta = this.point.subtract(((PathPoint)other).point());
            return (float)(Math.abs(delta.x) + Math.abs(delta.y) + Math.abs(delta.z));
        }
    }

    private static final class PathTarget extends Target implements PathPoint {
        private final Vec3 point;

        private PathTarget(BlockPos key, Vec3 point) {
            super(key.getX(), key.getY(), key.getZ());
            this.point = point;
        }

        @Override
        public Vec3 point() {
            return this.point;
        }
    }
}
