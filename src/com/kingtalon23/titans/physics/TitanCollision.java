package com.kingtalon23.titans.physics;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.Cell;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class TitanCollision {
    private static final double RESTITUTION = 0.42;
    private static final double PAIR_COOLDOWN_SEC = 0.4;
    private static final double HEAVY_CLASH_IMPULSE = 25.0;
    private static final int[][] DIRS = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private static final Map<TitanPart, int[]> localBoundsCache = new WeakHashMap<>();
    private static final Map<World, Map<String, Double>> pairCooldowns = new WeakHashMap<>();
    private static int chipSeq;

    record CollisionResult(
            Vector3d sepA, Vector3d sepB, Vector3d dvA, Vector3d dvB, double clashImpulse) {}

    static CollisionResult solveImpulse(
            double massA,
            double massB,
            Vector3d posA,
            Vector3d posB,
            Vector3d velA,
            Vector3d velB,
            double overlapDepth) {
        double dx = posB.x - posA.x;
        double dz = posB.z - posA.z;
        double len = Math.hypot(dx, dz);
        double nx = len > 1e-6 ? dx / len : 1.0;
        double nz = len > 1e-6 ? dz / len : 0.0;

        double invA = 1.0 / Math.max(1.0, massA);
        double invB = 1.0 / Math.max(1.0, massB);
        double invSum = invA + invB;

        double depth = Math.max(0.0, overlapDepth);
        double fracA = invA / invSum;
        double fracB = invB / invSum;
        Vector3d sepA = new Vector3d(-nx * depth * fracA, 0.0, -nz * depth * fracA);
        Vector3d sepB = new Vector3d(nx * depth * fracB, 0.0, nz * depth * fracB);

        double vn = (velA.x - velB.x) * nx + (velA.z - velB.z) * nz;
        if (vn > 0.0) {
            double j = (1.0 + RESTITUTION) * vn / invSum;
            Vector3d dvA = new Vector3d(-nx * j * invA, 0.0, -nz * j * invA);
            Vector3d dvB = new Vector3d(nx * j * invB, 0.0, nz * j * invB);
            return new CollisionResult(sepA, sepB, dvA, dvB, j);
        }
        return new CollisionResult(sepA, sepB, new Vector3d(), new Vector3d(), 0.0);
    }

    public static void closed(World w) {
        pairCooldowns.remove(w);
    }

    public static void clear() {
        pairCooldowns.clear();
        localBoundsCache.clear();
    }

    private static final class PartBox {
        final TitanPart part;
        final double minX, minY, minZ, maxX, maxY, maxZ;

        PartBox(
                TitanPart part,
                double minX,
                double minY,
                double minZ,
                double maxX,
                double maxY,
                double maxZ) {
            this.part = part;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        boolean overlaps(PartBox o) {
            return maxX > o.minX
                    && minX < o.maxX
                    && maxY > o.minY
                    && minY < o.maxY
                    && maxZ > o.minZ
                    && minZ < o.maxZ;
        }
    }

    private static final class Cluster {
        final TitanPart root;
        final List<PartBox> parts = new ArrayList<>();
        double minX = 1e18, minY = 1e18, minZ = 1e18;
        double maxX = -1e18, maxY = -1e18, maxZ = -1e18;
        int totalBlocks;
        double mass;
        final Vector3d vel = new Vector3d();

        Cluster(TitanPart root) {
            this.root = root;
        }

        void add(PartBox pb) {
            parts.add(pb);
            totalBlocks += pb.part.blocks.size();
            if (pb.minX < minX) minX = pb.minX;
            if (pb.minY < minY) minY = pb.minY;
            if (pb.minZ < minZ) minZ = pb.minZ;
            if (pb.maxX > maxX) maxX = pb.maxX;
            if (pb.maxY > maxY) maxY = pb.maxY;
            if (pb.maxZ > maxZ) maxZ = pb.maxZ;
        }

        boolean overlaps(Cluster o) {
            return maxX > o.minX
                    && minX < o.maxX
                    && maxY > o.minY
                    && minY < o.maxY
                    && maxZ > o.minZ
                    && minZ < o.maxZ;
        }
    }

    public static void tick(World w) {
        Map<TitanPart, Cluster> byRoot = new IdentityHashMap<>();
        Vector3d tmp = new Vector3d();
        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null
                    || (p.state != State.ATTACHED && p.state != State.HOVER)
                    || p.blocks.isEmpty()) continue;
            TitanPart root = TitanEngine.root(p);
            if (root.walker == null || root.walker.asleep() || root.dying != null) continue;
            int[] lb = localBounds(p);
            if (lb[0] > lb[3]) continue;
            PartBox pb = worldBox(p, lb, tmp);
            byRoot.computeIfAbsent(root, Cluster::new).add(pb);
        }
        if (byRoot.size() < 2) return;

        List<Cluster> clusters = new ArrayList<>(byRoot.values());
        for (Cluster c : clusters) {
            double density =
                    com.kingtalon23.titans.physics.StructuralMechanicsSolver.materialDensity(
                            c.root.walker);
            c.mass = Math.max(1.0, (c.totalBlocks * density) / 100.0);
            double dt = c.root.poseInterval > 1e-4 ? c.root.poseInterval : 1.0 / 30.0;
            c.vel.set(c.root.pos.x - c.root.previousPos.x, 0.0, c.root.pos.z - c.root.previousPos.z)
                    .div(dt);
        }

        Vector3d wPt = new Vector3d(), bLoc = new Vector3d(), hitSum = new Vector3d();
        Quaterniond bigInv = new Quaterniond();
        double now = System.nanoTime() / 1e9;
        Map<String, Double> cooldowns = pairCooldowns.computeIfAbsent(w, k -> new HashMap<>());

        for (int i = 0; i < clusters.size(); i++) {
            Cluster a = clusters.get(i);
            for (int j = i + 1; j < clusters.size(); j++) {
                Cluster b = clusters.get(j);
                if (!a.overlaps(b)) continue;

                double ndx = b.root.pos.x - a.root.pos.x;
                double ndz = b.root.pos.z - a.root.pos.z;
                double nlen = Math.hypot(ndx, ndz);
                double nx = nlen > 1e-6 ? ndx / nlen : 1.0;
                double nz = nlen > 1e-6 ? ndz / nlen : 0.0;

                hitSum.zero();
                int hitCount = 0;
                double minProj = Double.POSITIVE_INFINITY;
                double maxProj = Double.NEGATIVE_INFINITY;
                TitanPart hitPartA = a.root;
                TitanPart hitPartB = b.root;
                int bestPairHits = 0;
                int sampleBlockId = 0;

                for (PartBox pba : a.parts) {
                    for (PartBox pbb : b.parts) {
                        if (!pba.overlaps(pbb)) continue;
                        TitanPart pa = pba.part, pb = pbb.part;
                        boolean aSmaller = pa.blocks.size() <= pb.blocks.size();
                        TitanPart small = aSmaller ? pa : pb;
                        TitanPart big = aSmaller ? pb : pa;
                        bigInv.set(big.rot).conjugate();
                        int stride = small.blocks.size() < 32 ? 1 : 2;
                        int pairHits = 0;

                        List<Cell> cells = small.blocks;
                        for (int k = 0; k < cells.size(); k += stride) {
                            Cell c = cells.get(k);
                            if (c.filler() != 0) continue;
                            int sid = small.blockAt(c.x(), c.y(), c.z());
                            if (sid == 0) continue;
                            wPt.set(
                                    c.x() + 0.5 - small.pivot.x,
                                    c.y() + 0.5 - small.pivot.y,
                                    c.z() + 0.5 - small.pivot.z);
                            small.rot.transform(wPt).add(small.pos);
                            bLoc.set(wPt).sub(big.pos);
                            bigInv.transform(bLoc).add(big.pivot);
                            int bx = (int) Math.floor(bLoc.x);
                            int by = (int) Math.floor(bLoc.y);
                            int bz = (int) Math.floor(bLoc.z);
                            int bid = big.blockAt(bx, by, bz);
                            if (bid == 0) bid = big.blockAt(bx + 1, by, bz);
                            if (bid == 0) bid = big.blockAt(bx - 1, by, bz);
                            if (bid == 0) bid = big.blockAt(bx, by, bz + 1);
                            if (bid == 0) bid = big.blockAt(bx, by, bz - 1);
                            if (bid == 0) continue;

                            hitSum.add(wPt);
                            hitCount++;
                            pairHits++;
                            double proj = wPt.x * nx + wPt.z * nz;
                            if (proj < minProj) minProj = proj;
                            if (proj > maxProj) maxProj = proj;
                            if (sampleBlockId == 0) sampleBlockId = bid;
                        }
                        if (pairHits > bestPairHits) {
                            bestPairHits = pairHits;
                            hitPartA = pa;
                            hitPartB = pb;
                        }
                    }
                }

                if (hitCount == 0) continue;

                Vector3d hitAt = new Vector3d(hitSum).div(hitCount);
                double rawOverlap = Math.max(0.25, maxProj - minProj);
                double sepStep = KinematicRig.clamp(rawOverlap * 1.35 + 2.8, 3.2, 8.0);
                double dtA = hitPartA.poseInterval > 1e-4 ? hitPartA.poseInterval : 1.0 / 30.0;
                double dtB = hitPartB.poseInterval > 1e-4 ? hitPartB.poseInterval : 1.0 / 30.0;
                double partVxA = (hitPartA.pos.x - hitPartA.previousPos.x) / dtA;
                double partVzA = (hitPartA.pos.z - hitPartA.previousPos.z) / dtA;
                double partVxB = (hitPartB.pos.x - hitPartB.previousPos.x) / dtB;
                double partVzB = (hitPartB.pos.z - hitPartB.previousPos.z) / dtB;
                Vector3d effVelA =
                        new Vector3d(
                                Math.abs(partVxA) > Math.abs(a.vel.x) ? partVxA : a.vel.x,
                                0.0,
                                Math.abs(partVzA) > Math.abs(a.vel.z) ? partVzA : a.vel.z);
                Vector3d effVelB =
                        new Vector3d(
                                Math.abs(partVxB) > Math.abs(b.vel.x) ? partVxB : b.vel.x,
                                0.0,
                                Math.abs(partVzB) > Math.abs(b.vel.z) ? partVzB : b.vel.z);
                double rawClosing = (effVelA.x - effVelB.x) * nx + (effVelA.z - effVelB.z) * nz;

                String pairKey =
                        a.root.name.compareTo(b.root.name) <= 0
                                ? a.root.name + "|" + b.root.name
                                : b.root.name + "|" + a.root.name;
                Double lastFx = cooldowns.get(pairKey);
                boolean freshClash = (lastFx == null || now - lastFx >= PAIR_COOLDOWN_SEC);

                CollisionResult res =
                        solveImpulse(
                                a.mass, b.mass, a.root.pos, b.root.pos, effVelA, effVelB, sepStep);
                if (freshClash && rawClosing > 0.45) {
                    cooldowns.put(pairKey, now);
                    boolean aHeavier = a.mass > b.mass * 1.10;
                    boolean bHeavier = b.mass > a.mass * 1.10;
                    double scaleA = aHeavier ? 0.0 : 4.2;
                    double scaleB = bHeavier ? 0.0 : 4.2;
                    Vector3d dvA = new Vector3d(res.dvA()).mul(scaleA);
                    Vector3d dvB = new Vector3d(res.dvB()).mul(scaleB);
                    double staggerA =
                            aHeavier ? 0.65 : KinematicRig.clamp(dvA.length() * 0.08, 1.35, 2.00);
                    double staggerB =
                            bHeavier ? 0.65 : KinematicRig.clamp(dvB.length() * 0.08, 1.35, 2.00);
                    Vector3d sepA =
                            aHeavier
                                    ? new Vector3d(res.sepA()).mul(0.05)
                                    : new Vector3d(res.sepA()).mul(1.45);
                    Vector3d sepB =
                            bHeavier
                                    ? new Vector3d(res.sepB()).mul(0.05)
                                    : new Vector3d(res.sepB()).mul(1.45);
                    a.root.walker.applyCollisionImpulse(sepA, dvA, staggerA);
                    b.root.walker.applyCollisionImpulse(sepB, dvB, staggerB);
                    if (res.clashImpulse() >= 12.0) {
                        a.root.walker.sprint = false;
                        b.root.walker.sprint = false;
                    }
                    if (res.clashImpulse() >= 10.0) {
                        double strA =
                                aHeavier
                                        ? 0.03
                                        : KinematicRig.clamp(dvA.length() / 40.0, 0.06, 0.09);
                        double strB =
                                bHeavier
                                        ? 0.03
                                        : KinematicRig.clamp(dvB.length() / 40.0, 0.06, 0.09);
                        triggerReflex(a.root.walker, -nx, -nz, hitPartA.name, strA);
                        triggerReflex(b.root.walker, nx, nz, hitPartB.name, strB);
                    }
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    String matName =
                            sampleBlockId > 0 ? TitanEngine.blockName(sampleBlockId) : null;
                    String dustKind =
                            sampleBlockId > 0
                                            && DebrisSnapshotManager.sort(sampleBlockId)
                                                    == DebrisSnapshotManager.WOOD
                                    ? "splinters"
                                    : "tear";
                    SleepingTitanManager.dust(es, dustKind, hitAt, 2.4, matName);
                    SleepingTitanManager.hear(
                            es,
                            res.clashImpulse() >= HEAVY_CLASH_IMPULSE ? "crash" : "thud",
                            hitAt,
                            res.clashImpulse() >= HEAVY_CLASH_IMPULSE ? 0.8 : 1.0);

                    TitanEngine.log(
                            String.format(
                                    "TITAN_CLASH %s vs %s hits=%d overlap=%.2f closing=%.2f"
                                            + " impulse=%.1f dvA=%.2f dvB=%.2f grids=%d",
                                    a.root.name,
                                    b.root.name,
                                    hitCount,
                                    rawOverlap,
                                    rawClosing,
                                    res.clashImpulse(),
                                    dvA.length(),
                                    dvB.length(),
                                    DestructibleTerrain.countNearbyGrids(w, hitAt)));
                    if (res.clashImpulse() >= 12.0) {
                        if (DestructibleTerrain.countNearbyGrids(w, hitAt) >= 29) {
                            if (!DebrisPhysicsManager.crumbleSmallestShard(w, 16))
                                DebrisPhysicsManager.forceSettleOldest(w);
                        }
                        int nearbyNow = DestructibleTerrain.countNearbyGrids(w, hitAt);
                        if (nearbyNow < 31) {
                            TitanPart targetPart = a.mass <= b.mass ? hitPartA : hitPartB;
                            Vector3d pushDir =
                                    a.mass <= b.mass
                                            ? new Vector3d(-nx, 0.0, -nz)
                                            : new Vector3d(nx, 0.0, nz);
                            int maxChip =
                                    (int)
                                            KinematicRig.clamp(
                                                    24 + (res.clashImpulse() - 12.0) * 0.30,
                                                    24,
                                                    34);
                            chipArmorAsync(
                                    w,
                                    targetPart,
                                    new Vector3d(hitAt),
                                    pushDir,
                                    maxChip,
                                    res.clashImpulse());
                        }
                    }
                } else {
                    boolean aHeavier = a.mass > b.mass * 1.15;
                    boolean bHeavier = b.mass > a.mass * 1.15;
                    Vector3d shoveA = null, shoveB = null;
                    if (rawClosing > 0.1) {
                        double shove = Math.min(3.2, rawClosing * 0.65);
                        if (aHeavier) shoveB = new Vector3d(nx * shove, 0.0, nz * shove);
                        else if (bHeavier) shoveA = new Vector3d(-nx * shove, 0.0, -nz * shove);
                    }
                    Vector3d sepA =
                            aHeavier
                                    ? new Vector3d(res.sepA()).mul(0.15)
                                    : new Vector3d(res.sepA()).mul(1.25);
                    Vector3d sepB =
                            bHeavier
                                    ? new Vector3d(res.sepB()).mul(0.15)
                                    : new Vector3d(res.sepB()).mul(1.25);
                    a.root.walker.applyCollisionImpulse(sepA, shoveA, 0.0);
                    b.root.walker.applyCollisionImpulse(sepB, shoveB, 0.0);
                }
            }
        }
    }

    private static void triggerReflex(
            TitanBody k, double wx, double wz, String partName, double strength) {
        double yaw = k.yaw();
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        double lx = wx * cy - wz * sy;
        double lz = wx * sy + wz * cy;
        k.reflex.hit(new Vector3d(lx, 0.0, lz), 0.2, 0.0, partName, strength);
    }

    private static void chipArmorAsync(
            World w,
            TitanPart part,
            Vector3d hitAt,
            Vector3d pushDir,
            int maxChip,
            double impulse) {
        if (part.blocks.size() < 40) return;
        SafeExecutor.on(
                w,
                () -> {
                    if (part.grid == null
                            || (part.state != State.ATTACHED && part.state != State.HOVER)) return;
                    Quaterniond inv = new Quaterniond(part.rot).conjugate();
                    Vector3d localHit =
                            inv.transform(new Vector3d(hitAt).sub(part.pos)).add(part.pivot);

                    Set<Long> protectedCells = new HashSet<>();
                    for (Vector3i h : part.heart) {
                        for (int dx = -2; dx <= 2; dx++)
                            for (int dy = -2; dy <= 2; dy++)
                                for (int dz = -2; dz <= 2; dz++) {
                                    protectedCells.add(
                                            TitanShape.key(h.x + dx, h.y + dy, h.z + dz));
                                }
                    }
                    for (Vector3i nk : part.neck) {
                        for (int dx = -1; dx <= 1; dx++)
                            for (int dy = -1; dy <= 1; dy++)
                                for (int dz = -1; dz <= 1; dz++) {
                                    protectedCells.add(
                                            TitanShape.key(nk.x + dx, nk.y + dy, nk.z + dz));
                                }
                    }
                    for (Vector3i bl : part.ball) {
                        protectedCells.add(TitanShape.key(bl.x, bl.y, bl.z));
                    }

                    List<int[]> candidates = new ArrayList<>();
                    for (Cell c : part.blocks) {
                        if (c.filler() != 0) continue;
                        int x = c.x(), y = c.y(), z = c.z();
                        if (protectedCells.contains(TitanShape.key(x, y, z))) continue;
                        double d2 =
                                (x + 0.5 - localHit.x) * (x + 0.5 - localHit.x)
                                        + (y + 0.5 - localHit.y) * (y + 0.5 - localHit.y)
                                        + (z + 0.5 - localHit.z) * (z + 0.5 - localHit.z);
                        if (d2 > 144.0) continue;
                        int id = part.blockAt(x, y, z);
                        if (id == 0 || !TitanEngine.isSolid(id)) continue;
                        candidates.add(new int[] {x, y, z, id, c.rot(), (int) (d2 * 100.0)});
                    }

                    if (candidates.isEmpty()) return;
                    candidates.sort(Comparator.comparingInt(a -> a[5]));
                    int count = Math.min(maxChip, candidates.size());
                    List<int[]> chipped = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        int[] c = candidates.get(i);
                        Ref<ChunkStore> sec = part.sectionAt(c[0], c[1], c[2]);
                        if (sec == null) continue;
                        if (BlockOperations.setBlock(
                                part.grid,
                                sec,
                                c[0],
                                c[1],
                                c[2],
                                0,
                                BlockType.EMPTY,
                                0,
                                0,
                                BlockReleaseQueue.SILENT)) {
                            chipped.add(c);
                            TitanEngine.broke(part, c[0], c[1], c[2]);
                        }
                    }
                    if (chipped.isEmpty()) return;

                    Store<EntityStore> es = w.getEntityStore().getStore();
                    int firstId = chipped.get(0)[3];
                    String dustKind =
                            DebrisSnapshotManager.sort(firstId) == DebrisSnapshotManager.WOOD
                                    ? "splinters"
                                    : "tear";
                    if (chipped.size() < 6
                            || DestructibleTerrain.countNearbyGrids(w, hitAt)
                                    >= DestructibleTerrain.MAX_TOTAL_GRIDS) {
                        SleepingTitanManager.dust(
                                es, dustKind, hitAt, 1.2, TitanEngine.blockName(firstId));
                        return;
                    }

                    int ax = Integer.MAX_VALUE, ay = ax, az = ax;
                    int bx = Integer.MIN_VALUE, by = bx, bz = bx;
                    double mx = 0.0, my = 0.0, mz = 0.0;
                    for (int[] c : chipped) {
                        if (c[0] < ax) ax = c[0];
                        if (c[1] < ay) ay = c[1];
                        if (c[2] < az) az = c[2];
                        if (c[0] > bx) bx = c[0];
                        if (c[1] > by) by = c[1];
                        if (c[2] > bz) bz = c[2];
                        mx += c[0] + 0.5;
                        my += c[1] + 0.5;
                        mz += c[2] + 0.5;
                    }
                    if (bx - ax >= 32 || by - ay >= 32 || bz - az >= 32) {
                        SleepingTitanManager.dust(
                                es, dustKind, hitAt, 1.2, TitanEngine.blockName(firstId));
                        return;
                    }

                    double cx = mx / chipped.size(),
                            cy = my / chipped.size(),
                            cz = mz / chipped.size();
                    List<Cell> chunkCells = new ArrayList<>(chipped.size());
                    for (int[] c : chipped) {
                        chunkCells.add(new Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], c[4], 0));
                    }
                    Vector3d chunkPivot = new Vector3d(cx - ax, cy - ay, cz - az);
                    Vector3d worldCenter =
                            part.rot
                                    .transform(
                                            new Vector3d(
                                                    cx - part.pivot.x,
                                                    cy - part.pivot.y,
                                                    cz - part.pivot.z))
                                    .add(part.pos);
                    Quaterniond spawnRot = new Quaterniond(part.rot);
                    double launchSpd = KinematicRig.clamp(8.5 + impulse * 0.04, 8.5, 13.5);
                    double sideSign = (chipSeq % 2 == 0) ? 1.0 : -1.0;
                    double px = -pushDir.z * sideSign, pz = pushDir.x * sideSign;
                    TitanPart root = TitanEngine.root(part);
                    double maxSpawnY =
                            (root.walker != null ? root.walker.groundY() : hitAt.y) + 12.0;
                    worldCenter.set(
                            hitAt.x + px * 4.5 + pushDir.x * 3.0,
                            Math.min(hitAt.y, maxSpawnY),
                            hitAt.z + pz * 4.5 + pushDir.z * 3.0);
                    Vector3d launchV =
                            new Vector3d(
                                    px * launchSpd + pushDir.x * 4.5,
                                    7.2,
                                    pz * launchSpd + pushDir.z * 4.5);
                    Vector3d spin = new Vector3d(pushDir.z * 2.2, 1.2 * sideSign, -pushDir.x * 2.2);

                    boolean prevBrief = TitanEngine.brief;
                    TitanEngine.brief = false;
                    String label = "clash_chip_" + (++chipSeq);
                    TitanEngine.createPart(
                            w,
                            es,
                            label,
                            chunkCells,
                            null,
                            null,
                            chunkPivot,
                            List.of(),
                            "elite",
                            worldCenter,
                            spawnRot,
                            null,
                            null,
                            r -> {},
                            p -> {
                                p.pos.set(worldCenter);
                                p.rot.set(spawnRot);
                                DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, p, null);
                                RubbleBodySimulator.Body rb = f.body(p);
                                if (rb != null) {
                                    rb.v.set(launchV);
                                    rb.w.set(spin);
                                }
                            });
                    TitanEngine.brief = prevBrief;
                });
    }

    private static int[] localBounds(TitanPart p) {
        return localBoundsCache.computeIfAbsent(
                p,
                part -> {
                    int ax = Integer.MAX_VALUE, ay = ax, az = ax;
                    int bx = Integer.MIN_VALUE, by = bx, bz = bx;
                    for (Cell c : part.blocks) {
                        if (c.filler() != 0 || !TitanEngine.isSolid(c.id())) continue;
                        if (c.x() < ax) ax = c.x();
                        if (c.y() < ay) ay = c.y();
                        if (c.z() < az) az = c.z();
                        if (c.x() > bx) bx = c.x();
                        if (c.y() > by) by = c.y();
                        if (c.z() > bz) bz = c.z();
                    }
                    return ax > bx
                            ? new int[] {0, 0, 0, -1, -1, -1}
                            : new int[] {ax, ay, az, bx + 1, by + 1, bz + 1};
                });
    }

    private static PartBox worldBox(TitanPart p, int[] b, Vector3d tmp) {
        double minX = 1e18, minY = 1e18, minZ = 1e18;
        double maxX = -1e18, maxY = -1e18, maxZ = -1e18;
        for (int mask = 0; mask < 8; mask++) {
            double lx = ((mask & 1) == 0 ? b[0] : b[3]) - p.pivot.x;
            double ly = ((mask & 2) == 0 ? b[1] : b[4]) - p.pivot.y;
            double lz = ((mask & 4) == 0 ? b[2] : b[5]) - p.pivot.z;
            p.rot.transform(tmp.set(lx, ly, lz)).add(p.pos);
            if (tmp.x < minX) minX = tmp.x;
            if (tmp.y < minY) minY = tmp.y;
            if (tmp.z < minZ) minZ = tmp.z;
            if (tmp.x > maxX) maxX = tmp.x;
            if (tmp.y > maxY) maxY = tmp.y;
            if (tmp.z > maxZ) maxZ = tmp.z;
        }
        return new PartBox(
                p, minX - 1.0, minY - 0.5, minZ - 1.0, maxX + 1.0, maxY + 0.5, maxZ + 1.0);
    }

    private TitanCollision() {}
}
