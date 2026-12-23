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
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.wake.BurrowController;
import com.kingtalon23.titans.wake.SleepingTitanManager;
import com.kingtalon23.titans.world.ForestGroveScanner;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.IntUnaryOperator;

public final class DebrisSnapshotManager {
    public static final int LOW = 0, ROCK = 1, WOOD = 2, LEAF = 3;

    public static final class Stand {
        final List<int[]> goes = new ArrayList<>();
        final Vector3d foot = new Vector3d();
        int tall, stump;
        boolean wood;
        boolean gone;
        double was = Double.NaN;
        final Vector3d at = new Vector3d(), v = new Vector3d();
    }

    public static List<Stand> stands(List<int[]> prop, int ground, IntUnaryOperator sort) {
        List<Stand> out = new ArrayList<>();
        int top = ground;
        for (int[] c : prop) if (sort.applyAsInt(c[3]) != LOW) top = Math.max(top, c[1] + 1);
        int stump = top - ground >= 9 ? 2 : 1;
        Map<Long, int[]> over = new HashMap<>(), leaves = new HashMap<>();
        for (int[] c : prop) {
            int s = sort.applyAsInt(c[3]);
            if (c[1] >= ground + stump) over.put(TitanShape.key(c[0], c[1], c[2]), c);
            else if (s == LEAF) leaves.put(TitanShape.key(c[0], c[1], c[2]), c);
        }
        while (!over.isEmpty()) {
            Stand t = new Stand();
            ArrayDeque<int[]> todo = new ArrayDeque<>();
            long first = over.keySet().iterator().next();
            todo.add(over.remove(first));
            int wood = 0, rock = 0, low = Integer.MAX_VALUE, n = 0;
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                t.goes.add(c);
                int s = sort.applyAsInt(c[3]);
                if (s == WOOD) wood++;
                else if (s == ROCK) rock++;
                if (s != LOW) t.tall = Math.max(t.tall, c[1] + 1 - ground);
                if (s == WOOD || s == ROCK) low = Math.min(low, c[1]);
                for (int i = 0; i < 27; i++) {
                    long k =
                            TitanShape.key(
                                    c[0] + i % 3 - 1, c[1] + i / 3 % 3 - 1, c[2] + i / 9 - 1);
                    int[] o = over.remove(k);
                    if (o == null) o = leaves.remove(k);
                    if (o != null) todo.add(o);
                }
            }
            if (wood + rock < 2) continue;
            for (int[] c : t.goes) {
                int s = sort.applyAsInt(c[3]);
                if (c[1] == low && (s == WOOD || s == ROCK)) {
                    t.foot.add(c[0] + 0.5, c[1], c[2] + 0.5);
                    n++;
                }
            }
            t.foot.div(n);
            t.wood = wood >= rock;
            t.stump = stump;
            t.goes.sort((a, b) -> b[1] - a[1]);
            out.add(t);
        }
        return out;
    }

    static int due(Stand t, double high, double fits, double lead) {
        double was = t.was;
        t.was = high;
        if (t.gone || t.tall - t.stump <= fits || Double.isNaN(high)) return 0;
        if (Double.isNaN(was)) return high < -1 ? 2 : 0;
        double sinks = Math.min(0, high - was);
        return high < -6 ? 2 : sinks < -1e-4 && high + sinks * lead < 1 ? 1 : 0;
    }

    static void push(
            RubbleBodySimulator.Body b,
            Quaterniond part,
            double side,
            Vector3d runs,
            double s,
            java.util.Random rng) {
        double q = Math.sqrt(s);
        Vector3d x = part.transform(new Vector3d(1, 0, 0)),
                z = part.transform(new Vector3d(0, 0, 1));
        x.y = z.y = 0;
        if (x.lengthSquared() < 1e-6) x.set(1, 0, 0);
        if (z.lengthSquared() < 1e-6) z.set(0, 0, 1);
        double to = Math.abs(side) > 0.8 ? Math.signum(side) : rng.nextBoolean() ? 1 : -1;
        Vector3d
                over =
                        x.normalize()
                                .mul(to)
                                .sub(z.normalize().mul(0.25 + 0.4 * rng.nextDouble()))
                                .normalize(),
                up = b.q.transform(new Vector3d(0, 1, 0));
        b.v.set(runs).mul(0.3);
        b.v.y = Math.max(0, b.v.y) + 2.5 * q;
        b.v.fma(4.5 * q, over);
        b.w.set(up.cross(over)).mul((1.1 + 0.5 * rng.nextDouble()) / q);
    }

    private static final Map<Integer, Integer> sorts =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static int sort(int id) {
        return id <= 0
                ? LOW
                : sorts.computeIfAbsent(
                        id,
                        i -> {
                            String n = TitanEngine.blockName(i);
                            if (!n.startsWith("Soil_") && n.contains("Leaves")) return LEAF;
                            if (!TitanEngine.isSolid(i)) return LOW;
                            return n.startsWith("Wood_")
                                    ? WOOD
                                    : n.startsWith("Plant_") || n.startsWith("Deco_") ? LOW : ROCK;
                        });
    }

    private static final class Dive {
        int broke, splinters, quiet, idle;
    }

    private static final Map<TitanPart, Dive> dives = new WeakHashMap<>();

    public static boolean any() {
        for (TitanPart p : TitanEngine.parts)
            if (p.parent == null
                    && p.walker != null
                    && (p.walker.canSubmerge() || dives.containsKey(p))) return true;
        return false;
    }

    public static void tick(World w) {
        for (TitanPart root : new ArrayList<>(TitanEngine.parts)) {
            if (root.parent != null
                    || root.walker == null
                    || root.grid == null
                    || root.state != TitanPart.State.HOVER
                    || root.dying != null) continue;
            TitanBody k = root.walker;
            if (!k.canSubmerge()) {
                Dive d = dives.get(root);
                if (d != null && ++d.idle > 30) {
                    dives.remove(root);
                    over(root, d);
                }
                continue;
            }
            Dive d = dives.computeIfAbsent(root, x -> new Dive());
            d.idle = 0;
            double fits = BurrowController.rule(k.shape.kind.id(), "fits", 3) * Math.sqrt(k.scale);
            boolean broke = false;
            for (TitanPart p : new ArrayList<>(TitanEngine.parts)) {
                if (p.stands.isEmpty()
                        || p.grid == null
                        || p.state != TitanPart.State.HOVER && p.state != TitanPart.State.ATTACHED
                        || TitanEngine.root(p) != root) continue;
                double soil = k.soil(p.pos);
                for (Stand t : p.stands) {
                    if (t.gone) continue;
                    Vector3d at = place(p, t.foot);
                    if (!Double.isNaN(t.was)) t.v.set(at).sub(t.at).mul(30);
                    t.at.set(at);
                    int due = due(t, at.y - soil, fits, 5);
                    if (due == 0 || due == 1 && broke) continue;
                    t.gone = true;
                    if (due == 2) {
                        take(p, t);
                        d.quiet++;
                    } else {
                        broke = true;
                        breaks(w, root, p, t, d);
                    }
                }
            }
        }
    }

    private static void over(TitanPart root, Dive d) {
        TitanEngine.log(
                String.format(
                        "BURROW %s: all of it is out of the ground again, or lies still: %d trees"
                                + " and rocks snapped off its back%s%s",
                        root.name,
                        d.broke,
                        d.splinters > 0 ? ", " + d.splinters + " of them into splinters" : "",
                        d.quiet > 0
                                ? "; "
                                        + d.quiet
                                        + " more were under the ground from the start and are gone"
                                : ""));
    }

    private static Vector3d place(TitanPart p, Vector3d own) {
        return p.rot.transform(new Vector3d(own).sub(p.pivot)).add(p.pos);
    }

    private static List<int[]> left(TitanPart p, Stand t) {
        List<int[]> l = new ArrayList<>();
        for (int[] c : t.goes)
            if (p.sectionAt(c[0], c[1], c[2]) != null && p.blockAt(c[0], c[1], c[2]) == c[3])
                l.add(c);
        return l;
    }

    static boolean splinter(TitanPart p, TitanPart.Cell c) {
        Ref<ChunkStore> sec = p.sectionAt(c.x(), c.y(), c.z());
        if (sec == null || p.blockAt(c.x(), c.y(), c.z()) != c.id()) return false;
        if (!BlockOperations.setBlock(
                p.grid,
                sec,
                c.x(),
                c.y(),
                c.z(),
                0,
                BlockType.EMPTY,
                0,
                0,
                BlockReleaseQueue.SILENT)) return false;
        p.marked = true;
        return true;
    }

    private static void take(TitanPart p, Stand t) {
        for (int[] c : left(p, t)) {
            Ref<ChunkStore> sec = p.sectionAt(c[0], c[1], c[2]);
            if (sec != null && p.blockAt(c[0], c[1], c[2]) != 0)
                BlockOperations.setBlock(
                        p.grid,
                        sec,
                        c[0],
                        c[1],
                        c[2],
                        0,
                        BlockType.EMPTY,
                        0,
                        0,
                        BlockReleaseQueue.SILENT);
        }
        p.marked = true;
    }

    private static int falls;

    private static void breaks(World w, TitanPart root, TitanPart p, Stand t, Dive d) {
        List<int[]> l = left(p, t);
        int hard = 0;
        for (int[] c : l) {
            int s = sort(c[3]);
            if (s == WOOD || s == ROCK) hard++;
        }
        if (hard < 2) {
            t.gone = true;
            take(p, t);
            return;
        }
        d.broke++;
        TitanBody k = root.walker;
        Store<EntityStore> es = w.getEntityStore().getStore();
        int live = 0;
        for (DebrisPhysicsManager f : DebrisPhysicsManager.all) if (f.felled()) live++;
        if (live >= BurrowController.rule("all", "falling", 8)) {
            d.splinters++;
            shows(es, p, t, l, k.scale, 3);
            take(p, t);
            return;
        }
        int ax = Integer.MAX_VALUE, ay = ax, az = ax;
        for (int[] c : l) {
            ax = Math.min(ax, c[0]);
            ay = Math.min(ay, c[1]);
            az = Math.min(az, c[2]);
        }
        List<TitanPart.Cell> map = new ArrayList<>();
        for (int[] c : l)
            map.add(new TitanPart.Cell(c[0] - ax, c[1] - ay, c[2] - az, c[3], c[4], c[5]));
        Vector3d from = new Vector3d(ax, ay, az), pivot = new Vector3d(t.foot).sub(from);
        double side = t.foot.x - p.pivot.x;
        boolean brief = TitanEngine.brief;
        TitanEngine.brief = false;
        TitanPart[] self = {null};
        self[0] =
                TitanEngine.createPart(
                        w,
                        es,
                        "snapped"
                                + (++falls)
                                + "_"
                                + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.'))),
                        map,
                        null,
                        null,
                        pivot,
                        List.of(),
                        "elite",
                        place(p, t.foot),
                        new Quaterniond(p.rot),
                        null,
                        null,
                        m -> {},
                        q -> {
                            boolean there = p.grid != null && TitanEngine.parts.contains(p);
                            if (there) {
                                shows(es, p, t, l, k.scale, 1);
                                q.pos.set(place(p, t.foot));
                                q.rot.set(p.rot);
                                take(p, t);
                            }
                            DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, q, root);
                            RubbleBodySimulator.Body b = f.body(q);
                            if (b != null) push(b, q.rot, side, t.v, k.scale, TitanEngine.rng);
                        });
        TitanEngine.brief = brief;
        if (self[0] == null) {
            shows(es, p, t, l, k.scale, 3);
            take(p, t);
        }
    }

    private static List<int[]> largestContiguous(List<int[]> in, List<int[]> orphans) {
        if (in.size() <= 1) return in;
        Map<Long, int[]> byKey = new java.util.LinkedHashMap<>(in.size() * 2);
        for (int[] c : in) byKey.put(TitanShape.key(c[0], c[1], c[2]), c);
        java.util.Set<Long> vis = new java.util.HashSet<>(in.size() * 2);
        List<int[]> best = List.of();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (Map.Entry<Long, int[]> e : byKey.entrySet()) {
            if (!vis.add(e.getKey())) continue;
            List<int[]> comp = new ArrayList<>();
            q.add(e.getKey());
            while (!q.isEmpty()) {
                long k = q.poll();
                comp.add(byKey.get(k));
                int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k);
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 0
                                    || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 2) continue;
                            long nk = TitanShape.key(x + dx, y + dy, z + dz);
                            if (byKey.containsKey(nk) && vis.add(nk)) q.add(nk);
                        }
            }
            if (comp.size() > best.size()) best = comp;
        }
        if (best.size() < in.size()) {
            java.util.Set<Long> keep = new java.util.HashSet<>(best.size() * 2);
            for (int[] c : best) keep.add(TitanShape.key(c[0], c[1], c[2]));
            for (int[] c : in) if (!keep.contains(TitanShape.key(c[0], c[1], c[2]))) orphans.add(c);
        }
        return best;
    }

    public static void fells(
            World w, ForestGroveScanner.Tree t, Vector3d away, double s, TitanPart root) {
        if (root != null
                && root.walker != null
                && root.walker.shape != null
                && root.walker.shape.kind == TitanSpecies.SLOTH) {
            BurrowController.fallen(w, t);
            return;
        }
        Store<EntityStore> es = w.getEntityStore().getStore();
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        List<int[]> present = new ArrayList<>(t.goes.size());
        for (int[] c : t.goes)
            if (eye.at(c[0], c[1], c[2])
                    && eye.blocks.get(c[0], c[1], c[2]) == c[3]
                    && !eye.extra(c[0], c[1], c[2])) present.add(c);
        List<int[]> orphans = new ArrayList<>();
        List<int[]> main = largestContiguous(present, orphans);
        int ax = Integer.MAX_VALUE,
                ay = ax,
                az = ax,
                bx = Integer.MIN_VALUE,
                by = bx,
                bz = bx,
                live = 0;
        for (int[] c : main) {
            ax = Math.min(ax, c[0]);
            ay = Math.min(ay, c[1]);
            az = Math.min(az, c[2]);
            bx = Math.max(bx, c[0]);
            by = Math.max(by, c[1]);
            bz = Math.max(bz, c[2]);
        }
        List<TitanPart.Cell> map = new ArrayList<>(main.size());
        for (int[] c : main)
            map.add(
                    new TitanPart.Cell(
                            c[0] - ax,
                            c[1] - ay,
                            c[2] - az,
                            c[3],
                            eye.blocks.getRotationIndex(c[0], c[1], c[2]),
                            eye.blocks.getFiller(c[0], c[1], c[2])));
        Vector3d foot = new Vector3d(t.x, t.cut, t.z), from = new Vector3d(ax, ay, az);
        for (DebrisPhysicsManager f : DebrisPhysicsManager.all) if (f.felled()) live++;
        Runnable gone =
                () -> {
                    for (int[] c : t.goes)
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    BurrowController.fallen(w, t);
                    OverhangCollapseTracker.decayLeaves(w, t.goes);
                    OverhangCollapseTracker.checkHanging(w, root, s, t.goes);
                };
        if (live >= BurrowController.rule("all", "falling", 28) + 8
                || map.isEmpty()
                || bx - ax >= 118
                || by - ay >= 118
                || bz - az >= 118) {
            crack(es, t, foot, 3);
            gone.run();
            return;
        }
        boolean brief = TitanEngine.brief;
        TitanEngine.brief = false;
        TitanPart made =
                TitanEngine.createPart(
                        w,
                        es,
                        "felled"
                                + (++falls)
                                + "_"
                                + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.'))),
                        map,
                        null,
                        null,
                        new Vector3d(foot).sub(from),
                        List.of(),
                        "elite",
                        foot,
                        new Quaterniond(),
                        null,
                        null,
                        m -> {},
                        q -> {
                            crack(es, t, foot, 1);
                            q.pos.set(foot);
                            q.rot.identity();
                            gone.run();
                            DebrisPhysicsManager tree =
                                    DebrisPhysicsManager.felled(
                                            w,
                                            q,
                                            null,
                                            root.walker != null
                                                    ? root.walker.surface()
                                                    : Double.NaN);
                            tree.treeRoot = root;
                            RubbleBodySimulator.Body b = tree.body(q);
                            if (b != null) topple(b, foot, away, t.tall, s, TitanEngine.rng);
                        });
        TitanEngine.brief = brief;
        if (made == null) {
            crack(es, t, foot, 3);
            gone.run();
        }
    }

    static void topple(
            RubbleBodySimulator.Body b,
            Vector3d foot,
            Vector3d away,
            int tall,
            double s,
            java.util.Random rng) {
        b.w.set(new Vector3d(0, 1, 0).cross(away))
                .mul(
                        KinematicRig.clamp(8.2 / Math.sqrt(Math.max(4, tall)), 1.65, 3.15)
                                * (0.92 + 0.25 * rng.nextDouble()));
        b.v.set(b.w).cross(new Vector3d(b.x).sub(foot)).fma(3.8 * Math.sqrt(s), away);
        b.v.y = Math.min(Math.max(b.v.y, -2.6), 0.6);
    }

    public static int live() {
        int n = 0;
        for (DebrisPhysicsManager f : DebrisPhysicsManager.all) if (f.felled()) n++;
        return n;
    }

    private static final Map<World, java.util.Set<Long>> pending = new WeakHashMap<>();

    static boolean pending(World w, int x, int y, int z) {
        java.util.Set<Long> p = pending.get(w);
        return p != null && p.contains(TitanShape.key(x, y, z));
    }

    private static java.util.Set<Long> reserve(World w, List<int[]> cells) {
        java.util.Set<Long> p = pending.computeIfAbsent(w, q -> new java.util.HashSet<>());
        java.util.Set<Long> own = new java.util.HashSet<>(cells.size() * 2);
        for (int[] c : cells) {
            long k = TitanShape.key(c[0], c[1], c[2]);
            if (p.add(k)) own.add(k);
        }
        return own;
    }

    private static void unreserve(World w, java.util.Set<Long> own) {
        java.util.Set<Long> p = pending.get(w);
        if (p != null) p.removeAll(own);
    }

    private static long windowStart;
    private static int emitted;

    static boolean canEmit(int live, int pendingRemoval, int thisSecond) {
        return live + pendingRemoval < 8 && thisSecond < 4;
    }

    private static boolean admitDebris() {
        return admitDebris(1);
    }

    static boolean admitDebris(int count) {
        long now = System.nanoTime();
        if (now - windowStart >= 1_000_000_000L) {
            windowStart = now;
            emitted = 0;
        }
        int live = 0;
        for (TitanPart p : TitanEngine.parts)
            if (p.name.startsWith("broken")
                    && (p.entity != null
                            || p.gridRef != null
                            || p.state == TitanPart.State.SPAWNING)) live++;
        if (!canEmit(live + count - 1, TitanEngine.removalCount(), emitted + count - 1))
            return false;
        emitted += count;
        return true;
    }

    private record LaterDebris(
            TitanPart root,
            List<int[]> cells,
            Vector3d mid,
            Vector3d speed,
            Vector3d spin,
            double scale) {}

    private static final Map<World, ArrayDeque<LaterDebris>> waiting = new WeakHashMap<>();
    private static final Map<World, java.util.Set<Long>> queuedCells = new WeakHashMap<>();

    private static void queueDebris(
            World w,
            TitanPart root,
            List<int[]> cells,
            Vector3d mid,
            Vector3d v,
            Vector3d spin,
            double s) {
        var keys = queuedCells.computeIfAbsent(w, unused -> new java.util.HashSet<>());
        var unique = new ArrayList<int[]>();
        for (int[] c : cells)
            if (keys.size() < 32768 && keys.add(TitanShape.key(c[0], c[1], c[2]))) unique.add(c);
        if (!unique.isEmpty())
            waiting.computeIfAbsent(w, unused -> new ArrayDeque<>())
                    .add(
                            new LaterDebris(
                                    root,
                                    unique,
                                    new Vector3d(mid),
                                    new Vector3d(v),
                                    new Vector3d(spin),
                                    s));
    }

    static void drain(World w) {
        var queue = waiting.get(w);
        if (queue == null || queue.isEmpty() || TitanEngine.ticks % 4 != 0) return;
        var job = queue.remove();
        var keys = queuedCells.get(w);
        for (var c : job.cells) keys.remove(TitanShape.key(c[0], c[1], c[2]));
        if (TitanEngine.parts.contains(job.root))
            knocks(w, job.root, job.cells, job.mid, job.speed, job.spin, job.scale);
        if (queue.isEmpty()) {
            waiting.remove(w);
            queuedCells.remove(w);
        }
    }

    public static void knocks(
            World w,
            TitanPart root,
            List<int[]> cells,
            Vector3d mid,
            Vector3d v,
            Vector3d spin,
            double s) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        java.util.Set<Long> own = reserve(w, cells);
        if (own.isEmpty()) return;
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        List<int[]> present = new ArrayList<>(own.size());
        for (int[] c : cells) {
            if (!own.contains(TitanShape.key(c[0], c[1], c[2]))) continue;
            if (eye.at(c[0], c[1], c[2]) && eye.blocks.get(c[0], c[1], c[2]) == c[3])
                present.add(c);
        }
        List<int[]> orphans = new ArrayList<>();
        List<int[]> kept = largestContiguous(present, orphans);
        int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
        for (int[] c : kept) {
            ax = Math.min(ax, c[0]);
            ay = Math.min(ay, c[1]);
            az = Math.min(az, c[2]);
            bx = Math.max(bx, c[0]);
            by = Math.max(by, c[1]);
            bz = Math.max(bz, c[2]);
        }
        if (kept.isEmpty() || bx - ax >= 120 || by - ay >= 120 || bz - az >= 120) {
            unreserve(w, own);
            return;
        }
        List<TitanPart.Cell> map = new ArrayList<>(kept.size());
        for (int[] c : kept)
            map.add(
                    new TitanPart.Cell(
                            c[0] - ax,
                            c[1] - ay,
                            c[2] - az,
                            c[3],
                            eye.blocks.getRotationIndex(c[0], c[1], c[2]),
                            0));
        Runnable gone =
                () -> {
                    int n = 0;
                    for (int[] c : kept)
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                c[3],
                                0,
                                0,
                                0,
                                n++ % 40 == 0 ? 0 : BlockReleaseQueue.SILENT);
                    unreserve(w, own);
                    DebrisSettlementHandler.wakeSupported(w, kept);
                    if (!orphans.isEmpty()) queueDebris(w, root, orphans, mid, v, spin, s);
                    OverhangCollapseTracker.decayLeaves(w, present);
                    OverhangCollapseTracker.checkHanging(w, root, s, present);
                };
        if (!admitDebris()) {
            unreserve(w, own);
            queueDebris(w, root, present, mid, v, spin, s);
            return;
        }
        double surf = root.walker != null ? root.walker.surface() : Double.NaN;
        boolean brief = TitanEngine.brief;
        TitanEngine.brief = false;
        TitanPart made =
                TitanEngine.createPart(
                        w,
                        es,
                        "broken"
                                + (++falls)
                                + "_"
                                + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.'))),
                        map,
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
                            gone.run();
                            DebrisPhysicsManager f = DebrisPhysicsManager.felled(w, q, null, surf);
                            if (v.y > 4 && f.r != null) f.r.spray = true;
                            RubbleBodySimulator.Body b = f.body(q);
                            if (b != null) {
                                b.v.set(v);
                                b.w.set(spin);
                            }
                        });
        TitanEngine.brief = brief;
        if (made == null) unreserve(w, own);
    }

    static void topples(
            World w,
            TitanPart root,
            List<int[]> cells,
            Vector3d foot,
            Vector3d away,
            int tall,
            double s) {
        Store<EntityStore> es = w.getEntityStore().getStore();
        java.util.Set<Long> own = reserve(w, cells);
        if (own.isEmpty()) return;
        List<int[]> present = new ArrayList<>(own.size());
        SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
        for (int[] c : cells) {
            if (!own.contains(TitanShape.key(c[0], c[1], c[2]))) continue;
            if (!eye.at(c[0], c[1], c[2])
                    || eye.blocks.get(c[0], c[1], c[2]) != c[3]
                    || eye.extra(c[0], c[1], c[2])
                    || eye.blocks.getFiller(c[0], c[1], c[2]) != 0) continue;
            present.add(c);
        }
        List<int[]> orphans = new ArrayList<>();
        List<int[]> kept = largestContiguous(present, orphans);
        int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
        for (int[] c : kept) {
            ax = Math.min(ax, c[0]);
            ay = Math.min(ay, c[1]);
            az = Math.min(az, c[2]);
            bx = Math.max(bx, c[0]);
            by = Math.max(by, c[1]);
            bz = Math.max(bz, c[2]);
        }
        if (kept.size() < 6 || bx - ax >= 120 || by - ay >= 120 || bz - az >= 120) {
            unreserve(w, own);
            return;
        }
        List<TitanPart.Cell> map = new ArrayList<>(kept.size());
        for (int[] c : kept)
            map.add(
                    new TitanPart.Cell(
                            c[0] - ax,
                            c[1] - ay,
                            c[2] - az,
                            c[3],
                            eye.blocks.getRotationIndex(c[0], c[1], c[2]),
                            0));
        Runnable gone =
                () -> {
                    int n = 0;
                    for (int[] c : kept)
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                c[3],
                                0,
                                0,
                                0,
                                n++ % 40 == 0 ? 0 : BlockReleaseQueue.SILENT);
                    for (int[] c : orphans)
                        BlockReleaseQueue.set(
                                w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
                    unreserve(w, own);
                    OverhangCollapseTracker.decayLeaves(w, present);
                    OverhangCollapseTracker.checkHanging(w, root, s, present);
                };
        double surf = root.walker != null ? root.walker.surface() : Double.NaN;
        boolean brief = TitanEngine.brief;
        TitanEngine.brief = false;
        TitanPart made =
                TitanEngine.createPart(
                        w,
                        es,
                        "broken"
                                + (++falls)
                                + "_"
                                + root.name.substring(0, Math.max(0, root.name.lastIndexOf('.'))),
                        map,
                        null,
                        null,
                        new Vector3d(foot).sub(ax, ay, az),
                        List.of(),
                        "elite",
                        foot,
                        new Quaterniond(),
                        null,
                        null,
                        r -> {},
                        q -> {
                            q.pos.set(foot);
                            q.rot.identity();
                            gone.run();
                            SleepingTitanManager.hear(es, "tear", foot, 0.9);
                            String of = TitanEngine.blockName(kept.get(0)[3]);
                            for (int i = 0; i < 6; i++) {
                                int[] c = kept.get(TitanEngine.rng.nextInt(kept.size()));
                                SleepingTitanManager.dust(
                                        es,
                                        i % 2 == 0 ? "tear" : "settle",
                                        new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                                        Math.sqrt(s),
                                        of);
                            }
                            RubbleBodySimulator.Body b =
                                    DebrisPhysicsManager.felled(w, q, null, surf).body(q);
                            if (b != null) topple(b, foot, away, tall, s, TitanEngine.rng);
                        });
        TitanEngine.brief = brief;
        if (made == null) unreserve(w, own);
    }

    private static void crack(
            Store<EntityStore> es, ForestGroveScanner.Tree t, Vector3d foot, int much) {
        SleepingTitanManager.hear(es, "snap", foot, t.tall > 10 ? 0.75 : 0.95);
        String of = null, leaf = null;
        for (int[] c : t.goes)
            if (sort(c[3]) == LEAF) leaf = TitanEngine.blockName(c[3]);
            else of = TitanEngine.blockName(c[3]);
        for (int i = 0; i < 2 * much; i++)
            SleepingTitanManager.dust(
                    es,
                    "splinters",
                    new Vector3d(foot).add(0, i * 1.5, 0),
                    0.8 + 0.04 * t.tall,
                    of);
        if (leaf != null)
            for (int i = 0; i < 4 * much; i++) {
                int[] c = t.goes.get(TitanEngine.rng.nextInt(t.goes.size()));
                if (sort(c[3]) == LEAF)
                    SleepingTitanManager.dust(
                            es,
                            "leaves",
                            new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                            1,
                            leaf);
            }
    }

    private static void shows(
            Store<EntityStore> es, TitanPart p, Stand t, List<int[]> l, double s, int much) {
        Vector3d at = place(p, t.foot);
        SleepingTitanManager.hear(es, t.wood ? "snap" : "tear", at, t.tall > 10 ? 0.75 : 0.95);
        String of = null, leaf = null;
        for (int[] c : l) {
            int k = sort(c[3]);
            if (k == LEAF) leaf = TitanEngine.blockName(c[3]);
            else if (k != LOW) of = TitanEngine.blockName(c[3]);
        }
        for (int i = 0; i < 2 * much; i++)
            SleepingTitanManager.dust(
                    es,
                    t.wood ? "splinters" : "tear",
                    i == 0 ? at : place(p, new Vector3d(any(l))),
                    0.8 + 0.04 * t.tall,
                    of);
        if (leaf != null)
            for (int i = 0; i < 3 * much; i++) {
                int[] c = l.get(TitanEngine.rng.nextInt(l.size()));
                if (sort(c[3]) == LEAF)
                    SleepingTitanManager.dust(
                            es,
                            "leaves",
                            place(p, new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5)),
                            1,
                            leaf);
            }
    }

    private static Vector3d any(List<int[]> l) {
        int[] c = l.get(TitanEngine.rng.nextInt(l.size()));
        return new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
    }

    private DebrisSnapshotManager() {}
}
