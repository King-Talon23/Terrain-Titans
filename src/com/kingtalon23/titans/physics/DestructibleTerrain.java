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
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanPart.State;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;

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
    static final int MAX_DEBRIS_GRIDS = 12;

    static final int MAX_TOTAL_GRIDS = 31;

    static final int MAX_STRESS_CELLS = 8192;

    static final double STRESS_DECAY_SEC = 20.0;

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
        for (int i = DELAYED_RELEASES.size() - 1; i >= 0; i--) {
            DelayedRelease dr = DELAYED_RELEASES.get(i);
            if (dr.w != w) continue;
            if (--dr.ticksLeft > 0) continue;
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
            if (dr.part.grid != null && dr.part.state != State.SETTLED) {
                DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, dr.part, null, dr.surf);
                RubbleBodySimulator.Body b = f.body(dr.part);
                if (b != null) {
                    b.v.set(dr.launchV);
                    b.w.set(dr.spin);
                }
            }
        }
    }

    static boolean isPending(World w, int x, int y, int z) {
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

    static final Map<World, List<CrackDisplay>> activeCracks = new WeakHashMap<>();

    record CrackDisplay(double expiresAt, int[] sec, short[] at) {}

    static final int[] COMPACT_IDS = new int[2];

    static boolean compactResolved;

    static int debrisSeq;

    public static void closed(World w) {
        stressByWorld.remove(w);
        activeCracks.remove(w);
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
        if (y >= groundY + 1) return KIND_STRUCTURE;
        return KIND_GROUND;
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

    static int countDebrisGrids() {
        int n = 0;
        for (DebrisPhysicsManager f : DebrisPhysicsManager.all) if (f.felled()) n++;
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
        double speed = Math.max(k.speed(), run * 3.8 + (l == null ? 6.5 : 0.0));
        double force = computeForce(attachedBlocks(root), materialDensity(k), speed);
        if (force < 7.0) return;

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
                    if (force < np.compressiveYield() * 0.35) break;
                    List<int[]> nub = findProtrudingNub(x, ny, z, nubQ, 4);
                    if (!nub.isEmpty()) {
                        for (int[] c : nub) {
                            if (!TitanCombatController.mayChange(w, eye, c[0], c[1], c[2]))
                                continue;
                            BlockReleaseQueue.set(
                                    w,
                                    c[0],
                                    c[1],
                                    c[2],
                                    c[3],
                                    0,
                                    0,
                                    0,
                                    depressed++ % 4 == 0 ? 0 : BlockReleaseQueue.SILENT);
                            JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                        }
                        SleepingTitanManager.dust(
                                es,
                                DebrisSnapshotManager.sort(nid) == DebrisSnapshotManager.WOOD
                                        ? "splinters"
                                        : "tear",
                                new Vector3d(x + 0.5, ny + 0.5, z + 0.5),
                                0.75,
                                TitanEngine.blockName(nid));
                    }
                    break;
                }
                int topY = Integer.MIN_VALUE, topId = 0;
                for (int y = cy + 1; y >= cy - 3; y--) {
                    if (!eye.at(x, y, z)) continue;
                    int id = eye.blocks.get(x, y, z);
                    if (id > 0
                            && TitanEngine.isSolid(id)
                            && classifyLive(id, y, cy) == KIND_GROUND) {
                        topY = y;
                        topId = id;
                        break;
                    }
                }
                if (topY == Integer.MIN_VALUE
                        || !TitanCombatController.mayChange(w, eye, x, topY, z)) continue;

                BreakMaterial mat = BreakMaterial.of(topId);
                MaterialProps props = materialProps(mat);
                int resp = groundResponse(force * (1.0 - 0.35 * (dist / rad)), props.compactable());
                if (resp <= 0) continue;

                long key = TitanShape.key(x, topY, z);
                StressEntry se = stressMap.computeIfAbsent(key, ignored -> new StressEntry());
                se.value += force * (1.0 - 0.3 * (dist / rad));
                se.updatedAt = tNow;

                if (resp == 1 || se.value < props.compressiveYield() * 1.6) {
                    int pct =
                            (int)
                                    KinematicRig.clamp(
                                            20
                                                    + (se.value
                                                                    / Math.max(
                                                                            1.0,
                                                                            props
                                                                                    .compressiveYield()))
                                                            * 30,
                                            15,
                                            70);
                    toCrack.add(new int[] {x, topY, z, pct});
                } else if (resp == 2 && props.compactable() && COMPACT_IDS[0] > 0) {
                    String bname = TitanEngine.blockName(topId);
                    if (bname.contains("Grass") || bname.contains("Snow")) {
                        int target =
                                bname.contains("Snow") && COMPACT_IDS[1] > 0
                                        ? COMPACT_IDS[1]
                                        : COMPACT_IDS[0];
                        BlockReleaseQueue.set(
                                w, x, topY, z, topId, target, 0, 0, BlockReleaseQueue.SILENT);
                    } else {
                        toCrack.add(new int[] {x, topY, z, 55});
                    }
                } else if (resp >= 3 && dist <= rad * 0.62) {
                    int belowId = eye.at(x, topY - 1, z) ? eye.blocks.get(x, topY - 1, z) : 0;
                    if (belowId > 0 && TitanEngine.isSolid(belowId)) {
                        BlockReleaseQueue.set(
                                w,
                                x,
                                topY,
                                z,
                                topId,
                                0,
                                0,
                                0,
                                depressed++ % 8 == 0 ? 0 : BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, x, topY, z);
                        stressMap.remove(key);
                        if (resp == 4
                                && dist <= rad * 0.38
                                && TitanCombatController.mayChange(w, eye, x, topY - 1, z)) {
                            int below2 =
                                    eye.at(x, topY - 2, z) ? eye.blocks.get(x, topY - 2, z) : 0;
                            if (below2 > 0 && TitanEngine.isSolid(below2)) {
                                BlockReleaseQueue.set(
                                        w,
                                        x,
                                        topY - 1,
                                        z,
                                        belowId,
                                        0,
                                        0,
                                        0,
                                        BlockReleaseQueue.SILENT);
                                JoltPhysicsWorld.markDirty(w, x, topY - 1, z);
                            }
                        }
                    }
                }
            }
        }
        if (!toCrack.isEmpty()) showCracks(w, toCrack, 10.0);
        if (stressMap.size() > MAX_STRESS_CELLS) pruneStress(stressMap, tNow);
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
        Vector3d corner = new Vector3d(), local = new Vector3d(), partVel = new Vector3d();
        Map<TitanPart, List<int[]>> seamsByRoot = new HashMap<>();
        Map<TitanPart, List<int[]>> carvedByRoot = new HashMap<>();
        Map<TitanPart, Vector3d> velByRoot = new HashMap<>();
        Map<TitanPart, Double> forceByRoot = new HashMap<>();
        Map<TitanPart, Double> recoilByRoot = new HashMap<>();
        Map<TitanPart, List<int[]>> resistCracks = new HashMap<>();
        Map<TitanPart, Integer> softCountByRoot = new HashMap<>();
        Map<TitanPart, Integer> carveCountByRoot = new HashMap<>();

        for (TitanPart p : TitanEngine.parts) {
            if (p.grid == null
                    || (p.state != State.ATTACHED && p.state != State.HOVER)
                    || p.blocks.size() < 12) continue;
            TitanPart root = TitanEngine.root(p);
            TitanBody k = root.walker;
            if (k == null
                    || k.asleep()
                    || root.dying != null
                    || (k.shape != null && k.shape.kind == TitanSpecies.SLOTH)) continue;

            double dt = p.poseInterval > 1e-4 ? p.poseInterval : 1.0 / 30.0;
            partVel.set(p.pos).sub(p.previousPos).div(dt);
            double speed = Math.max(partVel.length(), k.speed());
            double angMove =
                    Math.abs(p.rot.x - p.previousRot.x)
                            + Math.abs(p.rot.y - p.previousRot.y)
                            + Math.abs(p.rot.z - p.previousRot.z);
            if (speed < 0.25 && angMove < 0.004) continue;

            int[] b = boundsOf(p);
            if (b[0] > b[3]) continue;
            boolean foot = isFootPart(p);
            int groundY = (int) Math.floor(k.groundY());
            double density = materialDensity(k);
            int totalBlocks = attachedBlocks(root);
            double force =
                    computeForce(totalBlocks, density, Math.max(speed, angMove * 30.0 * 4.0));

            double minX = 1e9, minY = 1e9, minZ = 1e9, maxX = -1e9, maxY = -1e9, maxZ = -1e9;
            double leadX = Math.max(-1.4, Math.min(1.4, partVel.x * 0.10));
            double leadZ = Math.max(-1.4, Math.min(1.4, partVel.z * 0.10));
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
                        if (kind == KIND_AIR || (kind == KIND_GROUND && foot && y <= groundY + 1))
                            continue;

                        p.rot.transformInverse(local.set(x + 0.5, y + 0.5, z + 0.5).sub(p.pos))
                                .add(p.pivot);
                        if (p.blockAt(
                                        (int) Math.floor(local.x),
                                        (int) Math.floor(local.y),
                                        (int) Math.floor(local.z))
                                <= 0) {
                            if (Math.abs(leadX) < 0.25 && Math.abs(leadZ) < 0.25) continue;
                            p.rot.transformInverse(
                                            local.set(x + 0.5 - leadX, y + 0.5, z + 0.5 - leadZ)
                                                    .sub(p.pos))
                                    .add(p.pivot);
                            if (p.blockAt(
                                            (int) Math.floor(local.x),
                                            (int) Math.floor(local.y),
                                            (int) Math.floor(local.z))
                                    <= 0) continue;
                        }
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
                        if (kind == KIND_GROUND) {
                            int cc = carveCountByRoot.getOrDefault(root, 0);
                            if (cc < 64 && force >= props.shearStrength() * 0.35) {
                                carveCountByRoot.put(root, cc + 1);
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
                                        .add(partVel.x, Math.max(0.5, partVel.y), partVel.z);
                            }
                            continue;
                        }

                        if (y <= groundY + 2
                                && force >= props.compressiveYield() * 0.35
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
                            List<int[]> nub = findProtrudingNub(x, y, z, nubQ, 4);
                            if (!nub.isEmpty()) {
                                int nMinY = Integer.MAX_VALUE, nMaxY = Integer.MIN_VALUE;
                                for (int[] c : nub) {
                                    nMinY = Math.min(nMinY, c[1]);
                                    nMaxY = Math.max(nMaxY, c[1]);
                                }
                                if (nMaxY - nMinY <= 1) {
                                    for (int[] c : nub) {
                                        if (!TitanCombatController.mayChange(
                                                w, eye, c[0], c[1], c[2])) continue;
                                        BlockReleaseQueue.set(
                                                w,
                                                c[0],
                                                c[1],
                                                c[2],
                                                c[3],
                                                0,
                                                0,
                                                0,
                                                BlockReleaseQueue.SILENT);
                                        JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                                    }
                                    SleepingTitanManager.dust(
                                            es,
                                            DebrisSnapshotManager.sort(id)
                                                            == DebrisSnapshotManager.WOOD
                                                    ? "splinters"
                                                    : "tear",
                                            new Vector3d(x + 0.5, y + 0.5, z + 0.5),
                                            0.75,
                                            TitanEngine.blockName(id));
                                    continue;
                                }
                            }
                        }

                        if (props.recoilFactor() >= 0.35) {
                            recoilByRoot.merge(root, props.recoilFactor() * 0.35, Math::max);
                        }
                        List<int[]> seam =
                                seamsByRoot.computeIfAbsent(root, ignored -> new ArrayList<>());
                        if (seam.size() < 64) {
                            seam.add(new int[] {x, y, z, id});
                            velByRoot
                                    .computeIfAbsent(root, ignored -> new Vector3d())
                                    .add(partVel.x, Math.max(0.1, partVel.y), partVel.z);
                            forceByRoot.merge(root, force, Math::max);
                        }
                    }
                }
            }
        }

        for (Map.Entry<TitanPart, Double> e : recoilByRoot.entrySet()) {
            TitanPart root = e.getKey();
            if (root.walker != null) {
                Vector3d v = velByRoot.getOrDefault(root, new Vector3d());
                Vector3d pushBack = new Vector3d(-v.x, 0, -v.z);
                root.walker.applyRecoil(pushBack, e.getValue());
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
                        forceByRoot.getOrDefault(e.getKey(), 10.0));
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
            World w, TitanPart root, List<int[]> rawSeam, Vector3d sumVel, double impactForce) {
        if (root.walker == null || rawSeam.isEmpty()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        int groundY = (int) Math.floor(root.walker.groundY());

        Vector3d impactPt = new Vector3d();
        for (int[] c : rawSeam) impactPt.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        impactPt.div(Math.max(1, rawSeam.size()));
        double surf = root.walker.surface();

        Vector3d avgVel = new Vector3d(sumVel).div(Math.max(1, rawSeam.size()));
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
        double lateralForce = impactForce * (horizSpeed / Math.max(0.2, avgVel.length()));
        double verticalForce = impactForce * (Math.abs(avgVel.y) / Math.max(0.2, avgVel.length()));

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
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            int baseArea = 0;
            double minProjD = Double.POSITIVE_INFINITY, maxProjD = Double.NEGATIVE_INFINITY;
            double minProjW = Double.POSITIVE_INFINITY, maxProjW = Double.NEGATIVE_INFINITY;
            double perpX = -dirZ, perpZ = dirX;
            double sumShear = 0, sumDensity = 0;
            MaterialProps repProps = materialProps(BreakMaterial.of(comp.get(0)[3]));
            for (int[] c : comp) {
                minY = Math.min(minY, c[1]);
                maxY = Math.max(maxY, c[1]);
                BreakMaterial bm = BreakMaterial.of(c[3]);
                MaterialProps mp = materialProps(bm);
                sumShear += mp.shearStrength();
                sumDensity +=
                        (DebrisSnapshotManager.sort(c[3]) == DebrisSnapshotManager.WOOD
                                ? 1.0
                                : mp.shearStrength() >= 10.0 ? 2.6 : 2.0);
                if (eye.at(c[0], c[1] - 1, c[2])
                        && classifyLive(eye.blocks.get(c[0], c[1] - 1, c[2]), c[1] - 1, groundY)
                                == KIND_GROUND) {
                    baseArea++;
                    double pd = c[0] * dirX + c[2] * dirZ;
                    double pw = c[0] * perpX + c[2] * perpZ;
                    minProjD = Math.min(minProjD, pd);
                    maxProjD = Math.max(maxProjD, pd);
                    minProjW = Math.min(minProjW, pw);
                    maxProjW = Math.max(maxProjW, pw);
                }
            }
            int height = maxY - minY + 1;
            double baseDepth = baseArea > 0 ? Math.max(1.0, (maxProjD - minProjD) + 1.0) : 1.0;
            double baseWidth = baseArea > 0 ? Math.max(1.0, (maxProjW - minProjW) + 1.0) : 1.0;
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
                            hitCap || baseWidth >= 18.0);

            if (fd.mode() == FAIL_RESIST) {
                List<int[]> rc = new ArrayList<>(Math.min(24, rawSeam.size()));
                for (int i = 0; i < Math.min(24, rawSeam.size()); i++)
                    rc.add(new int[] {rawSeam.get(i)[0], rawSeam.get(i)[1], rawSeam.get(i)[2], 45});
                showCracks(w, rc, 8.0);
                Vector3d pushBack = new Vector3d(-dirX, 0, -dirZ);
                root.walker.applyRecoil(pushBack, Math.max(0.45, effProps.recoilFactor() * 0.75));
                return;
            }

            if ((fd.mode() == FAIL_OVERTURN || fd.mode() == FAIL_SHATTER_TOPPLE)
                    && comp.size() >= MIN_TOPPLE_BLOCKS) {
                Vector3d tipSpin = new Vector3d(dirZ * fd.tipOmega(), 0, -dirX * fd.tipOmega());
                Vector3d tipVel = new Vector3d(dirX * fd.pushSpeed(), 0.35, dirZ * fd.pushSpeed());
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
                    int totalGrids = TitanEngine.parts.size();
                    if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) {
                        if (DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS)) {
                            activeDebris--;
                            totalGrids--;
                        } else if (DebrisPhysicsManager.forceSettleOldest(w)) {
                            activeDebris--;
                            totalGrids--;
                        }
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
                                q.pos.set(mid);
                                q.rot.identity();
                                DELAYED_RELEASES.add(
                                        new DelayedRelease(w, q, piece, surf, pVel, pSpin, 3));
                            });
                    TitanEngine.brief = brief;
                    launchedAny = true;
                }
                if (launchedAny) return;
            }
        }

        double sc = root.walker.scale;
        int maxBreach = Math.min(48, Math.max(22, (int) Math.round(22.0 * sc * sc)));
        int maxCrush = Math.min(6, Math.max(2, (int) Math.round(3.0 * sc)));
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
                        if (d2 > 0) {
                            if (rimCracks.size() < 56)
                                rimCracks.add(new int[] {bx, by, bz, d2 == 1 ? 65 : 35});
                            continue;
                        }
                        if (broken.size() + coreBoulder.size() >= maxBreach) continue;
                        if (broken.size() < maxCrush) {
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
                            SleepingTitanManager.dust(
                                    es,
                                    DebrisSnapshotManager.sort(id) == DebrisSnapshotManager.WOOD
                                            ? "splinters"
                                            : "tear",
                                    new Vector3d(bx + 0.5, by + 0.5, bz + 0.5),
                                    0.9,
                                    TitanEngine.blockName(id));
                        } else {
                            coreBoulder.add(new int[] {bx, by, bz, id});
                        }
                    }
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
        if (coreBoulder.size() >= MIN_HERO_ISLAND_BLOCKS) {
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
            int target =
                    island.size() >= 140
                            ? 4
                            : island.size() >= 84 ? 3 : island.size() >= 48 ? 2 : 1;
            fracturedChunks.addAll(
                    voronoiSplit(island, impactPt, target, TitanEngine.rng.nextLong()));
        }
        fracturedChunks.sort((a, b) -> Integer.compare(b.size(), a.size()));

        for (List<int[]> island : fracturedChunks) {
            if (island.size() < MIN_HERO_ISLAND_BLOCKS) {
                for (int i = 0; i < island.size(); i++) {
                    int[] c = island.get(i);
                    if (!eye.at(c[0], c[1], c[2])) continue;
                    int id = eye.blocks.get(c[0], c[1], c[2]);
                    if (id > 0) {
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], id, 0, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                    }
                    if (i % 3 == 0 && id > 0)
                        SleepingTitanManager.dust(
                                es,
                                DebrisSnapshotManager.sort(id) == DebrisSnapshotManager.WOOD
                                        ? "splinters"
                                        : "tear",
                                new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                                0.75,
                                TitanEngine.blockName(id));
                }
                sweepHangingFoliage(w, eye, island);
                continue;
            }

            int activeDebris = countDebrisGrids();
            int totalGrids = TitanEngine.parts.size();
            if (!admitHeroDebris(island.size(), activeDebris, totalGrids)) {
                if (DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS)) {
                    activeDebris--;
                    totalGrids--;
                } else if (DebrisPhysicsManager.forceSettleOldest(w)) {
                    activeDebris--;
                    totalGrids--;
                }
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
            if (spanX >= 60 || height >= 60 || spanZ >= 60) continue;

            if (!admitHeroDebris(island.size(), activeDebris, totalGrids)) {
                cascadeDrop(w, eye, island, groundY);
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
            Vector3d sep = new Vector3d(mid).sub(impactPt);
            if (sep.lengthSquared() > 1e-4) sep.normalize().mul(0.45);
            else sep.zero();
            Vector3d carry = new Vector3d(avgVel.x, 0, avgVel.z).mul(0.16);
            if (carry.length() > 1.8) carry.normalize(1.8);
            Vector3d launchV =
                    new Vector3d(sep.x + carry.x, Math.max(-0.25, sep.y * 0.35), sep.z + carry.z);
            double breachOmega = KinematicRig.clamp(horizSpeed * 0.16, 0.35, 1.8);
            Vector3d spin = new Vector3d(dirZ * breachOmega, 0, -dirX * breachOmega);
            SleepingTitanManager.dust(
                    es, "tear", mid, 0.9, TitanEngine.blockName(island.get(0)[3]));

            boolean brief = TitanEngine.brief;
            TitanEngine.brief = false;
            String label =
                    "dtv2_"
                            + (++debrisSeq)
                            + "_"
                            + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.')));
            markPending(w, island);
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
                        q.pos.set(mid);
                        q.rot.identity();
                        DELAYED_RELEASES.add(
                                new DelayedRelease(w, q, island, surf, launchV, spin, 3));
                    });
            TitanEngine.brief = brief;
        }
    }

    static void handleSecondaryImpact(World w, Vector3d hitAt, Vector3d inVel, double impactForce) {
        if (!w.isAlive() || impactForce < 5.0 || TitanCombatController.nearSpawn(w, hitAt)) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        int hx = (int) Math.floor(hitAt.x),
                hy = (int) Math.floor(hitAt.y),
                hz = (int) Math.floor(hitAt.z);
        int sx = 0, sy = 0, sz = 0, sid = 0;
        boolean found = false;
        double gTop = TitanEngine.groundTop(w, hx, hz, hy + 8, hy - 24);
        int groundY = Double.isNaN(gTop) ? hy - 2 : (int) Math.floor(gTop);
        outer:
        for (int dy = 0; dy <= 2; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int bx = hx + dx, by = hy + dy, bz = hz + dz;
                    if (!eye.at(bx, by, bz) || isPending(w, bx, by, bz)) continue;
                    int id = eye.blocks.get(bx, by, bz);
                    if (id <= 0 || classifyLive(id, by, groundY) != KIND_STRUCTURE) continue;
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
        if (comp.size() < MIN_TOPPLE_BLOCKS || hitCap) return;

        double hSpd = Math.hypot(inVel.x, inVel.z);
        double dirX = hSpd > 0.25 ? inVel.x / hSpd : 1.0;
        double dirZ = hSpd > 0.25 ? inVel.z / hSpd : 0.0;
        double perpX = -dirZ, perpZ = dirX;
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
                        impactForce,
                        impactForce * 0.25,
                        effProps,
                        sumDensity / comp.size(),
                        baseWidth >= 18.0);
        if (fd.mode() != FAIL_OVERTURN && fd.mode() != FAIL_SHATTER_TOPPLE) return;

        int activeDebris = countDebrisGrids(), totalGrids = TitanEngine.parts.size();
        if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) {
            if (DebrisPhysicsManager.crumbleSmallestShard(w, MIN_HERO_ISLAND_BLOCKS)) {
                activeDebris--;
                totalGrids--;
            } else if (DebrisPhysicsManager.forceSettleOldest(w)) {
                activeDebris--;
                totalGrids--;
            }
        }
        if (activeDebris >= MAX_DEBRIS_GRIDS || totalGrids >= MAX_TOTAL_GRIDS) return;

        int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
        double mx = 0, my = 0, mz = 0;
        for (int[] c : comp) {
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
        if (bx - ax >= 58 || by - ay >= 58 || bz - az >= 58) return;
        List<TitanPart.Cell> cells = new ArrayList<>(comp.size());
        for (int[] c : comp) {
            int rot = eye.at(c[0], c[1], c[2]) ? eye.blocks.getRotationIndex(c[0], c[1], c[2]) : 0;
            cells.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], rot, 0));
        }
        Vector3d mid = new Vector3d(mx / comp.size(), my / comp.size(), mz / comp.size());
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.dust(
                es,
                DebrisSnapshotManager.sort(sid) == DebrisSnapshotManager.WOOD
                        ? "splinters"
                        : "tear",
                hitAt,
                0.9,
                TitanEngine.blockName(sid));
        boolean brief = TitanEngine.brief;
        TitanEngine.brief = false;
        String label = "dtv2_chain_" + (++debrisSeq);
        markPending(w, comp);
        Vector3d tipVel = new Vector3d(dirX * fd.pushSpeed(), 0.25, dirZ * fd.pushSpeed());
        Vector3d tipSpin = new Vector3d(dirZ * fd.tipOmega(), 0, -dirX * fd.tipOmega());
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
                    q.pos.set(mid);
                    q.rot.identity();
                    DELAYED_RELEASES.add(
                            new DelayedRelease(w, q, comp, groundY, tipVel, tipSpin, 3));
                });
        TitanEngine.brief = brief;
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

    static void cascadeDrop(
            World w, SleepingTitanManager.Eye eye, List<int[]> island, int groundY) {
        island.sort((a, b) -> Integer.compare(a[1], b[1]));
        for (int[] c : island) {
            if (!eye.at(c[0], c[1], c[2])) continue;
            BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
            int ty = c[1];
            while (ty > groundY
                    && eye.at(c[0], ty - 1, c[2])
                    && eye.blocks.get(c[0], ty - 1, c[2]) == 0) ty--;
            if (ty != c[1])
                BlockReleaseQueue.set(w, c[0], ty, c[2], 0, c[3], 0, 0, BlockReleaseQueue.SILENT);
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
            if (spawnedLips >= 3 && island.size() >= MIN_HERO_ISLAND_BLOCKS) continue;
            if (island.size() < MIN_HERO_ISLAND_BLOCKS) {
                for (int i = 0; i < island.size(); i++) {
                    int[] c = island.get(i);
                    if (!eye.at(c[0], c[1], c[2])) continue;
                    int id = eye.blocks.get(c[0], c[1], c[2]);
                    if (id > 0 && TitanCombatController.mayChange(w, eye, c[0], c[1], c[2])) {
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], id, 0, 0, 0, BlockReleaseQueue.SILENT);
                        JoltPhysicsWorld.markDirty(w, c[0], c[1], c[2]);
                        if (i % 3 == 0)
                            SleepingTitanManager.dust(
                                    es,
                                    DebrisSnapshotManager.sort(id) == DebrisSnapshotManager.WOOD
                                            ? "splinters"
                                            : "tear",
                                    new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                                    0.7,
                                    TitanEngine.blockName(id));
                    }
                }
                sweepHangingFoliage(w, eye, island);
                continue;
            }
            int activeDebris = countDebrisGrids();
            int totalGrids = TitanEngine.parts.size();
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
