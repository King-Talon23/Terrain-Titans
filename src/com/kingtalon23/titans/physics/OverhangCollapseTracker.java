package com.kingtalon23.titans.physics;

import static com.kingtalon23.titans.physics.TerrainImpactHandler.*;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

public final class OverhangCollapseTracker {
    static final class Hang {
        interface Is {
            int sort(int x, int y, int z);
        }

        private final Is is;
        private final int most, maxGroundY;
        private final ArrayDeque<Long> from = new ArrayDeque<>(), todo = new ArrayDeque<>();
        private final Set<Long> seen = new HashSet<>(), holds = new HashSet<>();
        private List<int[]> one = new ArrayList<>();
        private boolean firm;

        Hang(List<int[]> gone, Is is, int most) {
            this(gone, is, most, Integer.MAX_VALUE);
        }

        Hang(List<int[]> gone, Is is, int most, int maxGroundY) {
            this.is = is;
            this.most = most;
            this.maxGroundY = maxGroundY;
            for (int[] c : gone)
                for (int i = 0; i < 6; i++)
                    from.add(
                            TitanShape.key(
                                    c[0] + (i == 0 ? 1 : i == 1 ? -1 : 0),
                                    c[1] + (i == 2 ? 1 : i == 3 ? -1 : 0),
                                    c[2] + (i == 4 ? 1 : i == 5 ? -1 : 0)));
        }

        boolean done() {
            return from.isEmpty() && todo.isEmpty() && one.isEmpty();
        }

        @Nullable
        List<int[]> next(long until) {
            int n = 0;
            while (true) {
                if (todo.isEmpty()) {
                    if (!one.isEmpty()) {
                        List<int[]> l = one;
                        boolean stands = firm;
                        one = new ArrayList<>();
                        firm = false;
                        if (!stands) return l;
                        for (int[] c : l) holds.add(TitanShape.key(c[0], c[1], c[2]));
                    }
                    if (from.isEmpty()) return null;
                    long k = from.poll();
                    if (seen.contains(k)
                            || !hangs(TitanShape.kx(k), TitanShape.ky(k), TitanShape.kz(k)))
                        continue;
                    seen.add(k);
                    todo.add(k);
                }
                long k = todo.poll();
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                one.add(new int[] {x, y, z});
                for (int i = 0; i < 27 && !firm; i++) {
                    if (i == 13) continue;
                    int a = x + i % 3 - 1,
                            b = y + i / 3 % 3 - 1,
                            c = z + i / 9 - 1,
                            s = is.sort(a, b, c);
                    if (s == NONE || s == LEAF || s == BUSH) continue;
                    long q = TitanShape.key(a, b, c);
                    boolean groundLand = s == LAND && b <= maxGroundY;
                    if (holds.contains(q)
                            || groundLand
                                    && Math.abs(a - x) + Math.abs(b - y) + Math.abs(c - z) == 1) {
                        firm = true;
                        break;
                    }
                    if (!groundLand && seen.add(q)) todo.add(q);
                }
                if (one.size() + todo.size() > most) firm = true;
                if (firm) {
                    for (long q : todo)
                        one.add(new int[] {TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q)});
                    todo.clear();
                }
                if ((++n & 15) == 0 && System.nanoTime() > until) return null;
            }
        }

        private boolean hangs(int x, int y, int z) {
            int s = is.sort(x, y, z);
            return s == MADE || s == WOOD || (s == LAND && y > maxGroundY);
        }
    }

    record Loose(World w, TitanPart root, double s, Hang hang) {}

    static final List<Loose> hanging = new ArrayList<>();

    static final List<LeafSweep> leafSweeps = new ArrayList<>();

    public static void decayLeaves(World w, List<int[]> broken) {
        if (broken == null || broken.isEmpty() || !w.isAlive()) return;
        leafSweeps.add(new LeafSweep(w, broken));
    }

    static void checkHanging(World w, TitanPart root, double s, List<int[]> removed) {
        if (removed == null || removed.isEmpty() || !w.isAlive() || off()) return;
        Set<Long> gone = new HashSet<>(removed.size() * 2);
        for (int[] c : removed) gone.add(TitanShape.key(c[0], c[1], c[2]));
        Hang.Is is = built(w);
        int maxGroundY =
                root != null && root.walker != null
                        ? (int) Math.floor(root.walker.groundY()) + 8
                        : Integer.MAX_VALUE;
        hanging.add(
                new Loose(
                        w,
                        root,
                        s,
                        new Hang(
                                removed,
                                (x, y, z) ->
                                        gone.contains(TitanShape.key(x, y, z))
                                                ? NONE
                                                : is.sort(x, y, z),
                                (int) n("hangs", 28000),
                                maxGroundY)));
    }

    static final class LeafSweep {
        private static final int RADIUS = 64, MAX_LEAVES = 80000, SUPPORT = 6;
        private static final int[][] F6 = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
        };
        final World w;
        final ArrayDeque<Long> seeds = new ArrayDeque<>(), explore = new ArrayDeque<>();
        final Map<Long, Integer> stepDist = new LinkedHashMap<>(), leafIds = new LinkedHashMap<>();
        final Set<Long> woodAdj = new HashSet<>(), farAdj = new HashSet<>();
        List<int[]> doomed;
        int idx;
        boolean seeded, solved;

        LeafSweep(World w, List<int[]> broken) {
            this.w = w;
            int step = Math.max(1, broken.size() / 2000);
            Set<Long> seen = new HashSet<>();
            for (int i = 0; i < broken.size(); i += step) {
                int[] c = broken.get(i);
                for (int dx = -2; dx <= 2; dx++)
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dz = -2; dz <= 2; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            long k = TitanShape.key(c[0] + dx, c[1] + dy, c[2] + dz);
                            if (seen.add(k)) seeds.add(k);
                        }
            }
        }

        boolean step(long until) {
            FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
            int ops = 0;
            if (!seeded) {
                while (!seeds.isEmpty()) {
                    if ((++ops & 31) == 0 && System.nanoTime() > until) return false;
                    long k = seeds.poll();
                    if (stepDist.containsKey(k)) continue;
                    int x = TitanShape.kx(k),
                            y = TitanShape.ky(k),
                            z = TitanShape.kz(k),
                            id = land.id(x, y, z);
                    if (sort(id) == LEAF && land.breaks(x, y, z, id)) {
                        stepDist.put(k, 1);
                        leafIds.put(k, id);
                        explore.add(k);
                    }
                }
                seeded = true;
            }
            if (!solved) {
                while (!explore.isEmpty()) {
                    if ((++ops & 15) == 0 && System.nanoTime() > until) return false;
                    long k = explore.poll();
                    int d = stepDist.get(k),
                            x = TitanShape.kx(k),
                            y = TitanShape.ky(k),
                            z = TitanShape.kz(k);
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dy = -1; dy <= 1; dy++)
                            for (int dz = -1; dz <= 1; dz++) {
                                if (dx == 0 && dy == 0 && dz == 0) continue;
                                int nx = x + dx, ny = y + dy, nz = z + dz;
                                long nk = TitanShape.key(nx, ny, nz);
                                Integer lid = leafIds.get(nk);
                                if (lid != null) continue;
                                int nid = land.id(nx, ny, nz);
                                if (nid == Integer.MIN_VALUE) {
                                    woodAdj.add(k);
                                    continue;
                                }
                                int o = sort(nid);
                                if (o == WOOD && !DebrisSnapshotManager.pending(w, nx, ny, nz))
                                    woodAdj.add(k);
                                else if (o == LEAF) {
                                    if (d < RADIUS
                                            && leafIds.size() < MAX_LEAVES
                                            && land.breaks(nx, ny, nz, nid)) {
                                        stepDist.put(nk, d + 1);
                                        leafIds.put(nk, nid);
                                        explore.add(nk);
                                    } else farAdj.add(k);
                                }
                            }
                }
                Map<Long, Integer> wd = new LinkedHashMap<>();
                ArrayDeque<Long> q = new ArrayDeque<>();
                for (long k : woodAdj) {
                    wd.put(k, 1);
                    q.add(k);
                }
                while (!q.isEmpty()) {
                    long u = q.poll();
                    int d = wd.get(u);
                    if (d >= SUPPORT) continue;
                    int x = TitanShape.kx(u), y = TitanShape.ky(u), z = TitanShape.kz(u);
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dy = -1; dy <= 1; dy++)
                            for (int dz = -1; dz <= 1; dz++) {
                                if (dx == 0 && dy == 0 && dz == 0) continue;
                                long nk = TitanShape.key(x + dx, y + dy, z + dz);
                                if (leafIds.containsKey(nk) && !wd.containsKey(nk)) {
                                    wd.put(nk, d + 1);
                                    q.add(nk);
                                }
                            }
                }
                Set<Long> keep = new HashSet<>(wd.keySet());
                for (int pass = 0; pass < 2; pass++) {
                    List<Long> drop = new ArrayList<>();
                    for (long k : keep) {
                        if (stepDist.getOrDefault(k, 99) > 4) continue;
                        int x = TitanShape.kx(k),
                                y = TitanShape.ky(k),
                                z = TitanShape.kz(k),
                                faces = 0;
                        for (int[] f : F6) {
                            int nx = x + f[0], ny = y + f[1], nz = z + f[2];
                            long nk = TitanShape.key(nx, ny, nz);
                            if (keep.contains(nk)) {
                                faces++;
                                break;
                            }
                            if (!leafIds.containsKey(nk)) {
                                int o = sort(land.id(nx, ny, nz));
                                if (o == WOOD || o == LEAF) {
                                    faces++;
                                    break;
                                }
                            }
                        }
                        if (faces == 0) drop.add(k);
                    }
                    if (drop.isEmpty()) break;
                    keep.removeAll(drop);
                }
                doomed = new ArrayList<>();
                for (Map.Entry<Long, Integer> e : leafIds.entrySet()) {
                    long k = e.getKey();
                    if (!keep.contains(k))
                        doomed.add(
                                new int[] {
                                    TitanShape.kx(k),
                                    TitanShape.ky(k),
                                    TitanShape.kz(k),
                                    e.getValue()
                                });
                }
                solved = true;
            }
            Store<EntityStore> es = w.getEntityStore().getStore();
            int batch = 0, puffs = 0;
            while (idx < doomed.size() && batch < 6400) {
                int[] c = doomed.get(idx++);
                int cur = land.id(c[0], c[1], c[2]);
                if (sort(cur) != LEAF || !land.breaks(c[0], c[1], c[2], cur)) continue;
                if (BlockReleaseQueue.set(
                        w, c[0], c[1], c[2], cur, 0, 0, 0, BlockReleaseQueue.SILENT)) {
                    batch++;
                    if (puffs < 3 && TitanEngine.rng.nextInt(18) == 0) {
                        puffs++;
                        SleepingTitanManager.dust(
                                es, "leaves", at(c), 0.9, TitanEngine.blockName(cur));
                    }
                }
            }
            return idx >= doomed.size();
        }
    }

    public static boolean busy(World w) {
        for (Loose l : hanging) if (l.w == w) return true;
        for (LeafSweep ls : leafSweeps) if (ls.w == w) return true;
        return false;
    }

    public static void work(World w) {
        DebrisSnapshotManager.drain(w);
        hanging.removeIf(l -> !l.w.isAlive());
        leafSweeps.removeIf(ls -> !ls.w.isAlive());
        long hangUntil = System.nanoTime() + (long) (1e6 * n("searchMs", 28.0));
        int collapsed = 0;
        for (int i = hanging.size() - 1; i >= 0 && collapsed < 16; i--) {
            Loose l = hanging.get(i);
            if (l.w != w) continue;
            long sliceUntil = Math.min(hangUntil, System.nanoTime() + 6_000_000L);
            while (collapsed < 16 && System.nanoTime() < sliceUntil) {
                List<int[]> piece = l.hang.next(sliceUntil);
                if (piece != null) {
                    comes(w, l, piece);
                    collapsed++;
                }
                if (l.hang.done()) {
                    hanging.remove(i);
                    break;
                }
                if (piece == null) break;
            }
            if (System.nanoTime() >= hangUntil) break;
        }
        while (hanging.size() > 24) hanging.remove(0);
        long leafUntil = System.nanoTime() + 16_000_000L;
        for (int i = 0; i < leafSweeps.size(); i++) {
            LeafSweep ls = leafSweeps.get(i);
            if (ls.w != w) continue;
            if (ls.step(leafUntil)) leafSweeps.remove(i--);
            if (System.nanoTime() > leafUntil) break;
        }
    }

    static Hang.Is built(World w) {
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        BurrowController.Put put = PlayerClaimTracker.put(w);
        return (x, y, z) -> {
            int id = land.id(x, y, z), o = sort(id);
            if (id == Integer.MIN_VALUE) return LAND;
            return o == LAND && put.at(x, y, z, id)
                            || o == NONE && id > 0 && TitanEngine.isSolid(id)
                    ? MADE
                    : o;
        };
    }

    static void comes(World w, Loose l, List<int[]> piece) {
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        List<int[]> of = new ArrayList<>();
        Vector3d mid = new Vector3d();
        for (int[] c : piece) {
            int id = land.id(c[0], c[1], c[2]);
            if (id <= 0) continue;
            if (!land.breaks(c[0], c[1], c[2], id)) continue;
            of.add(new int[] {c[0], c[1], c[2], id});
            mid.add(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        }
        if (of.isEmpty()) return;
        mid.div(of.size());
        Vector3d out = new Vector3d(mid.x - l.root.pos.x, 0, mid.z - l.root.pos.z);
        if (out.lengthSquared() > 1e-4) out.normalize(4.5 * Math.sqrt(l.s));
        out.y = -7.5;
        Meets m = all.computeIfAbsent(l.root, r -> new Meets());
        m.houses += of.size();
        breaks(w, l.root, of, out, l.s, (int) n("roof", 1600), m);
        decayLeaves(w, of);
        int woodCount = 0;
        for (int[] c : of) if (sort(c[3]) == WOOD) woodCount++;
        if (woodCount >= 20) {
            int gY =
                    l.root != null && l.root.walker != null
                            ? (int) Math.floor(l.root.walker.groundY())
                            : 112;
            TitanEngine.later(w, 3, () -> sweepFloatingCanopy(w, of, gY));
        } else {
            TitanEngine.later(w, 12, () -> decayLeaves(w, of));
        }
    }

    static void sweepFloatingCanopy(World w, List<int[]> collapsed, int minGroundY) {
        if (collapsed == null || collapsed.isEmpty() || !w.isAlive()) return;
        FootstepCrushHandler.Live land = new FootstepCrushHandler.Live(w);
        Store<EntityStore> es = w.getEntityStore().getStore();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] c : collapsed) {
            if (c[0] < minX) minX = c[0];
            if (c[0] > maxX) maxX = c[0];
            if (c[1] < minY) minY = c[1];
            if (c[1] > maxY) maxY = c[1];
            if (c[2] < minZ) minZ = c[2];
            if (c[2] > maxZ) maxZ = c[2];
        }
        int pad = 36;
        int bx1 = minX - pad, bx2 = maxX + pad;
        int by1 = Math.max(minGroundY + 5, minY - 4), by2 = maxY + pad;
        int bz1 = minZ - pad, bz2 = maxZ + pad;
        if ((long) (bx2 - bx1 + 1) * (by2 - by1 + 1) * (bz2 - bz1 + 1) > 2_400_000L) {
            int cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
            bx1 = cx - 72;
            bx2 = cx + 72;
            bz1 = cz - 72;
            bz2 = cz + 72;
            by2 = Math.min(by2, by1 + 108);
        }

        Set<Long> groundedWood = new HashSet<>(), checkedWood = new HashSet<>();
        List<int[]> doomedWood = new ArrayList<>(),
                boxLeaves = new ArrayList<>(),
                boxDeco = new ArrayList<>();

        for (int x = bx1; x <= bx2; x++) {
            for (int z = bz1; z <= bz2; z++) {
                for (int y = by1; y <= by2; y++) {
                    int id = land.id(x, y, z);
                    if (id <= 0) continue;
                    int o = sort(id);
                    if (o == LEAF) {
                        if (land.breaks(x, y, z, id)) boxLeaves.add(new int[] {x, y, z, id});
                    } else if (o == BUSH
                            || (o == NONE && TitanEngine.blockName(id).startsWith("Plant_"))) {
                        if (land.breaks(x, y, z, id)) boxDeco.add(new int[] {x, y, z, id});
                    } else if ((o == WOOD || o == MADE)
                            && !DebrisSnapshotManager.pending(w, x, y, z)) {
                        long nk = TitanShape.key(x, y, z);
                        if (checkedWood.contains(nk)) continue;
                        ArrayDeque<Long> wq = new ArrayDeque<>();
                        Set<Long> wseen = new HashSet<>();
                        List<int[]> wcomp = new ArrayList<>();
                        boolean anchored = false;
                        wseen.add(nk);
                        wq.add(nk);
                        while (!wq.isEmpty() && wcomp.size() < 12000) {
                            long wk = wq.poll();
                            int wx = TitanShape.kx(wk),
                                    wy = TitanShape.ky(wk),
                                    wz = TitanShape.kz(wk);
                            if (DebrisSnapshotManager.pending(w, wx, wy, wz)) continue;
                            int wid = land.id(wx, wy, wz);
                            if (wid <= 0) continue;
                            int wo = sort(wid);
                            if (wo == LAND && wy <= minGroundY + 6) {
                                anchored = true;
                                break;
                            }
                            if (wo == WOOD && wy <= minGroundY + 3) {
                                anchored = true;
                                break;
                            }
                            if (wo != WOOD && wo != MADE && !(wo == LAND && wy > minGroundY + 6))
                                continue;
                            wcomp.add(new int[] {wx, wy, wz, wid});
                            for (int a = -1; a <= 1; a++)
                                for (int b = -1; b <= 1; b++)
                                    for (int c2 = -1; c2 <= 1; c2++) {
                                        if (a == 0 && b == 0 && c2 == 0) continue;
                                        int ax = wx + a, ay = wy + b, az = wz + c2;
                                        long ak = TitanShape.key(ax, ay, az);
                                        if (!wseen.add(ak)) continue;
                                        int aid = land.id(ax, ay, az), ao = sort(aid);
                                        if (ao == WOOD || ao == MADE || ao == LAND) wq.add(ak);
                                    }
                        }
                        if (wcomp.size() >= 12000) anchored = true;
                        checkedWood.addAll(wseen);
                        if (anchored) groundedWood.addAll(wseen);
                        else doomedWood.addAll(wcomp);
                    }
                }
            }
        }

        Map<Long, Integer> leafMap = new LinkedHashMap<>(boxLeaves.size() * 2);
        for (int[] lc : boxLeaves) leafMap.put(TitanShape.key(lc[0], lc[1], lc[2]), lc[3]);
        Map<Long, Integer> keepDist = new LinkedHashMap<>();
        ArrayDeque<Long> kq = new ArrayDeque<>();
        for (long lk : leafMap.keySet()) {
            int x = TitanShape.kx(lk), y = TitanShape.ky(lk), z = TitanShape.kz(lk);
            boolean adj = false;
            for (int dx = -1; dx <= 1 && !adj; dx++)
                for (int dy = -1; dy <= 1 && !adj; dy++)
                    for (int dz = -1; dz <= 1 && !adj; dz++) {
                        long ak = TitanShape.key(x + dx, y + dy, z + dz);
                        if (groundedWood.contains(ak)) adj = true;
                    }
            if (adj) {
                keepDist.put(lk, 1);
                kq.add(lk);
            }
        }
        while (!kq.isEmpty()) {
            long u = kq.poll();
            int d = keepDist.get(u);
            if (d >= 6) continue;
            int x = TitanShape.kx(u), y = TitanShape.ky(u), z = TitanShape.kz(u);
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        long nk = TitanShape.key(x + dx, y + dy, z + dz);
                        if (leafMap.containsKey(nk) && !keepDist.containsKey(nk)) {
                            keepDist.put(nk, d + 1);
                            kq.add(nk);
                        }
                    }
        }

        int clearedWood = 0, clearedLeaves = 0;
        for (int[] wc : doomedWood) {
            if (land.breaks(wc[0], wc[1], wc[2], wc[3])
                    && BlockReleaseQueue.set(
                            w, wc[0], wc[1], wc[2], wc[3], 0, 0, 0, BlockReleaseQueue.SILENT)) {
                clearedWood++;
                if (clearedWood % 160 == 0)
                    SleepingTitanManager.dust(
                            es, "tear", at(wc), 1.2, TitanEngine.blockName(wc[3]));
            }
        }
        for (Map.Entry<Long, Integer> e : leafMap.entrySet()) {
            if (keepDist.containsKey(e.getKey())) continue;
            int lx = TitanShape.kx(e.getKey()),
                    ly = TitanShape.ky(e.getKey()),
                    lz = TitanShape.kz(e.getKey()),
                    lid = e.getValue();
            if (BlockReleaseQueue.set(w, lx, ly, lz, lid, 0, 0, 0, BlockReleaseQueue.SILENT)) {
                clearedLeaves++;
                if (clearedLeaves % 300 == 0)
                    SleepingTitanManager.dust(
                            es,
                            "leaves",
                            new Vector3d(lx + 0.5, ly + 0.5, lz + 0.5),
                            1.1,
                            TitanEngine.blockName(lid));
            }
        }
        for (int[] dc : boxDeco) {
            int below = land.id(dc[0], dc[1] - 1, dc[2]);
            if (below <= 0 || sort(below) == NONE)
                BlockReleaseQueue.set(
                        w, dc[0], dc[1], dc[2], dc[3], 0, 0, 0, BlockReleaseQueue.SILENT);
        }
        if (clearedWood + clearedLeaves > 0) {
            TitanEngine.log(
                    "RAM sweepFloatingCanopy(bbox): cleared "
                            + clearedWood
                            + " floating bough blocks + "
                            + clearedLeaves
                            + " orphaned leaves");
        }
    }

    static boolean isColossalWood(FootstepCrushHandler.Live land, int sx, int sy, int sz) {
        if (sort(land.id(sx, sy, sz)) != WOOD) return false;
        ArrayDeque<Long> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        long sk = TitanShape.key(sx, sy, sz);
        seen.add(sk);
        q.add(sk);
        while (!q.isEmpty()) {
            long k = q.poll();
            if (seen.size() > 5400) return true;
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        int nx = x + dx, ny = y + dy, nz = z + dz;
                        long nk = TitanShape.key(nx, ny, nz);
                        if (!seen.contains(nk) && sort(land.id(nx, ny, nz)) == WOOD) {
                            seen.add(nk);
                            q.add(nk);
                        }
                    }
        }
        return false;
    }

    static void shatterColossalWood(
            World w,
            TitanPart root,
            Meets m,
            Vector3d at,
            @Nullable Vector3d way,
            double r,
            double s,
            FootstepCrushHandler.Live land) {
        if (TitanCombatController.nearSpawn(w, at)) return;
        TitanShape.Noise rough = new TitanShape.Noise(TitanEngine.rng.nextInt());
        List<int[]> solid = new ArrayList<>(), leaves = new ArrayList<>();
        int R = (int) Math.ceil(1.25 * r), H = (int) Math.ceil(1.55 * r);
        int cx = (int) Math.floor(at.x), cy = (int) Math.floor(at.y), cz = (int) Math.floor(at.z);
        int minY = root.walker != null ? (int) Math.floor(root.walker.groundY()) : cy - R;
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double hd = Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z);
                if (hd > 1.25 * r) continue;
                for (int y = Math.max(minY, cy - (int) (0.65 * R)); y <= cy + H; y++) {
                    double d = Math.hypot(hd, (y + 0.5 - at.y) * 0.72);
                    if (d > r * (0.86 + 0.34 * rough.value(x * 0.35, y * 0.35, z * 0.35))) continue;
                    int id = land.id(x, y, z), o = sort(id);
                    if ((o == WOOD || o == MADE || o == LEAF) && land.breaks(x, y, z, id)) {
                        if (o == LEAF) leaves.add(new int[] {x, y, z, id});
                        else solid.add(new int[] {x, y, z, id});
                    }
                }
            }
        for (int[] c : leaves)
            BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
        if (solid.isEmpty()) {
            if (!leaves.isEmpty()) decayLeaves(w, leaves);
            return;
        }
        m.houses += solid.size();
        double q = Math.sqrt(s);
        Vector3d v =
                way != null && way.lengthSquared() > 1e-4
                        ? new Vector3d(way).normalize(20 * q)
                        : new Vector3d(at.x - root.pos.x, 0, at.z - root.pos.z);
        if (v.lengthSquared() < 1e-4) v.set(1, 0, 0);
        if (way == null || way.lengthSquared() <= 1e-4) v.normalize(18 * q);
        v.y = 5.5 + 3.0 * q;
        m.knockedAt = now();
        breaks(w, root, solid, v, s, 680, m);
        decayLeaves(w, solid);
        Set<Long> gone = new HashSet<>();
        for (int[] c : solid) gone.add(TitanShape.key(c[0], c[1], c[2]));
        for (int[] c : leaves) gone.add(TitanShape.key(c[0], c[1], c[2]));
        Hang.Is is = built(w);
        int maxGroundY =
                root != null && root.walker != null
                        ? (int) Math.floor(root.walker.groundY()) + 8
                        : Integer.MAX_VALUE;
        hanging.add(
                new Loose(
                        w,
                        root,
                        s,
                        new Hang(
                                solid,
                                (x, y, z) ->
                                        gone.contains(TitanShape.key(x, y, z))
                                                ? NONE
                                                : is.sort(x, y, z),
                                28000,
                                maxGroundY)));
        collapseSeveredCrown(w, root, m, solid, gone, v, s, land);
    }

    static void collapseSeveredCrown(
            World w,
            TitanPart root,
            Meets m,
            List<int[]> solid,
            Set<Long> gone,
            Vector3d v,
            double s,
            FootstepCrushHandler.Live land) {
        int minY =
                root.walker != null ? (int) Math.floor(root.walker.groundY()) : Integer.MAX_VALUE;
        if (minY == Integer.MAX_VALUE) for (int[] c : solid) minY = Math.min(minY, c[1]);
        Set<Long> visitedSeeds = new HashSet<>();
        int toppled = 0;
        for (int i = 0; i < solid.size() && toppled < 6; i++) {
            int[] c = solid.get(i);
            int ax = c[0], ay = c[1] + 1, az = c[2];
            long sk = TitanShape.key(ax, ay, az);
            if (gone.contains(sk)
                    || visitedSeeds.contains(sk)
                    || DebrisSnapshotManager.pending(w, ax, ay, az)) continue;
            int id = land.id(ax, ay, az), o = sort(id);
            if (o != WOOD && o != MADE) continue;
            ArrayDeque<Long> q = new ArrayDeque<>();
            Set<Long> seen = new HashSet<>();
            List<int[]> skeleton = new ArrayList<>();
            seen.add(sk);
            q.add(sk);
            boolean anchored = false;
            int minX = ax, maxX = ax, maxY = ay, minZ = az, maxZ = az;
            long until = System.nanoTime() + 45_000_000L;
            int steps = 0;
            while (!q.isEmpty()) {
                if ((++steps & 63) == 0 && System.nanoTime() > until) break;
                long k = q.poll();
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                if (DebrisSnapshotManager.pending(w, x, y, z)) continue;
                int bid = land.id(x, y, z);
                if (bid <= 0) continue;
                int bo = sort(bid);
                if (bo == LEAF || bo == NONE || bo == BUSH) continue;
                if (bo == LAND && y <= minY + 6) {
                    anchored = true;
                    break;
                }
                if (bo == WOOD && y <= minY + 3) {
                    anchored = true;
                    break;
                }
                if (!land.breaks(x, y, z, bid)) continue;
                skeleton.add(new int[] {x, y, z, bid});
                if (skeleton.size() >= 36000) break;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
                if (z < minZ) minZ = z;
                if (z > maxZ) maxZ = z;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = x + dx, ny = y + dy, nz = z + dz;
                            if (Math.abs(nx - ax) > 76
                                    || Math.abs(nz - az) > 76
                                    || ny > ay + 92
                                    || ny < minY) continue;
                            long nk = TitanShape.key(nx, ny, nz);
                            if (gone.contains(nk) || !seen.add(nk)) continue;
                            int nid = land.id(nx, ny, nz);
                            if (nid <= 0) continue;
                            int no = sort(nid);
                            if (no == WOOD || no == MADE || (no == LAND && ny > minY + 6))
                                q.add(nk);
                        }
            }
            visitedSeeds.addAll(seen);
            if (anchored || skeleton.size() < 12) continue;
            List<int[]> cells = new ArrayList<>(skeleton);
            Map<Long, Integer> leafDist = new LinkedHashMap<>();
            ArrayDeque<Long> lq = new ArrayDeque<>();
            for (int[] sc : skeleton) {
                gone.add(TitanShape.key(sc[0], sc[1], sc[2]));
                if (sort(sc[3]) != WOOD) continue;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = sc[0] + dx, ny = sc[1] + dy, nz = sc[2] + dz;
                            long nk = TitanShape.key(nx, ny, nz);
                            if (gone.contains(nk) || leafDist.containsKey(nk)) continue;
                            int nid = land.id(nx, ny, nz);
                            if (sort(nid) == LEAF && land.breaks(nx, ny, nz, nid)) {
                                leafDist.put(nk, 1);
                                lq.add(nk);
                                cells.add(new int[] {nx, ny, nz, nid});
                                gone.add(nk);
                                if (nx < minX) minX = nx;
                                if (nx > maxX) maxX = nx;
                                if (ny > maxY) maxY = ny;
                                if (nz < minZ) minZ = nz;
                                if (nz > maxZ) maxZ = nz;
                            }
                        }
            }
            while (!lq.isEmpty() && cells.size() < 75000) {
                long k = lq.poll();
                int d = leafDist.get(k);
                if (d >= 7) continue;
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = x + dx, ny = y + dy, nz = z + dz;
                            long nk = TitanShape.key(nx, ny, nz);
                            if (gone.contains(nk) || leafDist.containsKey(nk)) continue;
                            int nid = land.id(nx, ny, nz);
                            if (sort(nid) == LEAF && land.breaks(nx, ny, nz, nid)) {
                                leafDist.put(nk, d + 1);
                                lq.add(nk);
                                cells.add(new int[] {nx, ny, nz, nid});
                                gone.add(nk);
                                if (nx < minX) minX = nx;
                                if (nx > maxX) maxX = nx;
                                if (ny > maxY) maxY = ny;
                                if (nz < minZ) minZ = nz;
                                if (nz > maxZ) maxZ = nz;
                            }
                        }
            }
            if (cells.size() <= 4500 && maxX - minX < 114 && maxY - ay < 114 && maxZ - minZ < 114) {
                if (launchTopple(w, root, m, cells, ay, v, s)) toppled++;
                continue;
            }
            double mx = 0.5 * (minX + maxX), mz = 0.5 * (minZ + maxZ);
            @SuppressWarnings("unchecked")
            List<int[]>[] quads =
                    new List[] {
                        new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()
                    };
            for (int[] cell : cells) {
                int qi = (cell[0] >= mx ? 1 : 0) | (cell[2] >= mz ? 2 : 0);
                quads[qi].add(cell);
            }
            double[][] dirs = {{-0.7, -0.7}, {0.7, -0.7}, {-0.7, 0.7}, {0.7, 0.7}};
            List<int[]> leftover = new ArrayList<>();
            Store<EntityStore> es = w.getEntityStore().getStore();
            for (int qi = 0; qi < 4; qi++) {
                List<int[]> qc = quads[qi];
                if (qc.size() < 20) {
                    leftover.addAll(qc);
                    continue;
                }
                qc.sort((a, b) -> {
                    int wa = sort(a[3]) == WOOD || sort(a[3]) == MADE ? 0 : 1;
                    int wb = sort(b[3]) == WOOD || sort(b[3]) == MADE ? 0 : 1;
                    if (wa != wb) return wa - wb;
                    return Integer.compare(a[1], b[1]);
                });
                List<int[]> wedge = qc.size() <= 3000 ? qc : new ArrayList<>(qc.subList(0, 3000));
                if (qc.size() > 3000) leftover.addAll(qc.subList(3000, qc.size()));
                Map<Long, int[]> byKey = new LinkedHashMap<>(wedge.size() * 2);
                for (int[] wc : wedge) byKey.put(TitanShape.key(wc[0], wc[1], wc[2]), wc);
                Set<Long> vis = new HashSet<>(wedge.size() * 2);
                List<int[]> best = List.of();
                ArrayDeque<Long> bq = new ArrayDeque<>();
                for (Map.Entry<Long, int[]> e : byKey.entrySet()) {
                    if (!vis.add(e.getKey())) continue;
                    List<int[]> comp = new ArrayList<>();
                    bq.add(e.getKey());
                    while (!bq.isEmpty()) {
                        long k = bq.poll();
                        comp.add(byKey.get(k));
                        int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                        for (int j = 0; j < 27; j++) {
                            if (j == 13) continue;
                            long nk =
                                    TitanShape.key(x + j % 3 - 1, y + j / 3 % 3 - 1, z + j / 9 - 1);
                            if (byKey.containsKey(nk) && vis.add(nk)) bq.add(nk);
                        }
                    }
                    if (comp.size() > best.size()) best = comp;
                }
                Set<Long> bestKeys = new HashSet<>(best.size() * 2);
                for (int[] bc : best) bestKeys.add(TitanShape.key(bc[0], bc[1], bc[2]));
                for (int[] wc : wedge)
                    if (!bestKeys.contains(TitanShape.key(wc[0], wc[1], wc[2]))) leftover.add(wc);
                if (best.size() >= 20) {
                    int wMinY = Integer.MAX_VALUE;
                    for (int[] bc : best) wMinY = Math.min(wMinY, bc[1]);
                    if (launchTopple(
                            w, root, m, best, wMinY, new Vector3d(dirs[qi][0], 0, dirs[qi][1]), s))
                        toppled++;
                } else leftover.addAll(best);
            }
            int cleared = 0;
            for (int[] lc : leftover) {
                if (BlockReleaseQueue.set(
                        w, lc[0], lc[1], lc[2], lc[3], 0, 0, 0, BlockReleaseQueue.SILENT)) {
                    cleared++;
                    if (cleared % 180 == 0)
                        SleepingTitanManager.dust(
                                es,
                                sort(lc[3]) == LEAF ? "leaves" : "tear",
                                at(lc),
                                1.4 * Math.sqrt(s),
                                TitanEngine.blockName(lc[3]));
                }
            }
            m.leaves += cleared;
            int gY = minY;
            TitanEngine.later(w, 3, () -> sweepFloatingCanopy(w, skeleton, gY));
        }
    }

    private OverhangCollapseTracker() {}
}
