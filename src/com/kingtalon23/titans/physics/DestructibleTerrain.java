package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.StructuralMechanicsSolver.*;
import static com.kingtalon23.titans.physics.TerrainFracturePlanner.*;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.packets.world.BlockDamageCmd;
import com.hypixel.hytale.protocol.packets.world.UpdateBlockDamages;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanAttack;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.ChunkGridBudget;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.core.WorldBlockEditor;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;
import com.kingtalon23.titans.world.StoneTerrainAdapter;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

public final class DestructibleTerrain {
    static final int MAX_DEBRIS_GRIDS = 14;

    static final int MAX_TOTAL_GRIDS = 30;

    static final int MAX_STRESS_CELLS = 8192;

    static final double STRESS_DECAY_SEC = 20.0;

    static final double[] LEAD_FRACS = {0.33, 0.66, 1.0};

    static boolean displaceBlockToRimPublic(
            World w,
            SleepingTitanManager.Eye eye,
            int x,
            int y,
            int z,
            int id,
            double cx,
            double cz,
            double rad) {
        return displaceBlockToRim(w, eye, x, y, z, id, cx, cz, rad, BlockReleaseQueue.SILENT);
    }

    public static boolean pushObstacle(
            World w, TitanPart owner, int hx, int hy, int hz, double dx, double dz) {
        if (owner == null || !w.isAlive()) return false;
        TitanPart root = TitanEngine.root(owner);
        TitanBody k = root.walker;
        if (k == null
                || k.asleep()
                || root.dying != null
                || (k.shape != null && k.shape.kind == TitanSpecies.SLOTH)) return false;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        if (!eye.at(hx, hy, hz) || isPending(w, hx, hy, hz)) return false;
        int groundY = (int) Math.floor(k.groundY());
        int hitId = eye.blocks.get(hx, hy, hz);
        if (hitId <= 0 || classifyLive(hitId, hy, groundY) != KIND_STRUCTURE) return false;
        double len = Math.hypot(dx, dz);
        double mx = len > 1e-4 ? dx / len : Math.sin(k.yaw());
        double mz = len > 1e-4 ? dz / len : Math.cos(k.yaw());
        double rx = mz, rz = -mx;
        int halfW = Math.max(2, (int) Math.ceil(4.5 * k.scale));
        int maxH = Math.max(4, (int) Math.ceil(13.0 * k.scale));
        List<int[]> seam = new ArrayList<>();
        for (int lat = -halfW; lat <= halfW; lat++) {
            for (int dep = -1; dep <= 2; dep++) {
                int bx = (int) Math.floor(hx + 0.5 + mx * dep + rx * lat);
                int bz = (int) Math.floor(hz + 0.5 + mz * dep + rz * lat);
                for (int by = Math.max(groundY + 1, hy - 3); by <= groundY + maxH; by++) {
                    if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) continue;
                    int id = eye.blocks.get(bx, by, bz);
                    if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
                    if (!TitanCombatController.mayChange(w, eye, bx, by, bz)) continue;
                    seam.add(new int[] {bx, by, bz, id});
                    if (seam.size() >= 280) break;
                }
                if (seam.size() >= 280) break;
            }
            if (seam.size() >= 280) break;
        }
        if (seam.isEmpty()) return false;
        double intentSpd = Math.max(k.speed(), k.hasGoal ? (k.sprint ? 10.8 : 5.2) : 2.4);
        double force = computeForce(attachedBlocks(root), materialDensity(k), intentSpd);
        Vector3d sumVel =
                new Vector3d(
                        mx * intentSpd * seam.size(),
                        0.4 * seam.size(),
                        mz * intentSpd * seam.size());
        fractureStructure(w, root, seam, sumVel, force, false);
        return true;
    }

    static boolean displaceBlockToRim(
            World w,
            SleepingTitanManager.Eye eye,
            int x,
            int y,
            int z,
            int id,
            double cx,
            double cz,
            double rad,
            int flags) {
        BlockQuery rimQ =
                new BlockQuery() {
                    @Override
                    public int kind(int bx, int by, int bz) {
                        if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) return KIND_GROUND;
                        int bid = eye.blocks.get(bx, by, bz);
                        return (bid <= 0 || !TitanEngine.isSolid(bid)) ? KIND_AIR : KIND_GROUND;
                    }

                    @Override
                    public int id(int bx, int by, int bz) {
                        return eye.at(bx, by, bz) ? eye.blocks.get(bx, by, bz) : 0;
                    }
                };
        int[] dst = findDisplacementRim(x, y, z, cx, cz, rad, rimQ);
        if (dst == null || !TitanCombatController.mayChange(w, eye, dst[0], dst[1], dst[2]))
            return false;
        BlockReleaseQueue.set(w, dst[0], dst[1], dst[2], 0, id, 0, 0, BlockReleaseQueue.SILENT);
        BlockReleaseQueue.set(w, x, y, z, id, 0, 0, 0, flags);
        JoltPhysicsWorld.markDirty(w, dst[0], dst[1], dst[2]);
        JoltPhysicsWorld.markDirty(w, x, y, z);
        return true;
    }

    static final Map<World, Map<Long, Long>> PENDING_DETACH = new WeakHashMap<>();

    static final class DelayedRelease {
        final World w;
        final TitanPart part;
        final List<int[]> island;
        final double surf;
        final Vector3d launchV, spin;
        int ticksLeft;

        DelayedRelease(
                World w,
                TitanPart part,
                List<int[]> island,
                double surf,
                Vector3d launchV,
                Vector3d spin,
                int ticksLeft) {
            this.w = w;
            this.part = part;
            this.island = island;
            this.surf = surf;
            this.launchV = launchV;
            this.spin = spin;
            this.ticksLeft = ticksLeft;
        }
    }

    static final List<DelayedRelease> DELAYED_RELEASES = new ArrayList<>();

    static void tickDelayedReleases(World w) {
        if (DELAYED_RELEASES.isEmpty()) return;
        int releasedThisTick = 0;
        for (int i = DELAYED_RELEASES.size() - 1; i >= 0; i--) {
            DelayedRelease dr = DELAYED_RELEASES.get(i);
            if (dr.w != w) continue;
            if (dr.ticksLeft > 0) dr.ticksLeft--;
            if (dr.ticksLeft > 0 || releasedThisTick >= 1) continue;
            releasedThisTick++;
            DELAYED_RELEASES.remove(i);
            int cleared = 0;
            for (int[] c : dr.island) {
                BlockReleaseQueue.set(
                        w,
                        c[0],
                        c[1],
                        c[2],
                        c[3],
                        0,
                        0,
                        0,
                        cleared++ % 24 == 0 ? 0 : BlockReleaseQueue.SILENT);
                JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
            }
            sweepHangingFoliage(w, new SleepingTitanManager.Eye(w), dr.island);
            unmarkPending(w, dr.island);
            sweepFloatingOrphans(w, dr.island);
            if (dr.part.grid != null && dr.part.state != State.SETTLED) {
                DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, dr.part, null, dr.surf);
                RubbleBodySimulator.Body b = f.body(dr.part);
                if (b != null) {
                    b.v.set(dr.launchV);
                    b.w.set(dr.spin);
                    if (Double.isNaN(dr.surf)) {
                        depenetrateFromActiveTitans(dr.part, b);
                    }
                }
            }
        }
    }

    static void depenetrateFromActiveTitans(TitanPart debrisPart, RubbleBodySimulator.Body b) {
        double bestNeed = 0.0, bestOutX = 0.0, bestOutZ = 0.0, bestMinV = 0.0;
        for (TitanPart tp : TitanEngine.parts) {
            if (tp == debrisPart
                    || tp.grid == null
                    || (tp.state != State.ATTACHED && tp.state != State.HOVER)
                    || tp.blocks.size() < 4) continue;
            TitanPart tr = TitanEngine.root(tp);
            if (tr.walker == null
                    || tr.walker.asleep()
                    || tr.dying != null
                    || tr.walker instanceof FlyingBody) continue;
            double kRad = Math.max(1.4, Math.cbrt(tp.blocks.size()) * 0.55);
            double minSep = kRad + Math.min(2.2, b.radius * 0.45);
            double dx = b.x.x - tp.pos.x, dy = b.x.y - tp.pos.y, dz = b.x.z - tp.pos.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist >= minSep) continue;
            double need = Math.min(1.8, (minSep - dist) + 0.25);
            if (need <= bestNeed) continue;
            double fwdX = Math.sin(tr.walker.yaw()), fwdZ = Math.cos(tr.walker.yaw());
            double latX = b.x.x - tr.pos.x, latZ = b.x.z - tr.pos.z;
            double sideDot = latX * (-fwdZ) + latZ * fwdX;
            double sideSign = sideDot >= 0 ? 1.0 : -1.0;
            double outX = fwdX * 0.65 + (-fwdZ) * sideSign * 0.75;
            double outZ = fwdZ * 0.65 + fwdX * sideSign * 0.75;
            double outLen = Math.hypot(outX, outZ);
            if (outLen > 1e-4) {
                outX /= outLen;
                outZ /= outLen;
            }
            bestNeed = need;
            bestOutX = outX;
            bestOutZ = outZ;
            bestMinV = Math.max(2.8, tr.walker.speed() * 0.75 + 1.5);
        }
        if (bestNeed > 0.0) {
            b.x.add(bestOutX * bestNeed, 0.15, bestOutZ * bestNeed);
            debrisPart.pos.add(bestOutX * bestNeed, 0.15, bestOutZ * bestNeed);
            double curOutV = b.v.x * bestOutX + b.v.z * bestOutZ;
            if (curOutV < bestMinV) {
                b.v.add(bestOutX * (bestMinV - curOutV), 0.5, bestOutZ * (bestMinV - curOutV));
            }
        }
    }

    static void sweepFloatingOrphans(World w, List<int[]> cleared) {
        if (cleared == null || cleared.isEmpty() || !w.isAlive()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int minY = Integer.MAX_VALUE;
        for (int[] c : cleared) if (c[1] < minY) minY = c[1];
        int floorY = minY - 12;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        Set<Long> visited = new HashSet<>();
        int checked = 0;
        for (int[] c : cleared) {
            if (checked >= 96) break;
            for (int[] d : dirs) {
                int sx = c[0] + d[0], sy = c[1] + d[1], sz = c[2] + d[2];
                long sk = TitanShape.key(sx, sy, sz);
                if (visited.contains(sk) || !eye.at(sx, sy, sz) || isPending(w, sx, sy, sz))
                    continue;
                int sid = eye.blocks.get(sx, sy, sz);
                if (sid <= 0 || !TitanEngine.isSolid(sid)) continue;
                int skind = classifyLive(sid, sy, minY - 2);
                if (skind != KIND_STRUCTURE) continue;
                checked++;
                List<int[]> comp = new ArrayList<>(12);
                ArrayDeque<int[]> q = new ArrayDeque<>();
                visited.add(sk);
                int[] seed = new int[] {sx, sy, sz, sid};
                comp.add(seed);
                q.add(seed);
                boolean anchored = false;
                while (!q.isEmpty() && !anchored) {
                    int[] cur = q.poll();
                    if (comp.size() > 10) {
                        anchored = true;
                        break;
                    }
                    for (int[] nd : dirs) {
                        int nx = cur[0] + nd[0], ny = cur[1] + nd[1], nz = cur[2] + nd[2];
                        if (!eye.at(nx, ny, nz) || isPending(w, nx, ny, nz)) continue;
                        int nid = eye.blocks.get(nx, ny, nz);
                        if (nid <= 0 || !TitanEngine.isSolid(nid)) continue;
                        if (classifyLive(nid, ny, minY - 2) == KIND_GROUND) {
                            anchored = true;
                            break;
                        }
                        long nk = TitanShape.key(nx, ny, nz);
                        if (visited.add(nk)) {
                            int[] nc = new int[] {nx, ny, nz, nid};
                            comp.add(nc);
                            q.add(nc);
                        }
                    }
                }
                if (!anchored && !comp.isEmpty()) {
                    cascadeDrop(w, eye, comp, floorY);
                }
            }
        }
    }

    public static boolean isPending(World w, int x, int y, int z) {
        Map<Long, Long> map = PENDING_DETACH.get(w);
        if (map == null || map.isEmpty()) return false;
        Long exp = map.get(TitanShape.key(x, y, z));
        if (exp == null) return false;
        if (System.currentTimeMillis() > exp) {
            map.remove(TitanShape.key(x, y, z));
            return false;
        }
        return true;
    }

    static void markPending(World w, List<int[]> island) {
        Map<Long, Long> map = PENDING_DETACH.computeIfAbsent(w, k -> new HashMap<>());
        long exp = System.currentTimeMillis() + 5000L;
        for (int[] c : island) map.put(TitanShape.key(c[0], c[1], c[2]), exp);
    }

    static void unmarkPending(World w, List<int[]> island) {
        Map<Long, Long> map = PENDING_DETACH.get(w);
        if (map == null) return;
        for (int[] c : island) map.remove(TitanShape.key(c[0], c[1], c[2]));
    }

    static final class StressEntry {
        double value;
        double updatedAt;
    }

    static final Map<World, Map<Long, StressEntry>> stressByWorld = new WeakHashMap<>();

    static final Map<TitanPart, int[]> boundsCache = new WeakHashMap<>();

    static final Map<TitanPart, Double> lastIceCrustByRoot = new WeakHashMap<>();

    static final Map<World, List<double[]>> recentIceBreaks = new WeakHashMap<>();

    static final Map<World, List<CrackDisplay>> activeCracks = new WeakHashMap<>();

    record CrackDisplay(double expiresAt, int[] sec, short[] at) {}

    static final int[] COMPACT_IDS = new int[2];

    static boolean compactResolved;

    static int debrisSeq;

    public static void closed(World w) {
        stressByWorld.remove(w);
        activeCracks.remove(w);
        recentIceBreaks.remove(w);
        PENDING_DETACH.remove(w);
        DELAYED_RELEASES.removeIf(dr -> dr.w == w);
    }

    public static void clearAll() {
        DELAYED_RELEASES.clear();
        PENDING_DETACH.clear();
        pendingSpawnGrids = 0;
        ChunkGridBudget.resetPacing();
        secondaryCooldown.clear();
        lastIceCrustByRoot.clear();
    }

    static void recordIceBreak(World w, double x, double z) {
        double now = nowSec();
        List<double[]> list = recentIceBreaks.computeIfAbsent(w, ignored -> new ArrayList<>());
        list.removeIf(e -> now - e[2] > 14.0);
        list.add(new double[] {x, z, now});
    }

    public static boolean hasRecentIceBreakNear(World w, int x, int z, double radius) {
        List<double[]> list = recentIceBreaks.get(w);
        if (list == null || list.isEmpty()) return false;
        double now = nowSec(), r2 = radius * radius;
        for (int i = list.size() - 1; i >= 0; i--) {
            double[] e = list.get(i);
            if (now - e[2] > 14.0) continue;
            double dx = (x + 0.5) - e[0], dz = (z + 0.5) - e[1];
            if (dx * dx + dz * dz <= r2) return true;
        }
        return false;
    }

    static double nowSec() {
        return System.nanoTime() / 1e9;
    }

    static void resolveCompactIds() {
        if (compactResolved) return;
        compactResolved = true;
        try {
            COMPACT_IDS[0] = BlockType.getAssetMap().getIndex("Soil_Dirt");
            COMPACT_IDS[1] = BlockType.getAssetMap().getIndex("Soil_Dirt_Cold");
        } catch (Throwable ignored) {
        }
    }

    static int classifyLive(int id, int y, int groundY) {
        if (id <= 0) return KIND_AIR;
        String n = TitanEngine.blockName(id);
        if (!TitanEngine.isSolid(id)
                || n.startsWith("Plant_")
                || n.startsWith("Deco_")
                || (!n.startsWith("Soil_") && n.contains("Leaves"))) {
            return KIND_SOFT;
        }
        if (n.startsWith("Wood_")
                && (n.contains("Trunk")
                        || n.contains("Branch")
                        || n.contains("Plank")
                        || n.contains("Beam"))) {
            return KIND_STRUCTURE;
        }
        if (SkyAtmosphereAdapter.made(n)) return KIND_STRUCTURE;
        if (n.startsWith("Soil_")
                || n.startsWith("Sand_")
                || n.startsWith("Coral_")
                || n.startsWith("Mud_")
                || n.startsWith("Gravel_")
                || n.startsWith("Clay_")
                || n.startsWith("Snow_")
                || n.startsWith("Rock_Ice")
                || n.startsWith("Ice_")) {
            return KIND_GROUND;
        }
        if (y >= groundY) return KIND_STRUCTURE;
        return KIND_GROUND;
    }

    public static boolean isStandingStructureWall(int id, int y, int groundY) {
        return id > 0 && classifyLive(id, y, groundY) == KIND_STRUCTURE;
    }

    static Vector3d alignImpactVelocityWithMotion(
            Vector3d avgVel,
            boolean locomotionImpact,
            double bodyYaw,
            double bodySpeed,
            boolean sprinting) {
        Vector3d out = new Vector3d(avgVel);
        if (!locomotionImpact) return out;
        double fwdX = Math.sin(bodyYaw), fwdZ = Math.cos(bodyYaw);
        double minFwd = Math.max(bodySpeed, sprinting ? 6.2 : 3.2);
        double along = out.x * fwdX + out.z * fwdZ;
        if (along < minFwd) {
            double add = minFwd - along;
            out.x += fwdX * add;
            out.z += fwdZ * add;
        }
        return out;
    }

    static int[] boundsOf(TitanPart p) {
        return boundsCache.computeIfAbsent(
                p,
                part -> {
                    int ax = Integer.MAX_VALUE,
                            ay = ax,
                            az = ax,
                            bx = Integer.MIN_VALUE,
                            by = bx,
                            bz = bx;
                    for (TitanPart.Cell c : part.blocks) {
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

    static boolean isFootPart(TitanPart p) {
        return p.sole != null
                || p.name.endsWith("_foot")
                || (p.name.contains("leg_") && p.name.endsWith("_lower"));
    }

    static int attachedBlocks(TitanPart root) {
        int total = 0;
        for (TitanPart p : TitanEngine.parts) {
            if ((p.state == State.ATTACHED || p.state == State.HOVER)
                    && TitanEngine.root(p) == root) total += p.blocks.size();
        }
        return total;
    }

    static int pendingSpawnGrids = 0;

    static int countDebrisGrids() {
        int n = DELAYED_RELEASES.size() + pendingSpawnGrids;
        for (DebrisPhysicsManager f : DebrisPhysicsManager.all)
            if (f.felled() && !f.isSettling()) n++;
        return n;
    }

    static int countNearbyGrids(World w, Vector3d near) {
        int n = pendingSpawnGrids;
        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null || p.state == State.SETTLED) continue;
            DebrisPhysicsManager pf = DebrisPhysicsManager.of(p);
            if (pf != null && pf.isSettling()) continue;
            if (near == null || p.pos.distanceSquared(near) <= 160.0 * 160.0) n++;
        }
        return n;
    }

    static List<int[]> findProtrudingNub(int sx, int sy, int sz, BlockQuery q, int maxBlocks) {
        if (q.kind(sx, sy, sz) == KIND_AIR || q.kind(sx, sy, sz) == KIND_SOFT) return List.of();
        List<int[]> cap = new ArrayList<>(maxBlocks + 1);
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        seen.add(TitanShape.key(sx, sy, sz));
        queue.add(new int[] {sx, sy, sz, q.id(sx, sy, sz)});
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            cap.add(cur);
            if (cap.size() > maxBlocks) return List.of();
            int cx = cur[0], cy = cur[1], cz = cur[2];
            for (int d = 0; d < 6; d++) {
                int nx = cx + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int ny = cy + (d == 2 ? 1 : d == 3 ? -1 : 0);
                int nz = cz + (d == 4 ? 1 : d == 5 ? -1 : 0);
                if (ny < sy) continue;
                long nk = TitanShape.key(nx, ny, nz);
                if (!seen.add(nk)) continue;
                int nknd = q.kind(nx, ny, nz);
                if (nknd == KIND_AIR || nknd == KIND_SOFT) continue;
                queue.add(new int[] {nx, ny, nz, q.id(nx, ny, nz)});
            }
        }
        return cap;
    }

    public static void footstep(
            World w, TitanPart root, @Nullable KinematicRig.Limb l, Vector3d at, double run) {
        TitanBody k = root.walker;
        if (k == null
                || k.shape == null
                || k.shape.kind == TitanSpecies.SLOTH
                || TitanCombatController.nearSpawn(w, at)) return;
        double speed =
                Math.max(k.speed(), run * 3.8 + (l == null ? 6.5 : (k.hasGoal ? 1.85 : 0.0)));
        double force = computeForce(attachedBlocks(root), materialDensity(k), speed);
        if (force < 3.0) return;

        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        double rad =
                l == null
                        ? Math.min(8.0, 4.5 * k.scale)
                        : Math.max(1.8, Math.min(5.5, (l.half + Math.max(l.toe, -l.heel)) * 0.55));
        int cx = (int) Math.floor(at.x), cz = (int) Math.floor(at.z), cy = (int) Math.floor(at.y);
        int R = (int) Math.ceil(rad);
        resolveCompactIds();
        Map<Long, StressEntry> stressMap =
                stressByWorld.computeIfAbsent(w, ignored -> new HashMap<>());
        double tNow = nowSec();
        List<int[]> toCrack = new ArrayList<>();
        List<int[]> roofSeam = new ArrayList<>();
        List<int[]> crustSeam = new ArrayList<>();
        Set<Long> crustSeen = new HashSet<>();
        StoneTerrainAdapter fluidProbe = null;
        int depressed = 0;
        final int groundY = (int) Math.floor(k.groundY());
        BlockQuery nubQ =
                new BlockQuery() {
                    @Override
                    public int kind(int bx, int by, int bz) {
                        if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) return KIND_AIR;
                        return classifyLive(eye.blocks.get(bx, by, bz), by, groundY);
                    }

                    @Override
                    public int id(int bx, int by, int bz) {
                        return (eye.at(bx, by, bz) && !isPending(w, bx, by, bz))
                                ? eye.blocks.get(bx, by, bz)
                                : 0;
                    }
                };
        BlockQuery caveQ =
                new BlockQuery() {
                    @Override
                    public int kind(int bx, int by, int bz) {
                        if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) return KIND_AIR;
                        return classifyLive(eye.blocks.get(bx, by, bz), by, cy);
                    }

                    @Override
                    public int id(int bx, int by, int bz) {
                        return (eye.at(bx, by, bz) && !isPending(w, bx, by, bz))
                                ? eye.blocks.get(bx, by, bz)
                                : 0;
                    }
                };

        for (int x = cx - R; x <= cx + R; x++) {
            for (int z = cz - R; z <= cz + R; z++) {
                double dist = Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z);
                if (dist > rad) continue;
                for (int ny = cy + 4; ny >= cy; ny--) {
                    if (!eye.at(x, ny, z) || isPending(w, x, ny, z)) continue;
                    int nid = eye.blocks.get(x, ny, z);
                    if (nid <= 0
                            || !TitanEngine.isSolid(nid)
                            || classifyLive(nid, ny, groundY) != KIND_STRUCTURE) continue;
                    MaterialProps np = materialProps(BreakMaterial.of(nid));
                    if (force < np.compressiveYield() * 0.22) break;
                    List<int[]> nub = findProtrudingNub(x, ny, z, nubQ, 6);
                    if (!nub.isEmpty()) {
                        for (int[] c : nub) {
                            if (!TitanCombatController.mayChange(w, eye, c[0], c[1], c[2]))
                                continue;
                            displaceBlockToRim(
                                    w,
                                    eye,
                                    c[0],
                                    c[1],
                                    c[2],
                                    c[3],
                                    at.x,
                                    at.z,
                                    Math.max(1.8, rad * 0.75),
                                    depressed++ % 4 == 0 ? 0 : BlockReleaseQueue.SILENT);
                        }
                        SleepingTitanManager.dust(
                                es,
                                DebrisSnapshotManager.sort(nid) == DebrisSnapshotManager.WOOD
                                        ? "splinters"
                                        : "tear",
                                new Vector3d(x + 0.5, ny + 0.5, z + 0.5),
                                0.75,
                                TitanEngine.blockName(nid));
                    } else if (roofSeam.size() < 48
                            && ny <= cy + 1
                            && (l == null || force >= np.compressiveYield() * 0.45)) {
                        boolean hollowBelow = false;
                        for (int by = ny - 1; by >= ny - 3; by--) {
                            int bk = nubQ.kind(x, by, z);
                            if (bk == KIND_AIR || bk == KIND_SOFT) {
                                hollowBelow = true;
                                break;
                            }
                            if (bk == KIND_GROUND) break;
                        }
                        if (hollowBelow && TitanCombatController.mayChange(w, eye, x, ny, z)) {
                            roofSeam.add(new int[] {x, ny, z, nid});
                        }
                    }
                    break;
                }
                int topY = Integer.MIN_VALUE, topId = 0;
                for (int y = cy + 1; y >= cy - 3; y--) {
                    if (!eye.at(x, y, z)) continue;
                    int id = eye.blocks.get(x, y, z);
                    if (id > 0 && TitanEngine.isSolid(id)) {
                        int ck = classifyLive(id, y, cy);
                        if (ck == KIND_GROUND || ck == KIND_STRUCTURE) {
                            topY = y;
                            topId = id;
                            break;
                        }
                    }
                }
                if (topY == Integer.MIN_VALUE
                        || !TitanCombatController.mayChange(w, eye, x, topY, z)) continue;

                String topName = TitanEngine.blockName(topId);
                if (topName.startsWith("Rock_Ice") || topName.startsWith("Ice_")) {
                    int iceThickness = 0;
                    for (int d = 0; d < 4; d++) {
                        int py = topY - d;
                        if (!eye.at(x, py, z) || isPending(w, x, py, z)) break;
                        int pid = eye.blocks.get(x, py, z);
                        if (pid <= 0) break;
                        String pn = TitanEngine.blockName(pid);
                        if (!pn.startsWith("Rock_Ice") && !pn.startsWith("Ice_")) break;
                        iceThickness++;
                    }
                    boolean waterOrAirBelow = false;
                    if (iceThickness >= 1 && iceThickness <= 3) {
                        int belowY = topY - iceThickness;
                        if (eye.at(x, belowY, z)) {
                            int belowId = eye.blocks.get(x, belowY, z);
                            if (belowId <= 0 || !TitanEngine.isSolid(belowId)) {
                                waterOrAirBelow = true;
                            } else {
                                if (fluidProbe == null) fluidProbe = new StoneTerrainAdapter(w);
                                waterOrAirBelow = fluidProbe.wet(x, belowY, z);
                            }
                        }
                    }
                    if (shouldBreakThinIce(iceThickness, waterOrAirBelow, force)) {
                        double fwdX = Math.sin(k.yaw()), fwdZ = Math.cos(k.yaw());
                        Vector3d midBody = k.middle();
                        double baseCx = iceThickness == 1 ? 0.55 * x + 0.45 * midBody.x : x;
                        double baseCz = iceThickness == 1 ? 0.55 * z + 0.45 * midBody.z : z;
                        int leadCx =
                                (int) Math.round(baseCx + fwdX * (iceThickness == 1 ? 3.2 : 1.0));
                        int leadCz =
                                (int) Math.round(baseCz + fwdZ * (iceThickness == 1 ? 3.2 : 1.0));
                        int radIce = iceThickness == 1 ? 10 : 4;
                        int radSq = iceThickness == 1 ? 104 : 16;
                        int capIce = iceThickness == 1 ? 184 : 44;
                        for (int dx = -radIce; dx <= radIce && crustSeam.size() < capIce; dx++) {
                            for (int dz = -radIce;
                                    dz <= radIce && crustSeam.size() < capIce;
                                    dz++) {
                                if (dx * dx + dz * dz > radSq) continue;
                                for (int d = 0;
                                        d < iceThickness && crustSeam.size() < capIce;
                                        d++) {
                                    int ix = leadCx + dx, iy = topY - d, iz = leadCz + dz;
                                    long ik = TitanShape.key(ix, iy, iz);
                                    if (crustSeen.contains(ik)
                                            || !eye.at(ix, iy, iz)
                                            || isPending(w, ix, iy, iz)) continue;
                                    int iid = eye.blocks.get(ix, iy, iz);
                                    if (iid <= 0) continue;
                                    String iname = TitanEngine.blockName(iid);
                                    if (!iname.startsWith("Rock_Ice") && !iname.startsWith("Ice_"))
                                        continue;
                                    if (!TitanCombatController.mayChange(w, eye, ix, iy, iz))
                                        continue;
                                    crustSeen.add(ik);
                                    crustSeam.add(new int[] {ix, iy, iz, iid});
                                }
                            }
                        }
                        continue;
                    }
                } else if (force >= 10.0 && crustSeam.size() < 192) {
                    if (fluidProbe == null) fluidProbe = new StoneTerrainAdapter(w);
                    boolean underwaterShelf =
                            fluidProbe.wet(x, topY + 1, z)
                                    || fluidProbe.wet(x, topY - 1, z)
                                    || fluidProbe.wet(x, topY - 2, z);
                    int caveCrust =
                            underwaterShelf
                                    ? 0
                                    : probeThinCaveRoofThickness(x, topY, z, caveQ, force);
                    if (caveCrust > 0) {
                        for (int dx = -4; dx <= 4 && crustSeam.size() < 192; dx++) {
                            for (int dz = -4; dz <= 4 && crustSeam.size() < 192; dz++) {
                                if (dx * dx + dz * dz > 18) continue;
                                int ix = x + dx, iz = z + dz;
                                int localCrust =
                                        (dx == 0 && dz == 0)
                                                ? caveCrust
                                                : probeThinCaveRoofThickness(
                                                        ix, topY, iz, caveQ, force);
                                if (localCrust <= 0) continue;
                                for (int d = 0; d < localCrust && crustSeam.size() < 192; d++) {
                                    int iy = topY - d;
                                    long ck = TitanShape.key(ix, iy, iz);
                                    if (crustSeen.contains(ck)
                                            || !eye.at(ix, iy, iz)
                                            || isPending(w, ix, iy, iz)) continue;
                                    int cid = eye.blocks.get(ix, iy, iz);
                                    if (cid <= 0
                                            || !TitanCombatController.mayChange(w, eye, ix, iy, iz))
                                        continue;
                                    crustSeen.add(ck);
                                    crustSeam.add(new int[] {ix, iy, iz, cid});
                                }
                            }
                        }
                        continue;
                    }
                }

                BreakMaterial mat = BreakMaterial.of(topId);
                MaterialProps props = materialProps(mat);
                int resp = groundResponse(force * (1.0 - 0.35 * (dist / rad)), props.compactable());
                if (resp <= 0) continue;

                long key = TitanShape.key(x, topY, z);
                StressEntry se = stressMap.computeIfAbsent(key, ignored -> new StressEntry());
                se.value += force * (1.0 - 0.3 * (dist / rad));
                se.updatedAt = tNow;

                double yieldMult = k.scale >= 0.90 ? 0.85 : 1.55;
                if (resp == 1 || se.value < props.compressiveYield() * yieldMult) {
                    int pct =
                            (int)
                                    KinematicRig.clamp(
                                            24
                                                    + (se.value
                                                                    / Math.max(
                                                                            1.0,
                                                                            props
                                                                                    .compressiveYield()))
                                                            * 34,
                                            18,
                                            72);
                    toCrack.add(new int[] {x, topY, z, pct});
                } else if (resp >= 2 && props.compactable() && COMPACT_IDS[0] > 0) {
                    String bname = TitanEngine.blockName(topId);
                    if (bname.contains("Grass")) {
                        BlockReleaseQueue.set(
                                w,
                                x,
                                topY,
                                z,
                                topId,
                                COMPACT_IDS[0],
                                0,
                                0,
                                depressed++ % 10 == 0 ? 0 : BlockReleaseQueue.SILENT);
                    }
                    toCrack.add(new int[] {x, topY, z, resp >= 3 ? 65 : 50});
                } else if (resp >= 3) {
                    toCrack.add(new int[] {x, topY, z, 65});
                }
            }
        }
        if (!toCrack.isEmpty()) {
            toCrack.removeIf(c -> {
                String nm = TitanEngine.blockName(c[3]);
                return nm.startsWith("Rock_Ice") || nm.startsWith("Ice_") || nm.startsWith("Snow_");
            });
            if (!toCrack.isEmpty()) showCracks(w, toCrack, 10.0);
        }
        if (!roofSeam.isEmpty()) {
            double stompSpeed = Math.max(6.0, speed);
            fractureStructure(
                    w,
                    root,
                    roofSeam,
                    new Vector3d(0, -stompSpeed * roofSeam.size(), 0),
                    force,
                    true);
        }
        if (!crustSeam.isEmpty()) {
            collapseCrustSlab(w, root, crustSeam);
        }
        if (stressMap.size() > MAX_STRESS_CELLS) pruneStress(stressMap, tNow);
    }

    static void collapseCrustSlab(World w, TitanPart root, List<int[]> crustBlocks) {
        if (root.walker == null || crustBlocks.isEmpty()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d impactPt = new Vector3d();
        for (int[] c : crustBlocks) impactPt.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        impactPt.div(crustBlocks.size());
        double rawSurf = root.walker.surface();
        if (Double.isNaN(rawSurf)) {
            StoneTerrainAdapter probe = new StoneTerrainAdapter(w);
            for (int[] c : crustBlocks) {
                if (probe.wet(c[0], c[1] - 1, c[2]) || probe.wet(c[0], c[1] - 2, c[2])) {
                    rawSurf = c[1] - 0.15;
                    break;
                }
            }
        }
        final double surf = rawSurf;
        if (!Double.isNaN(surf)) recordIceBreak(w, impactPt.x, impactPt.z);

        if (crustBlocks.size() < 4) {
            if (!Double.isNaN(surf)) {
                for (int[] c : crustBlocks) {
                    BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                }
                SleepingTitanManager.sea(
                        w, "splash", new Vector3d(impactPt.x, surf, impactPt.z), 0.75, surf);
            } else {
                cascadeDrop(w, eye, crustBlocks, (int) Math.floor(impactPt.y) - 12);
                SleepingTitanManager.dust(
                        es, "tear", impactPt, 0.85, TitanEngine.blockName(crustBlocks.get(0)[3]));
            }
            return;
        }

        int target =
                !Double.isNaN(surf)
                        ? Math.max(2, Math.min(4, crustBlocks.size() / 24))
                        : Math.max(2, Math.min(4, (crustBlocks.size() + 6) / 11));
        List<List<int[]>> chunks =
                target == 1
                        ? List.of(crustBlocks)
                        : voronoiSplit(crustBlocks, impactPt, target, TitanEngine.rng.nextLong());
        for (List<int[]> chunk : chunks) {
            if (chunk.size() < 4) {
                if (!Double.isNaN(surf)) {
                    for (int[] c : chunk) {
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                    }
                } else {
                    cascadeDrop(w, eye, chunk, (int) Math.floor(impactPt.y) - 12);
                }
                continue;
            }
            int activeDebris = countDebrisGrids();
            int totalGrids = countNearbyGrids(w, impactPt);
            int gridCap = !Double.isNaN(surf) ? 30 : MAX_TOTAL_GRIDS;
            int debrisCap = !Double.isNaN(surf) ? 14 : MAX_DEBRIS_GRIDS;
            if (activeDebris >= debrisCap || totalGrids >= gridCap) {
                if (!DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS)) {
                    DebrisPhysicsManager.forceSettleOldest(w);
                }
                activeDebris = countDebrisGrids();
                totalGrids = countNearbyGrids(w, impactPt);
            }
            if (activeDebris >= debrisCap || totalGrids >= gridCap) {
                if (!Double.isNaN(surf)) {
                    int step = Math.max(1, chunk.size() / 10);
                    for (int idx = 0; idx < chunk.size(); idx++) {
                        int[] c = chunk.get(idx);
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                        if (idx % step == 0) {
                            String key = TitanEngine.blockName(c[3]);
                            Vector3d bpos = new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                            Vector3d outV =
                                    new Vector3d(
                                            (bpos.x - impactPt.x) * 0.45,
                                            2.2 + TitanEngine.rng.nextDouble() * 1.8,
                                            (bpos.z - impactPt.z) * 0.45);
                            Vector3d bspin =
                                    new Vector3d(
                                            (TitanEngine.rng.nextDouble() - 0.5) * 3.0,
                                            (TitanEngine.rng.nextDouble() - 0.5) * 2.0,
                                            (TitanEngine.rng.nextDouble() - 0.5) * 3.0);
                            BlockEntityPool.spawn(
                                    w,
                                    es,
                                    key,
                                    c[3],
                                    bpos,
                                    new Quaterniond(),
                                    outV,
                                    bspin,
                                    0.92f,
                                    false);
                        }
                    }
                    SleepingTitanManager.sea(
                            w, "splash", new Vector3d(impactPt.x, surf, impactPt.z), 0.9, surf);
                } else {
                    cascadeDrop(w, eye, chunk, (int) Math.floor(impactPt.y) - 12);
                }
                continue;
            }
            List<int[]> meshChunk = chunk;
            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            double mx = 0, my = 0, mz = 0;
            for (int[] c : meshChunk) {
                ax = Math.min(ax, c[0]);
                ay = Math.min(ay, c[1]);
                az = Math.min(az, c[2]);
                bx = Math.max(bx, c[0]);
                by = Math.max(by, c[1]);
                bz = Math.max(bz, c[2]);
                mx += c[0] + 0.5;
                my += c[1] + 0.5;
                mz += c[2] + 0.5;
            }
            if (bx - ax >= 58 || by - ay >= 58 || bz - az >= 58) continue;
            List<TitanPart.Cell> cells = new ArrayList<>(meshChunk.size());
            for (int[] c : meshChunk) {
                int rot =
                        eye.at(c[0], c[1], c[2])
                                ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                : 0;
                cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
            }
            Vector3d mid =
                    new Vector3d(
                            mx / meshChunk.size(), my / meshChunk.size(), mz / meshChunk.size());
            int floeHeight = by - ay + 1;
            if (!Double.isNaN(surf)) {
                mid.y = floeHeight >= 2 ? surf - 0.10 : surf - 0.05;
            }
            double heaveY = Double.isNaN(surf) ? -1.2 : -0.15;
            double radialScale = Double.isNaN(surf) ? 0.45 : 0.35;
            Vector3d launchV =
                    new Vector3d(
                            (mid.x - impactPt.x) * radialScale,
                            heaveY,
                            (mid.z - impactPt.z) * radialScale);
            Vector3d spin =
                    Double.isNaN(surf)
                            ? new Vector3d(
                                    (TitanEngine.rng.nextDouble() - 0.5) * 0.85,
                                    0,
                                    (TitanEngine.rng.nextDouble() - 0.5) * 0.85)
                            : new Vector3d(0, (TitanEngine.rng.nextDouble() - 0.5) * 0.35, 0);
            if (Double.isNaN(surf))
                SleepingTitanManager.dust(
                        es, "tear", mid, 0.7, TitanEngine.blockName(chunk.get(0)[3]));
            else
                SleepingTitanManager.sea(w, "splash", new Vector3d(mid.x, surf, mid.z), 0.95, surf);
            boolean brief = TitanEngine.brief;
            TitanEngine.brief = false;
            String label =
                    "dtv2_crust_"
                            + (++debrisSeq)
                            + "_"
                            + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.')));
            markPending(w, chunk);
            pendingSpawnGrids++;
            TitanEngine.createPart(
                    w,
                    es,
                    label,
                    cells,
                    null,
                    null,
                    new Vector3d(mid).sub(ax, ay, az),
                    List.of(),
                    "elite",
                    mid,
                    new Quaterniond(),
                    null,
                    null,
                    r -> {},
                    q -> {
                        pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                        q.pos.set(mid);
                        q.rot.identity();
                        DELAYED_RELEASES.add(
                                new DelayedRelease(w, q, chunk, surf, launchV, spin, 4));
                    });
            TitanEngine.brief = brief;
        }
    }

    public static void tick(World w) {
        tickDelayedReleases(w);
        double tNow = nowSec();
        List<CrackDisplay> cracks = activeCracks.get(w);
        if (cracks != null) {
            cracks.removeIf(c -> {
                if (tNow <= c.expiresAt()) return false;
                sendCrackPacket(w, c.sec(), c.at(), null);
                return true;
            });
        }

        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d corner = new Vector3d(),
                local = new Vector3d(),
                partVel = new Vector3d(),
                partAng = new Vector3d(),
                voxelArm = new Vector3d(),
                voxelVel = new Vector3d();
        Quaterniond dqRot = new Quaterniond();
        Map<TitanPart, List<int[]>> seamsByRoot = new HashMap<>();
        Map<TitanPart, List<int[]>> carvedByRoot = new HashMap<>();
        Map<TitanPart, List<int[]>> iceCrustByRoot = new HashMap<>();
        Set<Long> iceCrustSeen = new HashSet<>();
        StoneTerrainAdapter iceFluidProbe = null;
        Map<TitanPart, Vector3d> velByRoot = new HashMap<>();
        Map<TitanPart, Double> forceByRoot = new HashMap<>();
        Map<TitanPart, Double> recoilByRoot = new HashMap<>();
        Map<TitanPart, List<int[]>> resistCracks = new HashMap<>();
        Map<TitanPart, Integer> softCountByRoot = new HashMap<>();
        Map<TitanPart, Integer> carveCountByRoot = new HashMap<>();
        Set<TitanPart> footHitRoots = new HashSet<>();

        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null
                    || (p.state != State.ATTACHED && p.state != State.HOVER)
                    || p.blocks.isEmpty()) continue;
            TitanPart root = TitanEngine.root(p);
            TitanBody k = root.walker;
            if (k == null
                    || k.asleep()
                    || root.dying != null
                    || (k.shape != null && k.shape.kind == TitanSpecies.SLOTH)) continue;

            double dt = p.poseInterval > 1e-4 ? p.poseInterval : 1.0 / 30.0;
            partVel.set(p.pos).sub(p.previousPos).div(dt);
            dqRot.set(p.rot).mul(new Quaterniond(p.previousRot).conjugate()).normalize();
            double rotAngle = 2.0 * Math.acos(Math.max(-1.0, Math.min(1.0, Math.abs(dqRot.w))));
            double sinHalf = Math.sqrt(Math.max(0.0, 1.0 - dqRot.w * dqRot.w));
            if (sinHalf > 1e-5 && rotAngle > 1e-5 && rotAngle < 2.2) {
                double angScale = (dqRot.w < 0 ? -rotAngle : rotAngle) / (sinHalf * dt);
                partAng.set(dqRot.x * angScale, dqRot.y * angScale, dqRot.z * angScale);
            } else {
                partAng.zero();
            }
            double bodySpd = k.speed();
            double intentSpd =
                    (k.hasGoal && (k.recoilTimer <= 0.05 || k.structureCrusher()))
                            ? (k.sprint ? 9.6 : 4.6)
                            : 0.0;

            int[] b = boundsOf(p);
            if (b[0] > b[3]) continue;
            double maxLever =
                    Math.max(
                            2.0,
                            Math.hypot(
                                    Math.max(
                                            Math.abs(b[0] - p.pivot.x), Math.abs(b[3] - p.pivot.x)),
                                    Math.hypot(
                                            Math.max(
                                                    Math.abs(b[1] - p.pivot.y),
                                                    Math.abs(b[4] - p.pivot.y)),
                                            Math.max(
                                                    Math.abs(b[2] - p.pivot.z),
                                                    Math.abs(b[5] - p.pivot.z)))));
            double tipRotSpd = partAng.length() * maxLever;
            double speed =
                    Math.max(Math.max(partVel.length(), tipRotSpd), Math.max(bodySpd, intentSpd));
            if (speed < 0.25 && partAng.lengthSquared() < 1e-4) continue;

            boolean foot = isFootPart(p);
            String pShort = p.name.substring(p.name.lastIndexOf('.') + 1);
            TitanAttack activeStrike = root.fight == null ? null : root.fight.strikes();
            boolean secondaryAppendage =
                    (pShort.startsWith("tail")
                                    || pShort.startsWith("antenna")
                                    || pShort.startsWith("whisker")
                                    || pShort.startsWith("trunk"))
                            && (activeStrike == null || !activeStrike.uses(p.name));
            int groundY;
            if (k instanceof FlyingBody) {
                double gTop =
                        TitanEngine.groundTop(
                                w,
                                (int) Math.floor(root.pos.x),
                                (int) Math.floor(root.pos.z),
                                (int) Math.floor(root.pos.y),
                                (int) Math.floor(root.pos.y) - 64);
                groundY =
                        Double.isNaN(gTop) ? (int) Math.floor(k.groundY()) : (int) Math.floor(gTop);
            } else {
                groundY = (int) Math.floor(k.groundY());
            }
            double density = materialDensity(k);
            int totalBlocks = attachedBlocks(root);
            int effPartBlocks =
                    secondaryAppendage
                            ? Math.min(totalBlocks, Math.max(420, p.blocks.size() * 6))
                            : totalBlocks;
            double force = computeForce(effPartBlocks, density, speed);

            double minX = 1e9, minY = 1e9, minZ = 1e9, maxX = -1e9, maxY = -1e9, maxZ = -1e9;
            double leadCap = (k instanceof FlyingBody) ? 7.50 : 0.42;
            double leadX =
                    KinematicRig.clamp(
                            partVel.x * dt * (k instanceof FlyingBody ? 6.0 : 1.0),
                            -leadCap,
                            leadCap);
            double leadZ =
                    KinematicRig.clamp(
                            partVel.z * dt * (k instanceof FlyingBody ? 6.0 : 1.0),
                            -leadCap,
                            leadCap);
            double effVx = partVel.x, effVy = partVel.y, effVz = partVel.z;
            double moveSpd = Math.max(bodySpd, intentSpd);
            if (moveSpd >= 0.8) {
                double rdx = root.pos.x - root.previousPos.x;
                double rdz = root.pos.z - root.previousPos.z;
                double rLen = Math.hypot(rdx, rdz);
                double mx = rLen > 0.02 ? rdx / rLen : Math.sin(k.yaw());
                double mz = rLen > 0.02 ? rdz / rLen : Math.cos(k.yaw());
                double maxLead = (k instanceof FlyingBody) ? 6.50 : 0.35;
                double minLead = KinematicRig.clamp(moveSpd * dt, 0.12, maxLead);
                double leadAlong = leadX * mx + leadZ * mz;
                if (leadAlong < minLead) {
                    double add = minLead - leadAlong;
                    leadX = KinematicRig.clamp(leadX + mx * add, -leadCap, leadCap);
                    leadZ = KinematicRig.clamp(leadZ + mz * add, -leadCap, leadCap);
                }
                double velAlong = effVx * mx + effVz * mz;
                if (velAlong < moveSpd * 0.75) {
                    double addV = moveSpd * 0.85 - velAlong;
                    effVx += mx * addV;
                    effVz += mz * addV;
                }
            }
            for (int i = 0; i < 8; i++) {
                double lx = ((i & 1) == 0 ? b[0] : b[3]) - p.pivot.x;
                double ly = ((i & 2) == 0 ? b[1] : b[4]) - p.pivot.y;
                double lz = ((i & 4) == 0 ? b[2] : b[5]) - p.pivot.z;
                p.rot.transform(corner.set(lx, ly, lz)).add(p.pos);
                minX = Math.min(minX, Math.min(corner.x, corner.x + leadX));
                maxX = Math.max(maxX, Math.max(corner.x, corner.x + leadX));
                minY = Math.min(minY, corner.y);
                maxY = Math.max(maxY, corner.y);
                minZ = Math.min(minZ, Math.min(corner.z, corner.z + leadZ));
                maxZ = Math.max(maxZ, Math.max(corner.z, corner.z + leadZ));
            }
            int x0 = (int) Math.floor(minX), x1 = (int) Math.ceil(maxX);
            int y0 = Math.max((int) Math.floor(minY), foot ? groundY - 1 : groundY - 2);
            int y1 = (int) Math.ceil(maxY);
            int z0 = (int) Math.floor(minZ), z1 = (int) Math.ceil(maxZ);
            if (x1 - x0 > 48 || y1 - y0 > 48 || z1 - z0 > 48) continue;

            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    for (int y = y0; y <= y1; y++) {
                        if (!eye.at(x, y, z)) continue;
                        int id = eye.blocks.get(x, y, z);
                        if (id <= 0) continue;
                        int kind = classifyLive(id, y, groundY);
                        if (kind == KIND_AIR) continue;
                        if (kind == KIND_GROUND && foot && y <= groundY + 1) {
                            String gCheck = TitanEngine.blockName(id);
                            if (!gCheck.startsWith("Rock_Ice") && !gCheck.startsWith("Ice_"))
                                continue;
                        }

                        p.rot.transformInverse(local.set(x + 0.5, y + 0.5, z + 0.5).sub(p.pos))
                                .add(p.pivot);
                        int lx = (int) Math.floor(local.x),
                                ly = (int) Math.floor(local.y),
                                lz = (int) Math.floor(local.z);
                        boolean directContact = p.blockAt(lx, ly, lz) > 0;
                        boolean hitPart = directContact;
                        if (!hitPart && (Math.abs(leadX) >= 0.25 || Math.abs(leadZ) >= 0.25)) {
                            for (double frac : LEAD_FRACS) {
                                p.rot.transformInverse(
                                                local.set(
                                                                x + 0.5 - leadX * frac,
                                                                y + 0.5,
                                                                z + 0.5 - leadZ * frac)
                                                        .sub(p.pos))
                                        .add(p.pivot);
                                int flx = (int) Math.floor(local.x),
                                        fly = (int) Math.floor(local.y),
                                        flz = (int) Math.floor(local.z);
                                if (p.blockAt(flx, fly, flz) > 0
                                        || (!foot
                                                && (p.blockAt(flx, fly - 1, flz) > 0
                                                        || p.blockAt(flx, fly + 1, flz) > 0))) {
                                    hitPart = true;
                                    break;
                                }
                            }
                        }
                        if (!hitPart) continue;
                        if (!TitanCombatController.mayChange(w, eye, x, y, z)
                                || TitanCombatController.nearSpawn(
                                        w, new Vector3d(x + 0.5, y + 0.5, z + 0.5))) continue;

                        if (kind == KIND_SOFT) {
                            int sc = softCountByRoot.getOrDefault(root, 0);
                            if (sc < 32) {
                                softCountByRoot.put(root, sc + 1);
                                BlockReleaseQueue.set(
                                        w, x, y, z, id, 0, 0, 0, BlockReleaseQueue.SILENT);
                                if (sc % 4 == 0)
                                    SleepingTitanManager.dust(
                                            es,
                                            "leaves",
                                            new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                                            0.7,
                                            TitanEngine.blockName(id));
                            }
                            continue;
                        }

                        MaterialProps props = materialProps(BreakMaterial.of(id));
                        voxelArm.set(x + 0.5 - p.pos.x, y + 0.5 - p.pos.y, z + 0.5 - p.pos.z);
                        voxelVel.set(partAng).cross(voxelArm).add(effVx, effVy, effVz);
                        double voxelForce =
                                secondaryAppendage
                                        ? computeForce(
                                                effPartBlocks,
                                                density,
                                                Math.max(0.4, voxelVel.length()))
                                        : Math.max(
                                                force,
                                                computeForce(
                                                        effPartBlocks, density, voxelVel.length()));
                        if (kind == KIND_GROUND) {
                            String gName = TitanEngine.blockName(id);
                            boolean isIceSurface =
                                    gName.startsWith("Rock_Ice") || gName.startsWith("Ice_");
                            boolean idleWalkArm =
                                    !isIceSurface
                                            && pShort.startsWith("arm_")
                                            && activeStrike == null
                                            && k.upright()
                                            && y <= groundY + 2;
                            boolean airbornePassiveWing =
                                    (k instanceof FlyingBody fl)
                                            && fl.flies()
                                            && pShort.startsWith("wing_")
                                            && (activeStrike == null || !activeStrike.gouges());
                            if (idleWalkArm || airbornePassiveWing) continue;
                            if (isIceSurface && !isPending(w, x, y, z)) {
                                if ((!directContact && !pShort.startsWith("arm_"))
                                        || voxelForce < 2.5) continue;
                                if (iceFluidProbe == null)
                                    iceFluidProbe = new StoneTerrainAdapter(w);
                                if (iceFluidProbe.wet(x, y - 1, z)
                                        || iceFluidProbe.wet(x, y - 2, z)) {
                                    List<int[]> ic =
                                            iceCrustByRoot.computeIfAbsent(
                                                    root, ignored -> new ArrayList<>());
                                    boolean thinSheet =
                                            iceFluidProbe.wet(x, y - 1, z)
                                                    && (!eye.at(x, y + 1, z)
                                                            || eye.blocks.get(x, y + 1, z) <= 0);
                                    double fwdX = Math.sin(k.yaw()), fwdZ = Math.cos(k.yaw());
                                    Vector3d midBody = k.middle();
                                    int leadCx =
                                            thinSheet
                                                    ? (int)
                                                            Math.round(
                                                                    0.50 * x
                                                                            + 0.50 * midBody.x
                                                                            + fwdX * 3.5)
                                                    : x;
                                    int leadCz =
                                            thinSheet
                                                    ? (int)
                                                            Math.round(
                                                                    0.50 * z
                                                                            + 0.50 * midBody.z
                                                                            + fwdZ * 3.5)
                                                    : z;
                                    int radIce = thinSheet ? 11 : 4;
                                    int radSq = thinSheet ? 122 : 18;
                                    int capIce = thinSheet ? 216 : 48;
                                    int limbCap = thinSheet ? 216 : 28;
                                    int limbAdded = 0;
                                    for (int dx = -radIce;
                                            dx <= radIce
                                                    && limbAdded < limbCap
                                                    && ic.size() < capIce;
                                            dx++) {
                                        for (int dz = -radIce;
                                                dz <= radIce
                                                        && limbAdded < limbCap
                                                        && ic.size() < capIce;
                                                dz++) {
                                            if (dx * dx + dz * dz > radSq) continue;
                                            for (int dy = (thinSheet ? 0 : 1);
                                                    dy >= (thinSheet ? 0 : -1)
                                                            && limbAdded < limbCap
                                                            && ic.size() < capIce;
                                                    dy--) {
                                                int ix = leadCx + dx, iy = y + dy, iz = leadCz + dz;
                                                long ik = TitanShape.key(ix, iy, iz);
                                                if (iceCrustSeen.contains(ik)
                                                        || !eye.at(ix, iy, iz)
                                                        || isPending(w, ix, iy, iz)) continue;
                                                int iid = eye.blocks.get(ix, iy, iz);
                                                if (iid <= 0) continue;
                                                String iname = TitanEngine.blockName(iid);
                                                if (!iname.startsWith("Rock_Ice")
                                                        && !iname.startsWith("Ice_")) continue;
                                                if (!TitanCombatController.mayChange(
                                                        w, eye, ix, iy, iz)) continue;
                                                iceCrustSeen.add(ik);
                                                ic.add(new int[] {ix, iy, iz, iid});
                                                limbAdded++;
                                            }
                                        }
                                    }
                                    continue;
                                }
                            }
                            int cc = carveCountByRoot.getOrDefault(root, 0);
                            if (cc < 64 && voxelForce >= props.shearStrength() * 0.35) {
                                if (iceFluidProbe == null)
                                    iceFluidProbe = new StoneTerrainAdapter(w);
                                if (iceFluidProbe.wet(x, y, z)
                                        || iceFluidProbe.wet(x, y + 1, z)
                                        || iceFluidProbe.wet(x + 1, y, z)
                                        || iceFluidProbe.wet(x - 1, y, z)
                                        || iceFluidProbe.wet(x, y, z + 1)
                                        || iceFluidProbe.wet(x, y, z - 1)) continue;
                                carveCountByRoot.put(root, cc + 1);
                                if (!displaceBlockToRim(
                                        w,
                                        eye,
                                        x,
                                        y,
                                        z,
                                        id,
                                        p.pos.x,
                                        p.pos.z,
                                        2.4,
                                        cc % 8 == 0 ? 0 : BlockReleaseQueue.SILENT)) {
                                    BlockReleaseQueue.set(
                                            w,
                                            x,
                                            y,
                                            z,
                                            id,
                                            0,
                                            0,
                                            0,
                                            cc % 8 == 0 ? 0 : BlockReleaseQueue.SILENT);
                                    JoltPhysicsWorld.markDirty(w, x, y, z);
                                }
                                if (cc % 5 == 0)
                                    SleepingTitanManager.dust(
                                            es,
                                            "tear",
                                            new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                                            0.85,
                                            TitanEngine.blockName(id));
                                carvedByRoot
                                        .computeIfAbsent(root, ignored -> new ArrayList<>())
                                        .add(new int[] {x, y, z, id});
                                velByRoot
                                        .computeIfAbsent(root, ignored -> new Vector3d())
                                        .add(voxelVel.x, Math.max(0.5, voxelVel.y), voxelVel.z);
                            }
                            continue;
                        }

                        int nubCeiling = foot ? groundY + 2 : groundY + 1;
                        if (y <= nubCeiling
                                && voxelForce >= props.compressiveYield() * 0.30
                                && !isPending(w, x, y, z)) {
                            final int gY = groundY;
                            BlockQuery nubQ =
                                    new BlockQuery() {
                                        @Override
                                        public int kind(int bx, int by, int bz) {
                                            if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz))
                                                return KIND_AIR;
                                            return classifyLive(eye.blocks.get(bx, by, bz), by, gY);
                                        }

                                        @Override
                                        public int id(int bx, int by, int bz) {
                                            return (eye.at(bx, by, bz) && !isPending(w, bx, by, bz))
                                                    ? eye.blocks.get(bx, by, bz)
                                                    : 0;
                                        }
                                    };
                            List<int[]> nub = findProtrudingNub(x, y, z, nubQ, 3);
                            if (!nub.isEmpty() && nub.size() <= 3) {
                                for (int[] c : nub) {
                                    if (!TitanCombatController.mayChange(w, eye, c[0], c[1], c[2]))
                                        continue;
                                    displaceBlockToRim(
                                            w,
                                            eye,
                                            c[0],
                                            c[1],
                                            c[2],
                                            c[3],
                                            p.pos.x,
                                            p.pos.z,
                                            2.2,
                                            BlockReleaseQueue.SILENT);
                                }
                                continue;
                            }
                        }

                        if (secondaryAppendage && voxelForce < props.shearStrength() * 0.22)
                            continue;
                        List<int[]> seam =
                                seamsByRoot.computeIfAbsent(root, ignored -> new ArrayList<>());
                        if (seam.size() < 1100) {
                            seam.add(new int[] {x, y, z, id});
                            velByRoot
                                    .computeIfAbsent(root, ignored -> new Vector3d())
                                    .add(voxelVel.x, voxelVel.y, voxelVel.z);
                            forceByRoot.merge(root, voxelForce, Math::max);
                            if (foot) footHitRoots.add(root);
                        }
                    }
                }
            }
        }

        for (List<int[]> rc : resistCracks.values()) showCracks(w, rc, 8.0);

        if (!seamsByRoot.isEmpty()) {
            for (Map.Entry<TitanPart, List<int[]>> e : seamsByRoot.entrySet()) {
                fractureStructure(
                        w,
                        e.getKey(),
                        e.getValue(),
                        velByRoot.get(e.getKey()),
                        forceByRoot.getOrDefault(e.getKey(), 10.0),
                        footHitRoots.contains(e.getKey()));
            }
        }
        if (!iceCrustByRoot.isEmpty()) {
            for (Map.Entry<TitanPart, List<int[]>> e : iceCrustByRoot.entrySet()) {
                double prev = lastIceCrustByRoot.getOrDefault(e.getKey(), -1e9);
                if (tNow - prev < 0.85) continue;
                lastIceCrustByRoot.put(e.getKey(), tNow);
                collapseCrustSlab(w, e.getKey(), e.getValue());
            }
        }
        if (!carvedByRoot.isEmpty()) {
            for (Map.Entry<TitanPart, List<int[]>> e : carvedByRoot.entrySet()) {
                collapseOverhangs(
                        w,
                        e.getKey(),
                        e.getValue(),
                        velByRoot.getOrDefault(e.getKey(), new Vector3d()));
            }
        }
    }

    static void fractureStructure(
            World w,
            TitanPart root,
            List<int[]> rawSeam,
            Vector3d sumVel,
            double impactForce,
            boolean footHit) {
        if (root.walker == null || rawSeam.isEmpty()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        Vector3d impactPt = new Vector3d();
        for (int[] c : rawSeam) impactPt.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        impactPt.div(Math.max(1, rawSeam.size()));
        int rawGroundY = (int) Math.floor(root.walker.groundY());
        if (root.walker instanceof FlyingBody) {
            int ixG = (int) Math.floor(impactPt.x),
                    hyG = (int) Math.floor(impactPt.y),
                    izG = (int) Math.floor(impactPt.z);
            int localG = Integer.MIN_VALUE;
            for (int y = hyG; y >= hyG - 28; y--) {
                if (!eye.at(ixG, y, izG)) continue;
                int gid = eye.blocks.get(ixG, y, izG);
                if (gid <= 0) continue;
                String gnm = TitanEngine.blockName(gid);
                if (gnm.startsWith("Soil_")
                        || gnm.startsWith("Sand_")
                        || gnm.startsWith("Coral_")
                        || gnm.startsWith("Mud_")
                        || gnm.startsWith("Gravel_")
                        || gnm.startsWith("Clay_")
                        || gnm.startsWith("Snow_")
                        || gnm.startsWith("Rock_Ice")
                        || gnm.startsWith("Ice_")) {
                    localG = y;
                    break;
                }
            }
            if (localG != Integer.MIN_VALUE) rawGroundY = localG;
        }
        final int groundY = rawGroundY;
        double rawSurf = root.walker.surface();
        if (Double.isNaN(rawSurf)) {
            int ix = (int) Math.floor(impactPt.x),
                    iy = (int) Math.floor(impactPt.y),
                    iz = (int) Math.floor(impactPt.z);
            StoneTerrainAdapter probe = new StoneTerrainAdapter(w);
            if (probe.wet(ix, iy - 1, iz) || probe.wet(ix, iy - 2, iz)) {
                rawSurf = iy - 0.15;
            }
        }
        final double surf = rawSurf;

        TitanBody wk = root.walker;
        boolean locoImpact =
                !(wk instanceof FlyingBody)
                        && (wk.hasGoal || wk.speed() > 0.30)
                        && (root.fight == null || root.fight.strikes() == null);
        Vector3d avgVel =
                alignImpactVelocityWithMotion(
                        new Vector3d(sumVel).div(Math.max(1, rawSeam.size())),
                        locoImpact,
                        wk.yaw(),
                        wk.speed(),
                        wk.sprint);
        if (avgVel.length() > 16.0) avgVel.normalize(16.0);
        double horizSpeed = Math.hypot(avgVel.x, avgVel.z);
        double dxFallback = impactPt.x - root.pos.x, dzFallback = impactPt.z - root.pos.z;
        double fbLen = Math.hypot(dxFallback, dzFallback);
        double dirX =
                horizSpeed > 0.15
                        ? avgVel.x / horizSpeed
                        : (fbLen > 1e-4 ? dxFallback / fbLen : 1.0);
        double dirZ =
                horizSpeed > 0.15
                        ? avgVel.z / horizSpeed
                        : (fbLen > 1e-4 ? dzFallback / fbLen : 0.0);
        double velLen = avgVel.length();
        double lateralForce = velLen < 0.25 ? impactForce : impactForce * (horizSpeed / velLen);
        double verticalForce = velLen < 0.25 ? 0.0 : impactForce * (Math.abs(avgVel.y) / velLen);

        List<int[]> comp = new ArrayList<>();
        Set<Long> compSeen = new HashSet<>();
        ArrayDeque<int[]> bfs = new ArrayDeque<>();
        int[][] dirs6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        boolean hitCap = false;
        for (int[] s : rawSeam) {
            if (!eye.at(s[0], s[1], s[2]) || isPending(w, s[0], s[1], s[2])) continue;
            int id = eye.blocks.get(s[0], s[1], s[2]);
            if (id <= 0 || classifyLive(id, s[1], groundY) != KIND_STRUCTURE) continue;
            if (compSeen.add(TitanShape.key(s[0], s[1], s[2]))) {
                int[] cell = new int[] {s[0], s[1], s[2], id};
                comp.add(cell);
                bfs.add(cell);
            }
        }
        while (!bfs.isEmpty()) {
            int[] cur = bfs.poll();
            if (comp.size() > MAX_TOPPLE_BLOCKS) {
                hitCap = true;
                break;
            }
            for (int[] d : dirs6) {
                int nx = cur[0] + d[0], ny = cur[1] + d[1], nz = cur[2] + d[2];
                long nk = TitanShape.key(nx, ny, nz);
                if (compSeen.contains(nk) || !eye.at(nx, ny, nz) || isPending(w, nx, ny, nz))
                    continue;
                int nid = eye.blocks.get(nx, ny, nz);
                if (nid <= 0 || classifyLive(nid, ny, groundY) != KIND_STRUCTURE) continue;
                compSeen.add(nk);
                int[] cell = new int[] {nx, ny, nz, nid};
                comp.add(cell);
                bfs.add(cell);
                if (comp.size() > MAX_TOPPLE_BLOCKS) {
                    hitCap = true;
                    break;
                }
            }
        }

        if (!comp.isEmpty()) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            int baseArea = 0;
            Set<Long> baseFootprintXZ = new HashSet<>();
            double minProjD = Double.POSITIVE_INFINITY, maxProjD = Double.NEGATIVE_INFINITY;
            double minProjW = Double.POSITIVE_INFINITY, maxProjW = Double.NEGATIVE_INFINITY;
            double localMinD = Double.POSITIVE_INFINITY, localMaxD = Double.NEGATIVE_INFINITY;
            double perpX = -dirZ, perpZ = dirX;
            double impactPerp = impactPt.x * perpX + impactPt.z * perpZ;
            double sumShear = 0, sumDensity = 0;
            MaterialProps repProps = materialProps(BreakMaterial.of(comp.get(0)[3]));
            for (int[] c : comp) {
                minX = Math.min(minX, c[0]);
                maxX = Math.max(maxX, c[0]);
                minY = Math.min(minY, c[1]);
                maxY = Math.max(maxY, c[1]);
                minZ = Math.min(minZ, c[2]);
                maxZ = Math.max(maxZ, c[2]);
                BreakMaterial bm = BreakMaterial.of(c[3]);
                MaterialProps mp = materialProps(bm);
                sumShear += mp.shearStrength();
                sumDensity +=
                        (DebrisSnapshotManager.sort(c[3]) == DebrisSnapshotManager.WOOD
                                ? 1.0
                                : mp.shearStrength() >= 10.0 ? 2.6 : 2.0);
                double cellPd = c[0] * dirX + c[2] * dirZ;
                double cellPw = c[0] * perpX + c[2] * perpZ;
                if (Math.abs(cellPw - impactPerp) <= 4.5 && Math.abs(c[1] - impactPt.y) <= 6.0) {
                    localMinD = Math.min(localMinD, cellPd);
                    localMaxD = Math.max(localMaxD, cellPd);
                }
                if (eye.at(c[0], c[1] - 1, c[2])
                        && classifyLive(eye.blocks.get(c[0], c[1] - 1, c[2]), c[1] - 1, groundY)
                                == KIND_GROUND) {
                    baseArea++;
                    baseFootprintXZ.add(TitanShape.key(c[0], 0, c[2]));
                    minProjD = Math.min(minProjD, cellPd);
                    maxProjD = Math.max(maxProjD, cellPd);
                    minProjW = Math.min(minProjW, cellPw);
                    maxProjW = Math.max(maxProjW, cellPw);
                }
            }
            int height = maxY - minY + 1;
            int maxHorizSpan = Math.max(maxX - minX + 1, maxZ - minZ + 1);
            int foundationPiers = countFoundationPiers(baseFootprintXZ);
            double fullBaseDepth = baseArea > 0 ? Math.max(1.0, (maxProjD - minProjD) + 1.0) : 1.0;
            double localWallDepth =
                    localMaxD >= localMinD
                            ? Math.max(1.0, (localMaxD - localMinD) + 1.0)
                            : fullBaseDepth;
            double baseWidth = baseArea > 0 ? Math.max(1.0, (maxProjW - minProjW) + 1.0) : 1.0;
            boolean multiSupportBridgeOrWide =
                    hitCap
                            || baseWidth >= 18.0
                            || foundationPiers >= 2
                            || (maxHorizSpan >= 9
                                    && (Math.min(
                                                            1.0,
                                                            Math.max(1, baseArea)
                                                                    / Math.max(
                                                                            1.0,
                                                                            fullBaseDepth
                                                                                    * baseWidth))
                                                    < 0.72
                                            || localWallDepth < fullBaseDepth - 1.5));
            double baseDepth =
                    multiSupportBridgeOrWide
                            ? Math.min(fullBaseDepth, localWallDepth)
                            : fullBaseDepth;
            double leverArm = (impactPt.y - minY) + 0.5;
            double avgShear = sumShear / comp.size();
            double avgDensity = sumDensity / comp.size();
            MaterialProps effProps =
                    new MaterialProps(
                            repProps.compressiveYield(),
                            avgShear,
                            repProps.maxOverhang(),
                            repProps.recoilFactor(),
                            repProps.compactable());
            double baseFill =
                    Math.min(1.0, Math.max(1, baseArea) / Math.max(1.0, fullBaseDepth * baseWidth));

            FailureDecision fd =
                    evaluateStructureFailure(
                            comp.size(),
                            Math.max(1, baseArea),
                            baseDepth,
                            baseWidth,
                            height,
                            leverArm,
                            lateralForce,
                            verticalForce,
                            effProps,
                            avgDensity,
                            multiSupportBridgeOrWide);

            boolean lowRubble =
                    !hitCap
                            && !multiSupportBridgeOrWide
                            && comp.size() <= 160
                            && maxY <= groundY + 4
                            && height <= 4;
            if (lowRubble
                    && comp.size() <= 3
                    && impactForce >= Math.min(3.5, effProps.compressiveYield() * 0.25)) {
                for (int[] c : comp) {
                    if (!TitanCombatController.mayChange(w, eye, c[0], c[1], c[2])) continue;
                    displaceBlockToRim(
                            w,
                            eye,
                            c[0],
                            c[1],
                            c[2],
                            c[3],
                            impactPt.x,
                            impactPt.z,
                            2.2,
                            BlockReleaseQueue.SILENT);
                }
                return;
            }
            boolean hollowGroundWall =
                    !hitCap
                            && (baseFill < 0.55 || baseDepth <= 2.5)
                            && height <= 7
                            && comp.size() <= MAX_TOPPLE_BLOCKS;
            boolean heavyStumpBreach =
                    (hitCap || multiSupportBridgeOrWide || (height <= 6 && baseDepth <= 3.2))
                            && impactForce >= 18.0
                            && effProps.shearStrength() < 12.0;
            if ((lowRubble || hollowGroundWall || heavyStumpBreach)
                    && fd.mode() == FAIL_RESIST
                    && impactForce >= 3.0
                    && (footHit || impactForce >= effProps.shearStrength() * 0.22)) {
                double rubblePush = KinematicRig.clamp(2.2 + horizSpeed * 0.35, 2.2, 4.8);
                if (hitCap || multiSupportBridgeOrWide || comp.size() > 240) {
                    fd = new FailureDecision(FAIL_BREACH, 0, 0, leverArm, 1.0);
                } else if (comp.size() >= 48) {
                    fd = new FailureDecision(FAIL_SHATTER_TOPPLE, 1.6, rubblePush, leverArm, 1.5);
                } else if (comp.size() >= MIN_TOPPLE_BLOCKS) {
                    fd = new FailureDecision(FAIL_OVERTURN, 1.6, rubblePush, leverArm, 1.2);
                } else {
                    fd = new FailureDecision(FAIL_BREACH, 0, 0, leverArm, 1.0);
                }
            }

            if (fd.mode() == FAIL_RESIST) {
                List<int[]> rc = new ArrayList<>(Math.min(24, rawSeam.size()));
                for (int i = 0; i < Math.min(24, rawSeam.size()); i++)
                    rc.add(new int[] {rawSeam.get(i)[0], rawSeam.get(i)[1], rawSeam.get(i)[2], 45});
                showCracks(w, rc, 8.0);
                if (!(root.walker instanceof FlyingBody)
                        && (!root.walker.structureCrusher()
                                || effProps.shearStrength() >= 22.0
                                || localWallDepth >= 4.5)) {
                    Vector3d pushBack = new Vector3d(-dirX, 0, -dirZ);
                    root.walker.applyRecoil(
                            pushBack, Math.max(0.75, effProps.recoilFactor() * 1.15));
                }
                return;
            }

            boolean softDirtClod = (effProps.compactable() && comp.size() < 48);
            if (!softDirtClod
                    && (fd.mode() == FAIL_OVERTURN || fd.mode() == FAIL_SHATTER_TOPPLE)
                    && comp.size() >= MIN_TOPPLE_BLOCKS) {
                Vector3d tipSpin = new Vector3d(dirZ * fd.tipOmega(), 0, -dirX * fd.tipOmega());
                double fwdBoost = Math.max(4.5, fd.pushSpeed() * 1.45 + 2.5);
                Vector3d tipVel = new Vector3d(dirX * fwdBoost, 2.2, dirZ * fwdBoost);
                List<List<int[]>> pieces =
                        fd.mode() == FAIL_SHATTER_TOPPLE
                                ? voronoiSplit(
                                        comp,
                                        impactPt,
                                        comp.size() >= 140 ? 3 : 2,
                                        TitanEngine.rng.nextLong())
                                : List.of(comp);
                boolean launchedAny = false;
                for (List<int[]> piece : pieces) {
                    if (piece.size() < MIN_TOPPLE_BLOCKS) continue;
                    int activeDebris = countDebrisGrids();
                    int totalGrids = countNearbyGrids(w, impactPt);
                    if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) {
                        if (!DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS))
                            DebrisPhysicsManager.forceSettleOldest(w);
                        activeDebris = countDebrisGrids();
                        totalGrids = countNearbyGrids(w, impactPt);
                    }
                    if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) continue;
                    int ax = Integer.MAX_VALUE,
                            ay = ax,
                            az = ax,
                            bx = Integer.MIN_VALUE,
                            by = bx,
                            bz = bx;
                    double mx = 0, my = 0, mz = 0;
                    for (int[] c : piece) {
                        ax = Math.min(ax, c[0]);
                        ay = Math.min(ay, c[1]);
                        az = Math.min(az, c[2]);
                        bx = Math.max(bx, c[0]);
                        by = Math.max(by, c[1]);
                        bz = Math.max(bz, c[2]);
                        mx += c[0] + 0.5;
                        my += c[1] + 0.5;
                        mz += c[2] + 0.5;
                    }
                    if (bx - ax >= 58 || by - ay >= 58 || bz - az >= 58) continue;
                    List<TitanPart.Cell> cells = new ArrayList<>(piece.size());
                    for (int[] c : piece) {
                        int rot =
                                eye.at(c[0], c[1], c[2])
                                        ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                        : 0;
                        cells.add(
                                new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
                    }
                    Vector3d mid =
                            new Vector3d(mx / piece.size(), my / piece.size(), mz / piece.size());
                    SleepingTitanManager.dust(
                            es,
                            DebrisSnapshotManager.sort(piece.get(0)[3])
                                            == DebrisSnapshotManager.WOOD
                                    ? "splinters"
                                    : "tear",
                            impactPt,
                            0.9,
                            TitanEngine.blockName(piece.get(0)[3]));
                    boolean brief = TitanEngine.brief;
                    TitanEngine.brief = false;
                    String label =
                            "dtv2_tip_"
                                    + (++debrisSeq)
                                    + "_"
                                    + root.name.substring(
                                            0, Math.max(0, root.name.lastIndexOf('.')));
                    markPending(w, piece);
                    Vector3d pVel = new Vector3d(tipVel);
                    Vector3d pSpin = new Vector3d(tipSpin);
                    pendingSpawnGrids++;
                    TitanEngine.createPart(
                            w,
                            es,
                            label,
                            cells,
                            null,
                            null,
                            new Vector3d(mid).sub(ax, ay, az),
                            List.of(),
                            "elite",
                            mid,
                            new Quaterniond(),
                            null,
                            null,
                            r -> {},
                            q -> {
                                pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                                q.pos.set(mid);
                                q.rot.identity();
                                DELAYED_RELEASES.add(
                                        new DelayedRelease(w, q, piece, surf, pVel, pSpin, 7));
                            });
                    TitanEngine.brief = brief;
                    launchedAny = true;
                }
                if (launchedAny) return;
            }
        }

        double sc = root.walker.scale;
        boolean flyerTowerSmash = (root.walker instanceof FlyingBody) && horizSpeed >= 10.0;
        boolean fullColumnBreach =
                (locoImpact && root.walker.structureCrusher()) || flyerTowerSmash;
        int maxBreach =
                fullColumnBreach
                        ? Math.min(1200, Math.max(520, (int) Math.round(980.0 * sc * sc)))
                        : Math.min(180, Math.max(88, (int) Math.round(115.0 * sc * sc)));
        int maxCrush = flyerTowerSmash ? 6 : 12;
        Set<Long> seen = new HashSet<>();
        List<int[]> broken = new ArrayList<>();
        List<int[]> coreBoulder = new ArrayList<>();
        List<int[]> rimCracks = new ArrayList<>();
        for (int[] c : rawSeam) {
            if (broken.size() + coreBoulder.size() >= maxBreach) break;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int d2 = dx * dx + dy * dy + dz * dz;
                        if (d2 > 2) continue;
                        int bx = c[0] + dx, by = c[1] + dy, bz = c[2] + dz;
                        long k = TitanShape.key(bx, by, bz);
                        if (!seen.add(k) || !eye.at(bx, by, bz) || isPending(w, bx, by, bz))
                            continue;
                        int id = eye.blocks.get(bx, by, bz);
                        if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
                        if (!TitanCombatController.mayChange(w, eye, bx, by, bz)) continue;
                        if (d2 == 2) {
                            if (rimCracks.size() < 56) rimCracks.add(new int[] {bx, by, bz, 45});
                            continue;
                        }
                        if (broken.size() + coreBoulder.size() >= maxBreach) {
                            if (rimCracks.size() < 56) rimCracks.add(new int[] {bx, by, bz, 65});
                            continue;
                        }
                        if (d2 == 0 && broken.size() < maxCrush) {
                            WorldBlockEditor.setBlock(
                                    w,
                                    bx,
                                    by,
                                    bz,
                                    id,
                                    0,
                                    0,
                                    0,
                                    broken.size() % 4 == 0 ? 0 : BlockReleaseQueue.SILENT);
                            broken.add(new int[] {bx, by, bz, id});
                            String bKey = TitanEngine.blockName(id);
                            if (bKey != null && !bKey.isEmpty()) {
                                Vector3d sp = new Vector3d(bx + 0.5, by + 0.5, bz + 0.5);
                                double spread = (TitanEngine.rng.nextDouble() - 0.5) * 6.5;
                                double fwd =
                                        Math.min(10.5, Math.max(4.0, horizSpeed * 0.35))
                                                + TitanEngine.rng.nextDouble() * 2.5;
                                Vector3d sv =
                                        new Vector3d(
                                                dirX * fwd + (-dirZ) * spread,
                                                0.8 + TitanEngine.rng.nextDouble() * 2.4,
                                                dirZ * fwd + dirX * spread);
                                Vector3d sw =
                                        new Vector3d(
                                                (TitanEngine.rng.nextDouble() - 0.5) * 8.0,
                                                (TitanEngine.rng.nextDouble() - 0.5) * 8.0,
                                                (TitanEngine.rng.nextDouble() - 0.5) * 8.0);
                                boolean fullStone = (broken.size() % 2 == 1);
                                float bScale =
                                        fullStone
                                                ? 1.0f
                                                : (0.60f + TitanEngine.rng.nextFloat() * 0.25f);
                                BlockEntityPool.spawn(
                                        w,
                                        es,
                                        bKey,
                                        id,
                                        sp,
                                        new Quaterniond(),
                                        sv,
                                        sw,
                                        bScale,
                                        fullStone);
                            }
                            if (broken.size() % 3 == 0) {
                                SleepingTitanManager.dust(
                                        es,
                                        DebrisSnapshotManager.sort(id) == DebrisSnapshotManager.WOOD
                                                ? "splinters"
                                                : "tear",
                                        new Vector3d(bx + 0.5, by + 0.5, bz + 0.5),
                                        0.75,
                                        TitanEngine.blockName(id));
                            }
                        } else {
                            coreBoulder.add(new int[] {bx, by, bz, id});
                        }
                    }
                }
            }
        }
        if (fullColumnBreach && (!coreBoulder.isEmpty() || !broken.isEmpty())) {
            Set<Long> cols = new HashSet<>();
            int maxColY = groundY + (flyerTowerSmash ? 24 : 23);
            int latSpan = flyerTowerSmash ? 4 : Math.max(6, (int) Math.ceil(6.5 * sc));
            int depMin = flyerTowerSmash ? -3 : -1;
            int depMax = flyerTowerSmash ? 4 : 3;
            double perpColX = -dirZ, perpColZ = dirX;
            if (!flyerTowerSmash) {
                double rootAlong =
                        (impactPt.x - root.pos.x) * dirX + (impactPt.z - root.pos.z) * dirZ;
                double centerHitX = root.pos.x + dirX * rootAlong;
                double centerHitZ = root.pos.z + dirZ * rootAlong;
                for (int lat = -latSpan; lat <= latSpan; lat++) {
                    for (int dep = depMin; dep <= depMax; dep++) {
                        int cx = (int) Math.floor(centerHitX + dirX * dep + perpColX * lat);
                        int cz = (int) Math.floor(centerHitZ + dirZ * dep + perpColZ * lat);
                        cols.add(TitanShape.key(cx, 0, cz));
                    }
                }
            }
            List<int[]> seedCols = new ArrayList<>(coreBoulder.size() + broken.size());
            seedCols.addAll(coreBoulder);
            seedCols.addAll(broken);
            for (int[] c : seedCols) {
                maxColY = Math.max(maxColY, c[1] + 2);
                for (int lat = -latSpan; lat <= latSpan; lat++) {
                    for (int dep = depMin; dep <= depMax; dep++) {
                        int cx = (int) Math.floor(c[0] + 0.5 + dirX * dep + perpColX * lat);
                        int cz = (int) Math.floor(c[2] + 0.5 + dirZ * dep + perpColZ * lat);
                        cols.add(TitanShape.key(cx, 0, cz));
                    }
                }
            }
            List<Long> sortedCols = new ArrayList<>(cols);
            sortedCols.sort(
                    java.util.Comparator.comparingDouble(ck -> {
                        double dx = TitanShape.kx(ck) + 0.5 - impactPt.x;
                        double dz = TitanShape.kz(ck) + 0.5 - impactPt.z;
                        return dx * dx + dz * dz;
                    }));
            for (long ck : sortedCols) {
                if (broken.size() + coreBoulder.size() >= maxBreach) break;
                int cx = TitanShape.kx(ck), cz = TitanShape.kz(ck);
                for (int by = groundY;
                        by <= maxColY && broken.size() + coreBoulder.size() < maxBreach;
                        by++) {
                    long k = TitanShape.key(cx, by, cz);
                    if (!seen.add(k) || !eye.at(cx, by, cz) || isPending(w, cx, by, cz)) continue;
                    int id = eye.blocks.get(cx, by, cz);
                    if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
                    if (!TitanCombatController.mayChange(w, eye, cx, by, cz)) continue;
                    coreBoulder.add(new int[] {cx, by, cz, id});
                }
            }
        }
        if (!rimCracks.isEmpty()) showCracks(w, rimCracks, 10.0);
        if (broken.isEmpty() && coreBoulder.isEmpty()) return;
        if (!coreBoulder.isEmpty()) markPending(w, coreBoulder);
        List<int[]> allSeed = new ArrayList<>(broken.size() + coreBoulder.size());
        allSeed.addAll(broken);
        allSeed.addAll(coreBoulder);
        sweepHangingFoliage(w, eye, allSeed);

        BlockQuery query =
                new BlockQuery() {
                    @Override
                    public int kind(int x, int y, int z) {
                        if (!eye.at(x, y, z) || isPending(w, x, y, z)) return KIND_AIR;
                        return classifyLive(eye.blocks.get(x, y, z), y, groundY);
                    }

                    @Override
                    public int id(int x, int y, int z) {
                        return (eye.at(x, y, z) && !isPending(w, x, y, z))
                                ? eye.blocks.get(x, y, z)
                                : 0;
                    }
                };
        List<List<int[]>> islands =
                new ArrayList<>(findUnsupportedAndCantilever(allSeed, query, groundY));
        if (coreBoulder.size() >= 6) {
            islands.add(coreBoulder);
        } else if (!coreBoulder.isEmpty()) {
            for (int[] c : coreBoulder) {
                if (eye.at(c[0], c[1], c[2])) {
                    BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                }
            }
            unmarkPending(w, coreBoulder);
        }
        if (islands.isEmpty()) return;

        impactPt.zero();
        for (int[] c : allSeed) impactPt.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        impactPt.div(Math.max(1, allSeed.size()));

        List<List<int[]>> fracturedChunks = new ArrayList<>();
        for (List<int[]> island : islands) {
            int target = Math.max(1, Math.min(6, (island.size() + 14) / 28));
            fracturedChunks.addAll(
                    voronoiSplit(island, impactPt, target, TitanEngine.rng.nextLong()));
        }
        fracturedChunks = mergeSkinnyOrSmallFragments(splitElongatedSlabs(fracturedChunks));
        fracturedChunks = mergeSkinnyOrSmallFragments(fracturedChunks);
        fracturedChunks.sort((a, b) -> Integer.compare(b.size(), a.size()));

        for (List<int[]> island : fracturedChunks) {
            int curTotal = ChunkGridBudget.snapshot(w).total();
            int minChunk = curTotal >= 22 ? 20 : 12;
            boolean skinny = isSkinnySliver(island);
            if (island.size() < minChunk || (skinny && island.size() <= 24)) {
                unmarkPending(w, island);
                burstIslandToBlockEntities(
                        w, es, eye, island, impactPt, dirX, dirZ, horizSpeed, groundY);
                sweepHangingFoliage(w, eye, island);
                continue;
            }

            if (!ChunkGridBudget.canSpawnDebrisGrid(w)) {
                if (!DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS))
                    DebrisPhysicsManager.forceSettleOldest(w);
            }

            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            double mx = 0, my = 0, mz = 0;
            for (int[] c : island) {
                ax = Math.min(ax, c[0]);
                ay = Math.min(ay, c[1]);
                az = Math.min(az, c[2]);
                bx = Math.max(bx, c[0]);
                by = Math.max(by, c[1]);
                bz = Math.max(bz, c[2]);
                mx += c[0] + 0.5;
                my += c[1] + 0.5;
                mz += c[2] + 0.5;
            }
            int spanX = bx - ax + 1, height = by - ay + 1, spanZ = bz - az + 1;
            if (spanX >= 60 || height >= 60 || spanZ >= 60) {
                unmarkPending(w, island);
                continue;
            }

            if (!ChunkGridBudget.canSpawnDebrisGrid(w)) {
                unmarkPending(w, island);
                if (island.size() <= 24)
                    burstIslandToBlockEntities(
                            w, es, eye, island, impactPt, dirX, dirZ, horizSpeed, groundY);
                else cascadeDrop(w, eye, island, groundY);
                continue;
            }

            List<TitanPart.Cell> cells = new ArrayList<>(island.size());
            for (int[] c : island) {
                int rot =
                        eye.at(c[0], c[1], c[2])
                                ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                : 0;
                cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
            }
            Vector3d mid = new Vector3d(mx / island.size(), my / island.size(), mz / island.size());
            Vector3d rArm = new Vector3d(mid).sub(impactPt);
            double distFromHit = Math.max(1.0, rArm.length());
            double falloff = KinematicRig.clamp(1.0 / (1.0 + distFromHit * 0.08), 0.35, 1.0);
            double latX = mid.x - root.pos.x, latZ = mid.z - root.pos.z;
            double sideProj = latX * (-dirZ) + latZ * dirX;
            double sideSign =
                    Math.abs(sideProj) < 0.25
                            ? (TitanEngine.rng.nextBoolean() ? 1.0 : -1.0)
                            : Math.signum(sideProj);
            boolean flyerDive = root.walker instanceof FlyingBody;
            double latPush = (flyerDive ? 8.5 : (fullColumnBreach ? 10.5 : 4.2)) * falloff;
            double fwdCarry =
                    (flyerDive
                                    ? Math.min(8.5, Math.max(4.5, horizSpeed * 0.25))
                                    : (fullColumnBreach
                                            ? Math.min(3.8, Math.max(2.2, horizSpeed * 0.35))
                                            : Math.max(4.5, horizSpeed * 0.85)))
                            * falloff;
            double upVel =
                    flyerDive
                            ? -1.2
                            : ((rArm.y > 4.0)
                                    ? Math.max(0.2, 1.2 * falloff)
                                    : Math.max(0.8, 2.0 * falloff));
            Vector3d launchV =
                    new Vector3d(
                            (-dirZ) * sideSign * latPush + dirX * fwdCarry,
                            upVel,
                            dirX * sideSign * latPush + dirZ * fwdCarry);
            Vector3d fDir = new Vector3d(dirX, 0.15, dirZ);
            Vector3d torqueAxis = new Vector3d(rArm).cross(fDir);
            double tLen = torqueAxis.length();
            double omegaMag =
                    KinematicRig.clamp(
                            (flyerDive ? 2.8 : 2.0) * falloff + TitanEngine.rng.nextDouble() * 0.8,
                            0.8,
                            3.6);
            Vector3d spin =
                    tLen > 0.25
                            ? torqueAxis.div(tLen).mul(omegaMag)
                            : new Vector3d(dirZ * omegaMag, sideSign * 0.5, -dirX * omegaMag);
            SleepingTitanManager.dust(
                    es, "tear", mid, 0.75, TitanEngine.blockName(island.get(0)[3]));

            boolean brief = TitanEngine.brief;
            TitanEngine.brief = false;
            String label =
                    "dtv2_"
                            + (++debrisSeq)
                            + "_"
                            + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.')));
            markPending(w, island);
            pendingSpawnGrids++;
            TitanEngine.createPart(
                    w,
                    es,
                    label,
                    cells,
                    null,
                    null,
                    new Vector3d(mid).sub(ax, ay, az),
                    List.of(),
                    "elite",
                    mid,
                    new Quaterniond(),
                    null,
                    null,
                    r -> {},
                    q -> {
                        pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                        q.pos.set(mid);
                        q.rot.identity();
                        DELAYED_RELEASES.add(
                                new DelayedRelease(w, q, island, surf, launchV, spin, 7));
                    });
            TitanEngine.brief = brief;
        }
    }

    static void burstIslandToBlockEntities(
            World w,
            Store<EntityStore> es,
            SleepingTitanManager.Eye eye,
            List<int[]> island,
            Vector3d impactPt,
            double dirX,
            double dirZ,
            double horizSpeed,
            int groundY) {
        if (island.isEmpty()) return;
        int spawned = 0;
        for (int i = 0; i < island.size(); i++) {
            int[] c = island.get(i);
            if (!eye.at(c[0], c[1], c[2])) continue;
            WorldBlockEditor.setBlock(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
            String bKey = TitanEngine.blockName(c[3]);
            if (bKey != null && !bKey.isEmpty() && spawned < 24) {
                Vector3d sp = new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
                Vector3d out = new Vector3d(sp).sub(impactPt);
                if (out.lengthSquared() > 1e-4)
                    out.normalize().mul(2.8 + TitanEngine.rng.nextDouble() * 3.2);
                double fwd = Math.min(9.5, Math.max(2.5, horizSpeed * 0.32));
                out.add(dirX * fwd, 0.6 + TitanEngine.rng.nextDouble() * 2.0, dirZ * fwd);
                Vector3d sw =
                        new Vector3d(
                                (TitanEngine.rng.nextDouble() - 0.5) * 7.5,
                                (TitanEngine.rng.nextDouble() - 0.5) * 7.5,
                                (TitanEngine.rng.nextDouble() - 0.5) * 7.5);
                boolean fullStone = spawned < 16;
                float sc = fullStone ? 1.0f : (0.65f + TitanEngine.rng.nextFloat() * 0.25f);
                BlockEntityPool.spawn(
                        w, es, bKey, c[3], sp, new Quaterniond(), out, sw, sc, fullStone);
                spawned++;
            }
        }
        int[] c0 = island.get(0);
        SleepingTitanManager.dust(
                es,
                DebrisSnapshotManager.sort(c0[3]) == DebrisSnapshotManager.WOOD
                        ? "splinters"
                        : "tear",
                new Vector3d(c0[0] + 0.5, c0[1] + 0.5, c0[2] + 0.5),
                0.7,
                TitanEngine.blockName(c0[3]));
    }

    static final Map<Long, Double> secondaryCooldown = new HashMap<>();

    static void handleSecondaryImpact(World w, Vector3d hitAt, Vector3d inVel, double impactForce) {
        if (!w.isAlive() || impactForce < 10.0 || TitanCombatController.nearSpawn(w, hitAt)) return;
        if (countNearbyGrids(w, hitAt) >= MAX_TOTAL_GRIDS - 2
                || countDebrisGrids() >= MAX_DEBRIS_GRIDS - 1) return;
        for (TitanPart tp : TitanEngine.parts) {
            if (tp.parent == null
                    && tp.state == State.HOVER
                    && tp.walker != null
                    && (tp.walker.hasGoal || tp.walker.speed() > 1.2)) {
                double guardR = 34.0 * Math.max(0.8, tp.walker.scale);
                double dxG = tp.pos.x - hitAt.x, dzG = tp.pos.z - hitAt.z;
                if (dxG * dxG + dzG * dzG <= guardR * guardR) return;
            }
        }
        double tNow = nowSec();
        long cellKey =
                TitanShape.key(
                        ((int) Math.floor(hitAt.x)) >> 3,
                        ((int) Math.floor(hitAt.y)) >> 3,
                        ((int) Math.floor(hitAt.z)) >> 3);
        Double prevT = secondaryCooldown.get(cellKey);
        if (prevT != null && tNow - prevT < 1.2) return;
        if (secondaryCooldown.size() > 256) secondaryCooldown.clear();

        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int hx = (int) Math.floor(hitAt.x),
                hy = (int) Math.floor(hitAt.y),
                hz = (int) Math.floor(hitAt.z);
        int groundY = Integer.MIN_VALUE;
        for (int y = hy; y >= hy - 24; y--) {
            if (!eye.at(hx, y, hz)) continue;
            int id = eye.blocks.get(hx, y, hz);
            if (id <= 0) continue;
            String nm = TitanEngine.blockName(id);
            if (nm.startsWith("Soil_")
                    || nm.startsWith("Sand_")
                    || nm.startsWith("Coral_")
                    || nm.startsWith("Mud_")
                    || nm.startsWith("Gravel_")
                    || nm.startsWith("Clay_")
                    || nm.startsWith("Snow_")
                    || nm.startsWith("Rock_Ice")
                    || nm.startsWith("Ice_")) {
                groundY = y;
                break;
            }
        }
        if (groundY == Integer.MIN_VALUE) {
            double gTop = TitanEngine.groundTop(w, hx, hz, hy + 8, hy - 24);
            groundY = Double.isNaN(gTop) ? hy - 2 : (int) Math.floor(gTop);
        }
        int sx = 0, sy = 0, sz = 0, sid = 0;
        boolean found = false;
        int[] dyOrder = {0, -1, 1, -2, 2};
        outer:
        for (int dy : dyOrder) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int bx = hx + dx, by = hy + dy, bz = hz + dz;
                    if (by <= groundY || !eye.at(bx, by, bz) || isPending(w, bx, by, bz)) continue;
                    int id = eye.blocks.get(bx, by, bz);
                    if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
                    String bnm = TitanEngine.blockName(id);
                    if (!SkyAtmosphereAdapter.made(bnm)
                            && !bnm.startsWith("Wood_")
                            && !bnm.contains("Sandstone")
                            && !bnm.contains("Brick")
                            && !bnm.contains("Chalk")
                            && !bnm.contains("Basalt")) continue;
                    if (!TitanCombatController.mayChange(w, eye, bx, by, bz)) continue;
                    sx = bx;
                    sy = by;
                    sz = bz;
                    sid = id;
                    found = true;
                    break outer;
                }
            }
        }
        if (!found) return;
        secondaryCooldown.put(cellKey, tNow);

        List<int[]> comp = new ArrayList<>();
        Set<Long> compSeen = new HashSet<>();
        ArrayDeque<int[]> bfs = new ArrayDeque<>();
        int[][] dirs6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        compSeen.add(TitanShape.key(sx, sy, sz));
        int[] seed = new int[] {sx, sy, sz, sid};
        comp.add(seed);
        bfs.add(seed);
        boolean hitCap = false;
        while (!bfs.isEmpty()) {
            int[] cur = bfs.poll();
            if (comp.size() > MAX_TOPPLE_BLOCKS) {
                hitCap = true;
                break;
            }
            for (int[] d : dirs6) {
                int nx = cur[0] + d[0], ny = cur[1] + d[1], nz = cur[2] + d[2];
                long nk = TitanShape.key(nx, ny, nz);
                if (compSeen.contains(nk) || !eye.at(nx, ny, nz) || isPending(w, nx, ny, nz))
                    continue;
                int nid = eye.blocks.get(nx, ny, nz);
                if (nid <= 0 || classifyLive(nid, ny, groundY) != KIND_STRUCTURE) continue;
                compSeen.add(nk);
                int[] cell = new int[] {nx, ny, nz, nid};
                comp.add(cell);
                bfs.add(cell);
                if (comp.size() > MAX_TOPPLE_BLOCKS) {
                    hitCap = true;
                    break;
                }
            }
        }
        if (comp.size() < MIN_TOPPLE_BLOCKS) return;

        if (hitCap) {
            MaterialProps rep = materialProps(BreakMaterial.of(sid));
            if (impactForce < rep.shearStrength() * 0.55) return;
            List<int[]> broken = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 0; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int bx = sx + dx, by = sy + dy, bz = sz + dz;
                        if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) continue;
                        int id = eye.blocks.get(bx, by, bz);
                        if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
                        if (!TitanCombatController.mayChange(w, eye, bx, by, bz)) continue;
                        BlockReleaseQueue.set(
                                w,
                                bx,
                                by,
                                bz,
                                id,
                                0,
                                0,
                                0,
                                broken.size() % 4 == 0 ? 0 : BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, bx, by, bz);
                        broken.add(new int[] {bx, by, bz, id});
                    }
                }
            }
            if (broken.isEmpty()) return;
            cascadeDrop(w, eye, broken, groundY - 4);
            Store<EntityStore> es = w.getEntityStore().getStore();
            SleepingTitanManager.dust(
                    es,
                    DebrisSnapshotManager.sort(sid) == DebrisSnapshotManager.WOOD
                            ? "splinters"
                            : "tear",
                    hitAt,
                    0.9,
                    TitanEngine.blockName(sid));
            final int gY = groundY;
            BlockQuery q =
                    new BlockQuery() {
                        @Override
                        public int kind(int x, int y, int z) {
                            if (!eye.at(x, y, z) || isPending(w, x, y, z)) return KIND_AIR;
                            return classifyLive(eye.blocks.get(x, y, z), y, gY);
                        }

                        @Override
                        public int id(int x, int y, int z) {
                            return (eye.at(x, y, z) && !isPending(w, x, y, z))
                                    ? eye.blocks.get(x, y, z)
                                    : 0;
                        }
                    };
            for (List<int[]> island : findUnsupportedAndCantilever(broken, q, groundY)) {
                if (island.size() < MIN_HERO_ISLAND_BLOCKS) continue;
                int activeDebris = countDebrisGrids(), totalGrids = countNearbyGrids(w, hitAt);
                if (!admitHeroDebris(island.size(), activeDebris, totalGrids)) continue;
                int ax = Integer.MAX_VALUE,
                        ay = ax,
                        az = ax,
                        bx = Integer.MIN_VALUE,
                        by = bx,
                        bz = bx;
                double mx = 0, my = 0, mz = 0;
                for (int[] c : island) {
                    ax = Math.min(ax, c[0]);
                    ay = Math.min(ay, c[1]);
                    az = Math.min(az, c[2]);
                    bx = Math.max(bx, c[0]);
                    by = Math.max(by, c[1]);
                    bz = Math.max(bz, c[2]);
                    mx += c[0] + 0.5;
                    my += c[1] + 0.5;
                    mz += c[2] + 0.5;
                }
                if (bx - ax >= 58 || by - ay >= 58 || bz - az >= 58) continue;
                List<TitanPart.Cell> cells = new ArrayList<>(island.size());
                for (int[] c : island) {
                    int rot =
                            eye.at(c[0], c[1], c[2])
                                    ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                    : 0;
                    cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
                }
                Vector3d mid =
                        new Vector3d(mx / island.size(), my / island.size(), mz / island.size());
                double cHSpd = Math.hypot(inVel.x, inVel.z);
                double cDirX = cHSpd > 0.25 ? inVel.x / cHSpd : 0.0;
                double cDirZ = cHSpd > 0.25 ? inVel.z / cHSpd : 0.0;
                Vector3d cOut = new Vector3d(mid.x - hitAt.x, 0, mid.z - hitAt.z);
                if (cOut.lengthSquared() > 1e-4) cOut.normalize().mul(2.8);
                else cOut.zero();
                double fwdSpd = KinematicRig.clamp(cHSpd * 0.65, 3.5, 10.5);
                Vector3d chainVel =
                        new Vector3d(cDirX * fwdSpd + cOut.x, 2.8, cDirZ * fwdSpd + cOut.z);
                Vector3d chainSpin =
                        new Vector3d(
                                cDirZ * 1.8,
                                (TitanEngine.rng.nextDouble() - 0.5) * 1.4,
                                -cDirX * 1.8);
                boolean brief = TitanEngine.brief;
                TitanEngine.brief = false;
                String label = "dtv2_chain_" + (++debrisSeq);
                markPending(w, island);
                pendingSpawnGrids++;
                TitanEngine.createPart(
                        w,
                        es,
                        label,
                        cells,
                        null,
                        null,
                        new Vector3d(mid).sub(ax, ay, az),
                        List.of(),
                        "elite",
                        mid,
                        new Quaterniond(),
                        null,
                        null,
                        r -> {},
                        p -> {
                            pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                            p.pos.set(mid);
                            p.rot.identity();
                            DELAYED_RELEASES.add(
                                    new DelayedRelease(
                                            w, p, island, Double.NaN, chainVel, chainSpin, 3));
                        });
                TitanEngine.brief = brief;
            }
            return;
        }

        double hSpd = Math.hypot(inVel.x, inVel.z);
        double dirX = hSpd > 0.25 ? inVel.x / hSpd : 1.0;
        double dirZ = hSpd > 0.25 ? inVel.z / hSpd : 0.0;
        double perpX = -dirZ, perpZ = dirX;
        double spdLen = Math.max(0.2, inVel.length());
        double secLat = Math.max(impactForce * 0.25, impactForce * (hSpd / spdLen));
        double secVert = Math.max(impactForce * 0.25, impactForce * (Math.abs(inVel.y) / spdLen));
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, baseArea = 0;
        double minProjD = Double.POSITIVE_INFINITY, maxProjD = Double.NEGATIVE_INFINITY;
        double minProjW = Double.POSITIVE_INFINITY, maxProjW = Double.NEGATIVE_INFINITY;
        double sumShear = 0, sumDensity = 0;
        MaterialProps repProps = materialProps(BreakMaterial.of(sid));
        for (int[] c : comp) {
            minY = Math.min(minY, c[1]);
            maxY = Math.max(maxY, c[1]);
            MaterialProps mp = materialProps(BreakMaterial.of(c[3]));
            sumShear += mp.shearStrength();
            sumDensity +=
                    (DebrisSnapshotManager.sort(c[3]) == DebrisSnapshotManager.WOOD
                            ? 1.0
                            : mp.shearStrength() >= 10.0 ? 2.6 : 2.0);
            if (eye.at(c[0], c[1] - 1, c[2])
                    && classifyLive(eye.blocks.get(c[0], c[1] - 1, c[2]), c[1] - 1, groundY)
                            == KIND_GROUND) {
                baseArea++;
                double pd = c[0] * dirX + c[2] * dirZ, pw = c[0] * perpX + c[2] * perpZ;
                minProjD = Math.min(minProjD, pd);
                maxProjD = Math.max(maxProjD, pd);
                minProjW = Math.min(minProjW, pw);
                maxProjW = Math.max(maxProjW, pw);
            }
        }
        int height = maxY - minY + 1;
        double baseDepth = baseArea > 0 ? Math.max(1.0, (maxProjD - minProjD) + 1.0) : 1.0;
        double baseWidth = baseArea > 0 ? Math.max(1.0, (maxProjW - minProjW) + 1.0) : 1.0;
        double leverArm = (hitAt.y - minY) + 0.5;
        MaterialProps effProps =
                new MaterialProps(
                        repProps.compressiveYield(),
                        sumShear / comp.size(),
                        repProps.maxOverhang(),
                        repProps.recoilFactor(),
                        repProps.compactable());
        FailureDecision fd =
                evaluateStructureFailure(
                        comp.size(),
                        Math.max(1, baseArea),
                        baseDepth,
                        baseWidth,
                        height,
                        leverArm,
                        secLat,
                        secVert,
                        effProps,
                        sumDensity / comp.size(),
                        baseWidth >= 18.0);
        boolean pancakeCrush =
                shouldPancakeCrush(
                        comp.size(),
                        Math.max(1, baseArea),
                        baseDepth,
                        baseWidth,
                        impactForce,
                        effProps,
                        fd);
        if (fd.mode() != FAIL_OVERTURN && fd.mode() != FAIL_SHATTER_TOPPLE && !pancakeCrush) return;

        List<List<int[]>> pieces =
                (pancakeCrush || fd.mode() == FAIL_SHATTER_TOPPLE) && comp.size() >= 48
                        ? mergeSkinnyOrSmallFragments(
                                splitElongatedSlabs(
                                        voronoiSplit(
                                                comp,
                                                hitAt,
                                                comp.size() >= 110 ? 3 : 2,
                                                TitanEngine.rng.nextLong())))
                        : List.of(comp);
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.dust(
                es,
                DebrisSnapshotManager.sort(sid) == DebrisSnapshotManager.WOOD
                        ? "splinters"
                        : "tear",
                hitAt,
                0.9,
                TitanEngine.blockName(sid));
        for (List<int[]> piece : pieces) {
            if (piece.size() < MIN_TOPPLE_BLOCKS) continue;
            int activeDebris = countDebrisGrids(), totalGrids = countNearbyGrids(w, hitAt);
            if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) {
                if (!DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS))
                    DebrisPhysicsManager.forceSettleOldest(w);
                activeDebris = countDebrisGrids();
                totalGrids = countNearbyGrids(w, hitAt);
            }
            if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) continue;

            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            double mx = 0, my = 0, mz = 0;
            for (int[] c : piece) {
                ax = Math.min(ax, c[0]);
                ay = Math.min(ay, c[1]);
                az = Math.min(az, c[2]);
                bx = Math.max(bx, c[0]);
                by = Math.max(by, c[1]);
                bz = Math.max(bz, c[2]);
                mx += c[0] + 0.5;
                my += c[1] + 0.5;
                mz += c[2] + 0.5;
            }
            if (bx - ax >= 58 || by - ay >= 58 || bz - az >= 58) continue;
            List<TitanPart.Cell> cells = new ArrayList<>(piece.size());
            for (int[] c : piece) {
                int rot =
                        eye.at(c[0], c[1], c[2])
                                ? eye.blocks.getRotationIndex(c[0], c[1], c[2])
                                : 0;
                cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
            }
            Vector3d mid = new Vector3d(mx / piece.size(), my / piece.size(), mz / piece.size());
            boolean brief = TitanEngine.brief;
            TitanEngine.brief = false;
            String label = "dtv2_chain_" + (++debrisSeq);
            markPending(w, piece);
            double pushSpd =
                    pancakeCrush
                            ? Math.max(2.0, Math.min(5.0, impactForce * 0.25))
                            : fd.pushSpeed();
            double omega = pancakeCrush ? 1.8 : fd.tipOmega();
            Vector3d outDir = new Vector3d(mid.x - hitAt.x, 0, mid.z - hitAt.z);
            if (outDir.lengthSquared() < 0.04) outDir.set(dirX, 0, dirZ);
            else outDir.normalize();
            Vector3d tipVel =
                    new Vector3d(outDir.x * pushSpd, pancakeCrush ? 0.6 : 0.25, outDir.z * pushSpd);
            Vector3d tipSpin = new Vector3d(outDir.z * omega, 0, -outDir.x * omega);
            pendingSpawnGrids++;
            TitanEngine.createPart(
                    w,
                    es,
                    label,
                    cells,
                    null,
                    null,
                    new Vector3d(mid).sub(ax, ay, az),
                    List.of(),
                    "elite",
                    mid,
                    new Quaterniond(),
                    null,
                    null,
                    r -> {},
                    q -> {
                        pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                        q.pos.set(mid);
                        q.rot.identity();
                        DELAYED_RELEASES.add(
                                new DelayedRelease(w, q, piece, Double.NaN, tipVel, tipSpin, 3));
                    });
            TitanEngine.brief = brief;
        }
    }

    static void sweepHangingFoliage(World w, SleepingTitanManager.Eye eye, List<int[]> removed) {
        if (removed == null || removed.isEmpty() || !w.isAlive()) return;
        OverhangCollapseTracker.decayLeaves(w, removed);
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int swept = 0;
        for (int[] c : removed) {
            if (swept >= 96) break;
            for (int[] d : dirs) {
                int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
                if (!eye.at(nx, ny, nz)) continue;
                int nid = eye.blocks.get(nx, ny, nz);
                if (nid <= 0) continue;
                String nm = TitanEngine.blockName(nid);
                if (!nm.contains("Vine") && !nm.contains("Moss") && !nm.contains("Hang")) continue;
                for (int vy = ny; vy >= ny - 24 && swept < 96; vy--) {
                    if (!eye.at(nx, vy, nz)) break;
                    int vid = eye.blocks.get(nx, vy, nz);
                    if (vid <= 0) break;
                    String vnm = TitanEngine.blockName(vid);
                    if (!vnm.contains("Vine") && !vnm.contains("Moss") && !vnm.contains("Hang"))
                        break;
                    if (!TitanCombatController.mayChange(w, eye, nx, vy, nz)) break;
                    BlockReleaseQueue.set(w, nx, vy, nz, vid, 0, 0, 0, BlockReleaseQueue.SILENT);
                    swept++;
                }
            }
        }
    }

    static void scatterSliverToHeap(
            World w, SleepingTitanManager.Eye eye, List<int[]> sliver, int groundY) {
        if (sliver.isEmpty()) return;
        double cx = 0, cz = 0;
        for (int[] c : sliver) {
            cx += c[0];
            cz += c[2];
            if (eye.at(c[0], c[1], c[2]) && eye.blocks.get(c[0], c[1], c[2]) == c[3]) {
                BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
            }
        }
        int bx0 = (int) Math.round(cx / sliver.size()), bz0 = (int) Math.round(cz / sliver.size());
        int[][] offsets = {
            {0, 0}, {1, 0}, {0, 1}, {1, 1}, {-1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-1, 1}, {2, 0},
            {2, 1}, {0, 2}, {1, 2}, {-2, 0}, {-2, -1}, {0, -2}, {-1, -2}
        };
        int cursor = 0;
        for (int i = 0; i < sliver.size(); i++) {
            int[] c = sliver.get(i);
            for (int tries = 0; tries < offsets.length; tries++) {
                int[] off = offsets[(cursor++) % offsets.length];
                if (sliver.size() <= 4 && tries < 4) off = offsets[i % 4];
                int tx = bx0 + off[0], tz = bz0 + off[1];
                int ty = Math.max(groundY + 1, c[1]);
                while (ty > groundY
                        && eye.at(tx, ty - 1, tz)
                        && (eye.blocks.get(tx, ty - 1, tz) == 0 || isPending(w, tx, ty - 1, tz)))
                    ty--;
                if (eye.at(tx, ty, tz)
                        && eye.blocks.get(tx, ty, tz) == 0
                        && TitanCombatController.mayChange(w, eye, tx, ty, tz)) {
                    BlockReleaseQueue.set(w, tx, ty, tz, 0, c[3], 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, tx, ty, tz);
                    break;
                }
            }
        }
    }

    static void cascadeDrop(
            World w, SleepingTitanManager.Eye eye, List<int[]> island, int groundY) {
        island.sort((a, b) -> Integer.compare(a[1], b[1]));
        for (int[] c : island) {
            if (!eye.at(c[0], c[1], c[2])) continue;
            int ty = c[1];
            while (ty > groundY
                    && eye.at(c[0], ty - 1, c[2])
                    && (eye.blocks.get(c[0], ty - 1, c[2]) == 0
                            || isPending(w, c[0], ty - 1, c[2]))) ty--;
            if (ty != c[1]) {
                if (eye.blocks.get(c[0], c[1], c[2]) == c[3]) {
                    BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                }
                BlockReleaseQueue.set(w, c[0], ty, c[2], 0, c[3], 0, 0, BlockReleaseQueue.SILENT);
                JoltPhysicsWorld.markDirty(w, c[0], ty, c[2]);
            }
        }
    }

    static void collapseOverhangs(World w, TitanPart root, List<int[]> carved, Vector3d sumVel) {
        if (root.walker == null || carved.isEmpty()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int minAnchorY = Integer.MAX_VALUE;
        for (int[] c : carved) if (c[1] < minAnchorY) minAnchorY = c[1];
        final int anchorY = minAnchorY - 2;
        BlockQuery q =
                new BlockQuery() {
                    @Override
                    public int kind(int x, int y, int z) {
                        if (!eye.at(x, y, z) || isPending(w, x, y, z)) return KIND_AIR;
                        int id = eye.blocks.get(x, y, z);
                        if (id <= 0 || !TitanEngine.isSolid(id)) return KIND_AIR;
                        return y <= anchorY ? KIND_GROUND : KIND_STRUCTURE;
                    }

                    @Override
                    public int id(int x, int y, int z) {
                        return (eye.at(x, y, z) && !isPending(w, x, y, z))
                                ? eye.blocks.get(x, y, z)
                                : 0;
                    }
                };
        List<List<int[]>> floating = findUnsupportedAndCantilever(carved, q, anchorY);
        if (floating.isEmpty()) return;
        Store<EntityStore> es = w.getEntityStore().getStore();
        double surf = root.walker.surface();
        int spawnedLips = 0;
        for (List<int[]> island : floating) {
            if (island.size() > 120) continue;
            if (!island.isEmpty()) {
                String nm0 = TitanEngine.blockName(island.get(0)[3]);
                if (nm0.startsWith("Rock_Ice") || nm0.startsWith("Ice_")) continue;
            }
            if (spawnedLips >= 3 && island.size() >= MIN_HERO_ISLAND_BLOCKS) continue;
            if (island.size() < MIN_HERO_ISLAND_BLOCKS) {
                cascadeDrop(w, eye, island, anchorY - 8);
                sweepHangingFoliage(w, eye, island);
                continue;
            }
            int activeDebris = countDebrisGrids();
            int totalGrids = countNearbyGrids(w, root.pos);
            if (!admitHeroDebris(island.size(), activeDebris, totalGrids)) {
                if (!DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS)
                        && !DebrisPhysicsManager.forceSettleOldest(w)) {
                    cascadeDrop(w, eye, island, anchorY);
                    continue;
                }
            }
            int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
            double mx = 0, my = 0, mz = 0;
            List<TitanPart.Cell> cells = new ArrayList<>(island.size());
            for (int[] c : island) {
                ax = Math.min(ax, c[0]);
                ay = Math.min(ay, c[1]);
                az = Math.min(az, c[2]);
                bx = Math.max(bx, c[0]);
                by = Math.max(by, c[1]);
                bz = Math.max(bz, c[2]);
                mx += c[0] + 0.5;
                my += c[1] + 0.5;
                mz += c[2] + 0.5;
            }
            if (bx - ax >= 40 || by - ay >= 40 || bz - az >= 40) continue;
            Vector3d mid = new Vector3d(mx / island.size(), my / island.size(), mz / island.size());
            for (int[] c : island)
                cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], 0, 0));
            boolean brief = TitanEngine.brief;
            TitanEngine.brief = false;
            String label = "dtv2_lip_" + (++debrisSeq);
            markPending(w, island);
            pendingSpawnGrids++;
            TitanEngine.createPart(
                    w,
                    es,
                    label,
                    cells,
                    null,
                    null,
                    new Vector3d(mid).sub(ax, ay, az),
                    List.of(),
                    "elite",
                    mid,
                    new Quaterniond(),
                    null,
                    null,
                    r -> {},
                    p -> {
                        pendingSpawnGrids = Math.max(0, pendingSpawnGrids - 1);
                        p.pos.set(mid);
                        p.rot.identity();
                        DELAYED_RELEASES.add(
                                new DelayedRelease(
                                        w,
                                        p,
                                        island,
                                        surf,
                                        new Vector3d(0, -1.0, 0),
                                        new Vector3d(),
                                        3));
                    });
            TitanEngine.brief = brief;
            spawnedLips++;
        }
    }

    static void pruneStress(Map<Long, StressEntry> map, double tNow) {
        map.entrySet().removeIf(e -> tNow - e.getValue().updatedAt > STRESS_DECAY_SEC);
    }

    static void showCracks(World w, List<int[]> cells, double seconds) {
        Map<Long, List<int[]>> bySec = new HashMap<>();
        for (int[] c : cells) {
            long sk = TitanShape.key(c[0] >> 5, c[1] >> 5, c[2] >> 5);
            bySec.computeIfAbsent(sk, ignored -> new ArrayList<>()).add(c);
        }
        double exp = nowSec() + seconds;
        List<CrackDisplay> list = activeCracks.computeIfAbsent(w, ignored -> new ArrayList<>());
        for (Map.Entry<Long, List<int[]>> e : bySec.entrySet()) {
            long sk = e.getKey();
            int[] sec = {TitanShape.kx(sk), TitanShape.ky(sk), TitanShape.kz(sk)};
            List<int[]> group = e.getValue();
            short[] at = new short[group.size()];
            float[] health = new float[group.size()];
            for (int i = 0; i < group.size(); i++) {
                int[] c = group.get(i);
                at[i] = (short) ChunkUtil.indexBlock(c[0] & 31, c[1] & 31, c[2] & 31);
                health[i] = Math.max(0.1f, 1.0f - c[3] / 100.0f);
            }
            sendCrackPacket(w, sec, at, health);
            list.add(new CrackDisplay(exp, sec, at));
        }
    }

    static void sendCrackPacket(World w, int[] sec, short[] at, @Nullable float[] health) {
        BlockDamageCmd[] cmds = new BlockDamageCmd[at.length];
        for (int i = 0; i < at.length; i++)
            cmds[i] = new BlockDamageCmd(at[i], health == null ? 1.0f : health[i], 0.0f);
        UpdateBlockDamages pkt =
                new UpdateBlockDamages(
                        w.getChunkStore().getNetworkId(), sec[0], sec[1], sec[2], cmds);
        double sx = sec[0] * 32 + 16, sz = sec[2] * 32 + 16;
        for (PlayerRef pr : w.getPlayerRefs()) {
            if (pr.getTransform() == null) continue;
            Vector3d pv = pr.getTransform().getPosition();
            if (Math.hypot(pv.x - sx, pv.z - sz) < 120) pr.getPacketHandler().write(pkt);
        }
    }
}
