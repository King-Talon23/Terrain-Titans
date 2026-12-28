package com.kingtalon23.titans.physics;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.Cell;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.wake.SleepingTitanManager;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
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

    public record CollisionResult(
            Vector3d sepA, Vector3d sepB, Vector3d dvA, Vector3d dvB, double clashImpulse) {}

    public static CollisionResult solveImpulse(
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
                double rawOverlap = Math.max(0.20, maxProj - minProj);
                double sepStep = KinematicRig.clamp(rawOverlap * 0.90 + 1.25, 1.35, 3.8);
                Vector3d surfVelA = surfaceVelocity(hitPartA, hitAt);
                Vector3d surfVelB = surfaceVelocity(hitPartB, hitAt);
                Vector3d effVelA =
                        new Vector3d(
                                Math.abs(surfVelA.x) > Math.abs(a.vel.x) ? surfVelA.x : a.vel.x,
                                0.0,
                                Math.abs(surfVelA.z) > Math.abs(a.vel.z) ? surfVelA.z : a.vel.z);
                Vector3d effVelB =
                        new Vector3d(
                                Math.abs(surfVelB.x) > Math.abs(b.vel.x) ? surfVelB.x : b.vel.x,
                                0.0,
                                Math.abs(surfVelB.z) > Math.abs(b.vel.z) ? surfVelB.z : b.vel.z);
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
                    Store<EntityStore> es = w.getEntityStore().getStore();
                    String matName =
                            sampleBlockId > 0 ? TitanEngine.blockName(sampleBlockId) : null;
                    String dustKind =
                            sampleBlockId > 0
                                            && DebrisSnapshotManager.sort(sampleBlockId)
                                                    == DebrisSnapshotManager.WOOD
                                    ? "splinters"
                                    : "tear";
                    SleepingTitanManager.dust(es, dustKind, hitAt, 1.8, matName);
                    SleepingTitanManager.hear(
                            es,
                            res.clashImpulse() >= HEAVY_CLASH_IMPULSE ? "crash" : "thud",
                            hitAt,
                            res.clashImpulse() >= HEAVY_CLASH_IMPULSE ? 0.8 : 1.0);

                    boolean aHeavier = a.mass > b.mass * 1.10;
                    boolean bHeavier = b.mass > a.mass * 1.10;
                    double scaleA = aHeavier ? 0.90 : 1.55;
                    double scaleB = bHeavier ? 0.90 : 1.55;
                    Vector3d dvA = new Vector3d(res.dvA()).mul(scaleA);
                    Vector3d dvB = new Vector3d(res.dvB()).mul(scaleB);
                    if (dvA.length() > 4.2) dvA.normalize().mul(4.2);
                    if (dvB.length() > 4.2) dvB.normalize().mul(4.2);
                    double staggerA = aHeavier ? 0.25 : 0.42;
                    double staggerB = bHeavier ? 0.25 : 0.42;
                    Vector3d sepA =
                            new Vector3d(res.sepA())
                                    .mul(
                                            a.root.walker instanceof BipedalWalker
                                                    ? 0.35
                                                    : (aHeavier ? 0.45 : 0.80));
                    Vector3d sepB =
                            new Vector3d(res.sepB())
                                    .mul(
                                            b.root.walker instanceof BipedalWalker
                                                    ? 0.35
                                                    : (bHeavier ? 0.45 : 0.80));
                    a.root.walker.applyCollisionImpulse(sepA, dvA, staggerA);
                    b.root.walker.applyCollisionImpulse(sepB, dvB, staggerB);
                    if (res.clashImpulse() >= 12.0) {
                        a.root.walker.sprint = false;
                        b.root.walker.sprint = false;
                    }
                    double strA =
                            KinematicRig.clamp(dvA.length() / 11.0, aHeavier ? 0.35 : 0.55, 1.0);
                    double strB =
                            KinematicRig.clamp(dvB.length() / 11.0, bHeavier ? 0.35 : 0.55, 1.0);
                    triggerReflex(a.root.walker, -nx, -nz, hitPartA.name, strA);
                    triggerReflex(b.root.walker, nx, nz, hitPartB.name, strB);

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

    private static Vector3d surfaceVelocity(TitanPart p, Vector3d hitAt) {
        double dt = p.poseInterval > 1e-4 ? p.poseInterval : 1.0 / 30.0;
        Vector3d v =
                new Vector3d(
                        (p.pos.x - p.previousPos.x) / dt,
                        (p.pos.y - p.previousPos.y) / dt,
                        (p.pos.z - p.previousPos.z) / dt);
        Quaterniond qd =
                new Quaterniond(p.rot).mul(new Quaterniond(p.previousRot).conjugate()).normalize();
        if (qd.w < 0) {
            qd.x = -qd.x;
            qd.y = -qd.y;
            qd.z = -qd.z;
            qd.w = -qd.w;
        }
        double vLen = Math.sqrt(qd.x * qd.x + qd.y * qd.y + qd.z * qd.z);
        if (vLen > 1e-5) {
            double ang = 2.0 * Math.atan2(vLen, qd.w) / dt;
            Vector3d omega = new Vector3d(qd.x / vLen * ang, qd.y / vLen * ang, qd.z / vLen * ang);
            Vector3d r = new Vector3d(hitAt).sub(p.pos);
            v.add(omega.cross(r));
        }
        return v;
    }

    private static void triggerReflex(
            TitanBody k, double wx, double wz, String partName, double strength) {
        double yaw = k.yaw();
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        double lx = wx * cy - wz * sy;
        double lz = wx * sy + wz * cy;
        k.reflex.hit(new Vector3d(lx, 0.0, lz), 0.2, 0.0, partName, strength);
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
