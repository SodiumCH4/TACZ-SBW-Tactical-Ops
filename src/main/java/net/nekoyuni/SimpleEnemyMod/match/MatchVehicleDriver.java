package net.nekoyuni.SimpleEnemyMod.match;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

final class MatchVehicleDriver {
    private static final Logger LOGGER = LoggerFactory.getLogger(MatchVehicleDriver.class);
    private static final TagKey<Block> ROAD_SURFACES = TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK,
            new ResourceLocation(SimpleEnemyMod.MODID, "vehicle_roads"));
    private static final int SEARCH_RADIUS = 48;
    private static final int MAX_SEARCH_NODES = 600;
    private static final int REPATH_TICKS = 60;
    private static final int GRID_STEP = 2;
    private static final double ROAD_COST = 2.5D;
    private static final double NARROW_ROUTE_COST = 2.0D;
    private static final double STANDOFF_STOP_RANGE = 48.0D;
    private static final double CUSTOM_ROUTE_ENTRY_RANGE = 64.0D;
    private static final double FRIENDLY_CLEARANCE_DISTANCE = 8.0D;
    private static final int[] STANDOFF_RADII = {32, 42, 52};
    private static final int[] DIRECTION_X = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] DIRECTION_Z = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final short LEFT = 1;
    private static final short RIGHT = 2;
    private static final short FORWARD = 4;
    private static final short STOP = 0;
    private static final Map<UUID, DriveState> DRIVERS = new HashMap<>();
    private static final Map<UUID, Short> LAST_INPUTS = new HashMap<>();
    private static final Map<Class<?>, Method> INPUT_METHODS = new HashMap<>();
    private static final Set<String> INPUT_ERRORS = new HashSet<>();

    private MatchVehicleDriver() {
    }

    static void tick(Entity vehicle, @Nullable Entity target,
                     Map<String, MatchSetupData.VehiclePath> customRoutes) {
        if (!(vehicle.level() instanceof ServerLevel level)) {
            forget(vehicle);
            return;
        }

        DriveState state = DRIVERS.computeIfAbsent(vehicle.getUUID(), ignored -> new DriveState());
        String engine = engineType(vehicle);
        if (!"TRACK".equals(engine) && !"WHEEL".equals(engine)) {
            state.path = List.of();
            state.targetId = null;
            clearCustomRoute(state);
            applyInput(vehicle, STOP);
            return;
        }
        state.tracked = "TRACK".equals(engine);

        long now = level.getGameTime();

        if (target == null || !target.isAlive()) {
            state.targetId = null;
            state.path = List.of();
            state.plannedTarget = null;
            if (state.customRouteName == null && !state.routeCompletedWithoutTarget) {
                RouteSelection selection = selectCustomRoute(vehicle, null, customRoutes);
                if (selection != null) {
                    state.customRouteName = selection.name();
                    state.customRoute = selection.points();
                    state.customRouteIndex = 0;
                    state.stuckTicks = 0;
                }
            }
            if (state.customRouteName != null) {
                followCustomRouteWithoutTarget(level, vehicle, state);
            } else {
                applyInput(vehicle, STOP);
                updateProgress(state, vehicle, false);
            }
            return;
        }

        boolean targetChanged = !target.getUUID().equals(state.targetId);
        if (targetChanged) {
            state.completedCustomRouteTarget = null;
            state.routeCompletedWithoutTarget = false;
            clearCustomRoute(state);
            state.targetId = target.getUUID();
        }
        boolean visible = hasLineOfSight(vehicle, target);
        double targetDistance = vehicle.distanceTo(target);

        boolean targetMoved = state.plannedTarget != null
                && state.plannedTarget.distanceToSqr(target.position()) > 64.0D;
        if (state.customRouteName == null && !state.routeCompletedWithoutTarget
                && !target.getUUID().equals(state.completedCustomRouteTarget)) {
            RouteSelection selection = selectCustomRoute(vehicle, target, customRoutes);
            if (selection != null) {
                state.customRouteName = selection.name();
                state.customRoute = selection.points();
                state.customRouteIndex = 0;
                state.targetId = target.getUUID();
                state.path = List.of();
            }
        }
        if (visible && targetDistance <= STANDOFF_STOP_RANGE && state.customRouteName == null) {
            state.targetId = target.getUUID();
            state.path = List.of();
            clearCustomRoute(state);
            applyInput(vehicle, STOP);
            updateProgress(state, vehicle, false);
            return;
        }
        if (state.customRouteName != null) {
            int reach = state.tracked ? 3 : 5;
            while (state.customRouteIndex < state.customRoute.size()
                    && horizontalDistanceSqr(vehicle, state.customRoute.get(state.customRouteIndex))
                    <= reach * reach) {
                state.customRouteIndex++;
            }
            if (state.customRouteIndex < state.customRoute.size()) {
                BlockPos waypoint = avoidFriendlyInPath(level, vehicle,
                        state.customRoute.get(state.customRouteIndex));
                if (waypoint == null) {
                    applyInput(vehicle, STOP);
                    updateProgress(state, vehicle, true);
                    if (state.stuckTicks < 60) return;
                    state.stuckTicks = 0;
                    state.completedCustomRouteTarget = target.getUUID();
                    state.routeCompletedWithoutTarget = true;
                    clearCustomRoute(state);
                    state.path = List.of();
                    state.nextPlanTick = now;
                } else {
                    updateProgress(state, vehicle, true);
                    if (state.stuckTicks < 60) {
                        steer(vehicle, waypoint, state.tracked);
                        return;
                    }
                    state.stuckTicks = 0;
                    state.stuckReplans = 0;
                    state.completedCustomRouteTarget = target.getUUID();
                    state.routeCompletedWithoutTarget = true;
                    clearCustomRoute(state);
                    state.path = List.of();
                    state.nextPlanTick = now;
                }
            } else {
                state.completedCustomRouteTarget = target.getUUID();
                state.routeCompletedWithoutTarget = true;
                clearCustomRoute(state);
                state.path = List.of();
                state.nextPlanTick = now;
            }
        }

        if (targetChanged || targetMoved || now >= state.nextPlanTick) {
            state.targetId = target.getUUID();
            state.plannedTarget = target.position();
            state.path = planRoute(level, vehicle, target);
            state.pathIndex = 0;
            state.nextPlanTick = now + REPATH_TICKS;
        }

        if (state.path.isEmpty()) {
            applyInput(vehicle, STOP);
            updateProgress(state, vehicle, false);
            return;
        }

        updateProgress(state, vehicle, true);
        if (state.stuckTicks >= 60) {
            state.stuckTicks = 0;
            state.path = List.of();
            state.nextPlanTick = now;
            if (++state.stuckReplans >= 3) {
                state.stuckReplans = 0;
                state.path = List.of();
                state.nextPlanTick = now;
            }
        }

        int reach = state.tracked ? 3 : 5;
        while (state.pathIndex < state.path.size()
                && horizontalDistanceSqr(vehicle, state.path.get(state.pathIndex)) <= reach * reach) {
            state.pathIndex++;
        }
        if (state.pathIndex >= state.path.size()) {
            state.path = List.of();
            state.nextPlanTick = now + REPATH_TICKS;
            applyInput(vehicle, STOP);
            return;
        }

        int lookAhead = state.tracked ? 1 : 3;
        BlockPos waypoint = avoidFriendlyInPath(level, vehicle,
                state.path.get(Math.min(state.pathIndex + lookAhead, state.path.size() - 1)));
        if (waypoint == null) {
            applyInput(vehicle, STOP);
            return;
        }
        steer(vehicle, waypoint, state.tracked);
    }

    static void forget(Entity vehicle) {
        DRIVERS.remove(vehicle.getUUID());
        LAST_INPUTS.remove(vehicle.getUUID());
    }

    static void forgetById(UUID id) {
        DRIVERS.remove(id);
        LAST_INPUTS.remove(id);
    }

    static boolean isDriving(Entity vehicle) {
        return (LAST_INPUTS.getOrDefault(vehicle.getUUID(), STOP) & FORWARD) != 0;
    }

    static void hold(Entity vehicle) {
        forget(vehicle);
        applyInput(vehicle, STOP);
    }

    static void tickAircraft(Entity vehicle, @Nullable Entity target, @Nullable Entity incomingMissile) {
        if (!(vehicle.level() instanceof ServerLevel level)) {
            forget(vehicle);
            return;
        }

        if (incomingMissile != null && incomingMissile.isAlive()) {
            Vec3 relative = vehicle.position().subtract(incomingMissile.position());
            Vec3 missileMotion = incomingMissile.getDeltaMovement();
            double motionLength = Math.sqrt(missileMotion.x * missileMotion.x
                    + missileMotion.z * missileMotion.z);
            double side;
            double evadeX;
            double evadeZ;
            if (motionLength > 0.1D) {
                double cross = missileMotion.x * relative.z - missileMotion.z * relative.x;
                side = cross >= 0.0D ? 1.0D : -1.0D;
                evadeX = -missileMotion.z / motionLength * side;
                evadeZ = missileMotion.x / motionLength * side;
            } else {
                double distance = Math.max(0.1D, Math.sqrt(relative.x * relative.x + relative.z * relative.z));
                evadeX = relative.x / distance;
                evadeZ = relative.z / distance;
            }
            float evadeYaw = (float) Math.toDegrees(Math.atan2(-evadeX, evadeZ));
            double error = Mth.wrapDegrees(evadeYaw - vehicle.getYRot());
            short evasiveInput = (short) (error < -5.0D ? LEFT : error > 5.0D ? RIGHT : FORWARD);
            if (Math.abs(error) < 75.0D) evasiveInput |= FORWARD;
            evasiveInput |= incomingMissile.getY() < vehicle.getY() + 2.0D ? (short) 16 : (short) 32;
            applyInput(vehicle, evasiveInput);
            return;
        }

        BlockPos destination = null;
        if (target != null && target.isAlive()
                && horizontalDistanceSqr(vehicle, target.blockPosition()) > 48.0D * 48.0D) {
            destination = target.blockPosition();
        }

        int altitudeX = destination == null ? vehicle.getBlockX() : destination.getX();
        int altitudeZ = destination == null ? vehicle.getBlockZ() : destination.getZ();
        int targetAltitude = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                altitudeX, altitudeZ) + 24;
        short input = 0;
        if (vehicle.getY() < targetAltitude - 4.0D) input |= 16;
        else if (vehicle.getY() > targetAltitude + 4.0D) input |= 32;
        if (destination != null) {
            double dx = destination.getX() + 0.5D - vehicle.getX();
            double dz = destination.getZ() + 0.5D - vehicle.getZ();
            float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double error = Mth.wrapDegrees(targetYaw - vehicle.getYRot());
            if (error < -5.0D) input |= LEFT;
            else if (error > 5.0D) input |= RIGHT;
            if (Math.abs(error) < 75.0D) input |= FORWARD;
        }
        applyInput(vehicle, input);
    }

    static void clear() {
        DRIVERS.clear();
        LAST_INPUTS.clear();
        INPUT_METHODS.clear();
        INPUT_ERRORS.clear();
    }

    @Nullable
    private static RouteSelection selectCustomRoute(
            Entity vehicle, @Nullable Entity target, Map<String, MatchSetupData.VehiclePath> routes) {
        RouteSelection best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (MatchSetupData.VehiclePath route : routes.values()) {
            List<BlockPos> points = route.points();
            if (!route.dimension().equals(vehicle.level().dimension()) || points.size() < 2) continue;
            int entryIndex = 0;
            double entryDistance = Double.POSITIVE_INFINITY;
            for (int i = 0; i < points.size(); i++) {
                double distance = horizontalDistanceSqr(vehicle, points.get(i));
                if (distance < entryDistance) {
                    entryDistance = distance;
                    entryIndex = i;
                }
            }
            if (entryDistance > CUSTOM_ROUTE_ENTRY_RANGE * CUSTOM_ROUTE_ENTRY_RANGE) continue;

            boolean reverse;
            if (target == null) {
                reverse = entryIndex > points.size() - 1 - entryIndex;
            } else {
                double firstTargetDistance = horizontalDistanceSqr(target, points.get(0));
                double lastTargetDistance = horizontalDistanceSqr(target, points.get(points.size() - 1));
                reverse = firstTargetDistance < lastTargetDistance;
            }
            BlockPos exit = reverse ? points.get(0) : points.get(points.size() - 1);
            double score = Math.sqrt(entryDistance)
                    + (target == null ? 0.0D
                    : Math.sqrt(horizontalDistanceSqr(target, exit)) * 0.35D);
            if (score >= bestScore) continue;
            List<BlockPos> ordered = new ArrayList<>();
            if (reverse) {
                for (int i = entryIndex; i >= 0; i--) ordered.add(points.get(i));
            } else {
                for (int i = entryIndex; i < points.size(); i++) ordered.add(points.get(i));
            }
            best = new RouteSelection(route.name(), List.copyOf(ordered));
            bestScore = score;
        }
        return best;
    }

    private static void followCustomRouteWithoutTarget(ServerLevel level, Entity vehicle, DriveState state) {
        if (state.customRouteName == null) {
            applyInput(vehicle, STOP);
            updateProgress(state, vehicle, false);
            return;
        }
        int reach = state.tracked ? 3 : 5;
        while (state.customRouteIndex < state.customRoute.size()
                && horizontalDistanceSqr(vehicle, state.customRoute.get(state.customRouteIndex))
                <= reach * reach) {
            state.customRouteIndex++;
        }
        if (state.customRouteIndex >= state.customRoute.size()) {
            state.routeCompletedWithoutTarget = true;
            clearCustomRoute(state);
            applyInput(vehicle, STOP);
            updateProgress(state, vehicle, false);
            return;
        }
        BlockPos waypoint = avoidFriendlyInPath(level, vehicle, state.customRoute.get(state.customRouteIndex));
        if (waypoint == null) {
            applyInput(vehicle, STOP);
            updateProgress(state, vehicle, true);
            if (state.stuckTicks >= 60) {
                state.routeCompletedWithoutTarget = true;
                clearCustomRoute(state);
                state.stuckTicks = 0;
            }
            return;
        }
        updateProgress(state, vehicle, true);
        if (state.stuckTicks >= 60) {
            state.routeCompletedWithoutTarget = true;
            clearCustomRoute(state);
            state.stuckTicks = 0;
            applyInput(vehicle, STOP);
            return;
        }
        steer(vehicle, waypoint, state.tracked);
    }

    private static void clearCustomRoute(DriveState state) {
        state.customRouteName = null;
        state.customRoute = List.of();
        state.customRouteIndex = 0;
    }

    @Nullable
    private static BlockPos avoidFriendlyInPath(ServerLevel level, Entity vehicle, BlockPos waypoint) {
        double directionX = waypoint.getX() + 0.5D - vehicle.getX();
        double directionZ = waypoint.getZ() + 0.5D - vehicle.getZ();
        double length = Math.sqrt(directionX * directionX + directionZ * directionZ);
        if (length < 0.001D) return waypoint;
        directionX /= length;
        directionZ /= length;

        AABB nearby = vehicle.getBoundingBox().inflate(FRIENDLY_CLEARANCE_DISTANCE, 2.0D,
                FRIENDLY_CLEARANCE_DISTANCE);
        Entity blockingAlly = null;
        double closestForward = Double.POSITIVE_INFINITY;
        double blockingLateral = 0.0D;
        for (Entity entity : vehicle.level().getEntities(vehicle, nearby,
                candidate -> candidate.isAlive() && !vehicle.getPassengers().contains(candidate)
                        && MatchManager.areAllies(vehicle, candidate))) {
            double offsetX = entity.getX() - vehicle.getX();
            double offsetZ = entity.getZ() - vehicle.getZ();
            double forward = offsetX * directionX + offsetZ * directionZ;
            if (forward < -1.0D || forward > FRIENDLY_CLEARANCE_DISTANCE) continue;
            double lateral = Math.abs(offsetX * directionZ - offsetZ * directionX);
            double safeWidth = (vehicle.getBbWidth() + entity.getBbWidth()) * 0.5D + 1.0D;
            if (lateral <= safeWidth && forward < closestForward) {
                closestForward = forward;
                blockingAlly = entity;
                blockingLateral = offsetX * directionZ - offsetZ * directionX;
            }
        }
        if (blockingAlly == null) return waypoint;
        double preferredSide = blockingLateral > 0.25D ? -1.0D
                : blockingLateral < -0.25D ? 1.0D
                : (vehicle.getUUID().getLeastSignificantBits() % 2L == 0L ? -1.0D : 1.0D);
        int[][] detours = {{5, 6}, {8, 8}, {3, 10}, {12, 9}};
        Map<Long, DriveCell> cellCache = new HashMap<>();
        BlockPos bestDetour = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (double side : new double[]{preferredSide, -preferredSide}) {
            for (int[] distance : detours) {
                int forwardX = (int) Math.round(directionX * distance[0]);
                int forwardZ = (int) Math.round(directionZ * distance[0]);
                int sideX = (int) Math.round(-directionZ * distance[1] * side);
                int sideZ = (int) Math.round(directionX * distance[1] * side);
                DriveCell detour = findCell(level, vehicle,
                        vehicle.getBlockX() + forwardX + sideX,
                        vehicle.getBlockZ() + forwardZ + sideZ, cellCache);
                if (detour == null || !sweepClear(level, vehicle, vehicle.blockPosition(), detour.position)
                        || hasFriendlyAtPosition(level, vehicle, detour.position)) continue;
                double dx = waypoint.getX() - detour.position.getX();
                double dz = waypoint.getZ() - detour.position.getZ();
                double score = dx * dx + dz * dz + (side == preferredSide ? 0.0D : 4.0D);
                if (score < bestScore) {
                    bestScore = score;
                    bestDetour = detour.position;
                }
            }
        }
        if (bestDetour != null) {
            return bestDetour;
        }
        return null;
    }

    private static boolean hasFriendlyAtPosition(ServerLevel level, Entity vehicle, BlockPos position) {
        AABB candidateBox = vehicleBoxAt(vehicle, position.getX(), position.getY(), position.getZ());
        return !level.getEntities(vehicle, candidateBox,
                candidate -> candidate.isAlive() && MatchManager.areAllies(vehicle, candidate)).isEmpty();
    }

    private static List<BlockPos> planRoute(ServerLevel level, Entity vehicle, Entity target) {
        Map<Long, DriveCell> cellCache = new HashMap<>();
        List<DriveCell> goals = findStandoffGoals(level, vehicle, target, cellCache);
        if (goals.isEmpty()) return List.of();

        DriveCell start = findCell(level, vehicle, vehicle.getBlockX(), vehicle.getBlockZ(), cellCache);
        if (start == null) return List.of();

        Comparator<SearchNode> byEstimate = Comparator.comparingDouble(SearchNode::estimate);
        PriorityQueue<SearchNode> open = new PriorityQueue<>(byEstimate);
        Map<Long, Double> bestCosts = new HashMap<>();
        SearchNode first = new SearchNode(start, 0.0D, heuristic(start.position, goals), null);
        open.add(first);
        bestCosts.put(start.position.asLong(), 0.0D);

        SearchNode bestPartial = first;
        double bestPartialScore = heuristic(start.position, goals);
        SearchNode reached = null;
        int visited = 0;
        while (!open.isEmpty() && visited++ < MAX_SEARCH_NODES) {
            SearchNode current = open.poll();
            long currentKey = current.cell.position.asLong();
            if (current.cost > bestCosts.getOrDefault(currentKey, Double.POSITIVE_INFINITY)) continue;
            if (isGoal(current.cell.position, goals)) {
                reached = current;
                break;
            }

            double partialScore = heuristic(current.cell.position, goals) + current.cost * 0.15D;
            if (partialScore < bestPartialScore) {
                bestPartial = current;
                bestPartialScore = partialScore;
            }

            for (int i = 0; i < DIRECTION_X.length; i++) {
                int x = current.cell.position.getX() + DIRECTION_X[i] * GRID_STEP;
                int z = current.cell.position.getZ() + DIRECTION_Z[i] * GRID_STEP;
                if (Math.abs(x - start.position.getX()) > SEARCH_RADIUS
                        || Math.abs(z - start.position.getZ()) > SEARCH_RADIUS) continue;

                DriveCell next = findCell(level, vehicle, x, z, cellCache);
                if (next == null || Math.abs(next.position.getY() - current.cell.position.getY()) > 1
                        || !sweepClear(level, vehicle, current.cell.position, next.position)) continue;

                double dx = next.position.getX() - current.cell.position.getX();
                double dz = next.position.getZ() - current.cell.position.getZ();
                double stepCost = Math.sqrt(dx * dx + dz * dz)
                        + (next.road ? 0.0D : ROAD_COST)
                        + (next.wide ? 0.0D : NARROW_ROUTE_COST);
                double newCost = current.cost + stepCost;
                long nextKey = next.position.asLong();
                if (newCost >= bestCosts.getOrDefault(nextKey, Double.POSITIVE_INFINITY)) continue;
                bestCosts.put(nextKey, newCost);
                open.add(new SearchNode(next, newCost, heuristic(next.position, goals), current));
            }
        }

        return buildPath(reached == null ? bestPartial : reached);
    }

    private static List<DriveCell> findStandoffGoals(ServerLevel level, Entity vehicle, Entity target,
                                                      Map<Long, DriveCell> cellCache) {
        List<DriveCell> fallback = new ArrayList<>();
        for (int radius : STANDOFF_RADII) {
            List<DriveCell> visible = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                double angle = Math.PI * 2.0D * i / 16.0D;
                int x = target.getBlockX() + (int) Math.round(Math.cos(angle) * radius);
                int z = target.getBlockZ() + (int) Math.round(Math.sin(angle) * radius);
                DriveCell cell = findCell(level, vehicle, x, z, cellCache);
                if (cell == null) continue;
                if (fallback.size() < 16) fallback.add(cell);
                if (hasLineOfSight(level, vehicle, cell.position, target)) visible.add(cell);
            }
            if (!visible.isEmpty()) return visible;
        }
        return fallback;
    }

    @Nullable
    private static DriveCell findCell(ServerLevel level, Entity vehicle, int x, int z,
                                      Map<Long, DriveCell> cellCache) {
        long key = BlockPos.asLong(x, 0, z);
        if (cellCache.containsKey(key)) return cellCache.get(key);
        BlockPos sample = new BlockPos(x, level.getMinBuildHeight(), z);
        if (!level.hasChunkAt(sample)) {
            cellCache.put(key, null);
            return null;
        }
        BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                sample);
        if (surface.getY() <= level.getMinBuildHeight()
                || surface.getY() >= level.getMaxBuildHeight()
                || !level.hasChunkAt(surface)) {
            cellCache.put(key, null);
            return null;
        }

        BlockPos floor = surface.below();
        BlockState floorState = level.getBlockState(floor);
        if (!floorState.isFaceSturdy(level, floor, Direction.UP)
                || !level.getFluidState(surface).isEmpty()) {
            cellCache.put(key, null);
            return null;
        }

        AABB body = vehicleBoxAt(vehicle, x, surface.getY(), z);
        AABB minimumClearance = body.inflate(0.4D, 0.0D, 0.4D);
        if (!loaded(level, minimumClearance) || !level.noCollision(vehicle, minimumClearance)) {
            cellCache.put(key, null);
            return null;
        }
        AABB wideBox = body.inflate(1.25D, 0.0D, 1.25D);
        boolean wide = loaded(level, wideBox) && level.noCollision(vehicle, wideBox);
        ResourceLocation floorId = BuiltInRegistries.BLOCK.getKey(floorState.getBlock());
        String blockName = floorId.getPath().toLowerCase(java.util.Locale.ROOT);
        boolean road = floorState.is(ROAD_SURFACES)
                || blockName.contains("road") || blockName.contains("asphalt")
                || blockName.contains("pavement");
        DriveCell cell = new DriveCell(surface.immutable(), road, wide);
        cellCache.put(key, cell);
        return cell;
    }

    private static boolean loaded(ServerLevel level, AABB box) {
        return level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.minZ))
                && level.hasChunkAt(BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    private static AABB vehicleBoxAt(Entity vehicle, int x, int y, int z) {
        return vehicle.getBoundingBox().move(
                x + 0.5D - vehicle.getX(),
                y - vehicle.getY(),
                z + 0.5D - vehicle.getZ());
    }

    private static boolean sweepClear(ServerLevel level, Entity vehicle, BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2.0D);
        for (int i = 1; i < steps; i++) {
            double fraction = (double) i / steps;
            double x = from.getX() + dx * fraction + 0.5D;
            double y = from.getY() + dy * fraction;
            double z = from.getZ() + dz * fraction + 0.5D;
            AABB box = vehicle.getBoundingBox().move(
                    x - vehicle.getX(), y - vehicle.getY(), z - vehicle.getZ())
                    .inflate(0.4D, 0.0D, 0.4D);
            if (!loaded(level, box) || !level.noCollision(vehicle, box)) return false;
        }
        return true;
    }

    private static List<BlockPos> buildPath(SearchNode end) {
        List<BlockPos> path = new ArrayList<>();
        for (SearchNode node = end; node != null; node = node.parent) {
            path.add(node.cell.position);
        }
        java.util.Collections.reverse(path);
        if (!path.isEmpty()) path.remove(0);
        return List.copyOf(path);
    }

    private static double heuristic(BlockPos position, List<DriveCell> goals) {
        double best = Double.POSITIVE_INFINITY;
        for (DriveCell goal : goals) {
            double dx = goal.position.getX() - position.getX();
            double dz = goal.position.getZ() - position.getZ();
            best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
        }
        return best;
    }

    private static boolean isGoal(BlockPos position, List<DriveCell> goals) {
        return heuristic(position, goals) <= GRID_STEP * 1.5D;
    }

    private static boolean hasLineOfSight(Entity vehicle, Entity target) {
        return hasLineOfSight(vehicle.level(), vehicle, vehicle.blockPosition(), target);
    }

    private static boolean hasLineOfSight(Level level, Entity vehicle, BlockPos position, Entity target) {
        Vec3 start = new Vec3(position.getX() + 0.5D,
                position.getY() + vehicle.getBbHeight() * 0.7D, position.getZ() + 0.5D);
        return level.clip(new ClipContext(start, target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle)).getType() == HitResult.Type.MISS;
    }

    private static double horizontalDistanceSqr(Entity vehicle, BlockPos position) {
        double dx = vehicle.getX() - (position.getX() + 0.5D);
        double dz = vehicle.getZ() - (position.getZ() + 0.5D);
        return dx * dx + dz * dz;
    }

    private static void steer(Entity vehicle, BlockPos waypoint, boolean tracked) {
        double dx = waypoint.getX() + 0.5D - vehicle.getX();
        double dz = waypoint.getZ() + 0.5D - vehicle.getZ();
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        double error = net.minecraft.util.Mth.wrapDegrees(targetYaw - vehicle.getYRot());
        boolean left = error < -5.0D;
        boolean right = error > 5.0D;
        boolean forward = !tracked || Math.abs(error) < 65.0D;
        short input = 0;
        if (left) input |= LEFT;
        if (right) input |= RIGHT;
        if (forward) input |= FORWARD;
        applyInput(vehicle, input);
    }

    private static void updateProgress(DriveState state, Entity vehicle, boolean driving) {
        long now = vehicle.level().getGameTime();
        if (now % 20L != 0L) return;
        double dx = vehicle.getX() - state.lastX;
        double dz = vehicle.getZ() - state.lastZ;
        if (driving && dx * dx + dz * dz < 0.16D) {
            state.stuckTicks += 20;
        } else {
            state.stuckTicks = 0;
            if (dx * dx + dz * dz >= 0.16D) state.stuckReplans = 0;
        }
        state.lastX = vehicle.getX();
        state.lastZ = vehicle.getZ();
    }

    private static String engineType(Entity vehicle) {
        try {
            Object data = vehicle.getClass().getMethod("computed").invoke(vehicle);
            Object type = data.getClass().getMethod("getEngineType").invoke(data);
            return String.valueOf(type);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
            if (INPUT_ERRORS.add(id + ":engine")) {
                LOGGER.error("Could not read the SuperbWarfare engine type for match vehicle '{}'.", id, exception);
            }
            return "";
        }
    }

    private static void applyInput(Entity vehicle, short input) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
        try {
            Method method = INPUT_METHODS.get(vehicle.getClass());
            if (method == null) {
                method = vehicle.getClass().getMethod("processInput", short.class);
                INPUT_METHODS.put(vehicle.getClass(), method);
            }
            method.invoke(vehicle, input);
            LAST_INPUTS.put(vehicle.getUUID(), input);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LAST_INPUTS.remove(vehicle.getUUID());
            if (INPUT_ERRORS.add(id + ":input")) {
                LOGGER.error("Could not set the SuperbWarfare driver inputs for match vehicle '{}'.", id, exception);
            }
        }
    }

    private static List<BlockPos> emptyPath() {
        return List.of();
    }

    private static final class DriveState {
        private UUID targetId;
        @Nullable private UUID completedCustomRouteTarget;
        private boolean routeCompletedWithoutTarget;
        @Nullable private Vec3 plannedTarget;
        private List<BlockPos> path = emptyPath();
        @Nullable private String customRouteName;
        private List<BlockPos> customRoute = emptyPath();
        private int customRouteIndex;
        private int pathIndex;
        private long nextPlanTick;
        private double lastX = Double.NaN;
        private double lastZ = Double.NaN;
        private int stuckTicks;
        private int stuckReplans;
        private boolean tracked;

        private DriveState() {
        }
    }

    private record DriveCell(BlockPos position, boolean road, boolean wide) {
    }

    private record SearchNode(DriveCell cell, double cost, double heuristic, @Nullable SearchNode parent) {
        private double estimate() {
            return cost + heuristic;
        }
    }

    private record RouteSelection(String name, List<BlockPos> points) {
    }
}
