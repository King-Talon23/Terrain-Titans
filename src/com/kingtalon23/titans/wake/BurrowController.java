package com.kingtalon23.titans.wake;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.combat.MoveLibrary;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanPart;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.CameraQuakeEffects;
import com.kingtalon23.titans.physics.DebrisSettlementHandler;
import com.kingtalon23.titans.physics.DebrisSnapshotManager;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.physics.OverhangCollapseTracker;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.ForestGroveScanner;
import com.kingtalon23.titans.world.PlayerClaimTracker;
import com.kingtalon23.titans.world.SkyAtmosphereAdapter;

import org.joml.Vector3d;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;

public final class BurrowController {
    public interface Digs {
        void passes(Vector3d top, double yaw);

        void stirs(Vector3d spot, double near);

        default void hums(Vector3d spot) {}

        void opens(Vector3d spot, double yaw, boolean out);

        void clears(Vector3d at, double radius, double high);

        void lifts(Vector3d foot, double yaw, double wide, double much);

        default void bores(
                Vector3d belly,
                Vector3d way,
                double sill,
                double grows,
                double length,
                double land) {}

        default void starts() {}

        default void fills(
                Vector3d belly,
                Vector3d way,
                double sill,
                double grows,
                double length,
                double land) {}

        default void mouth(Vector3d spot, double yaw) {}

        default double[] old(Vector3d belly, double heading, double to) {
            return null;
        }

        default double behind() {
            return 0;
        }
    }

    public static final Digs NONE =
            new Digs() {
                @Override
                public void passes(Vector3d top, double yaw) {}

                @Override
                public void stirs(Vector3d spot, double near) {}

                @Override
                public void opens(Vector3d spot, double yaw, boolean out) {}

                @Override
                public void clears(Vector3d at, double radius, double high) {}

                @Override
                public void lifts(Vector3d foot, double yaw, double wide, double much) {}
            };

    private static final Map<String, Map<String, Double>> rules = new HashMap<>();

    public static void load() {
        rules.clear();
        try (InputStreamReader in =
                new InputStreamReader(
                        BurrowController.class.getResourceAsStream("/titans/burrow.json"),
                        StandardCharsets.UTF_8)) {
            for (var k : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                if (!(k.getValue() instanceof JsonObject o)) continue;
                Map<String, Double> m = new HashMap<>();
                for (var e : o.entrySet())
                    if (!e.getKey().startsWith("_") && MoveLibrary.scalar(e.getValue()))
                        m.put(e.getKey(), MoveLibrary.num(e.getValue()));
                rules.put(k.getKey(), m);
            }
        } catch (Exception e) {
            TitanEngine.log("burrow.json could not be read: " + e);
        }
    }

    public static double rule(String kind, String k, double d) {
        return rules.getOrDefault(kind, Map.of()).getOrDefault(k, d);
    }

    private static final int[][] N8 = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static int top(FootstepCrushHandler.Land w, int x, int z, int near, int up, int down) {
        for (int y = near + up; y >= near - down; y--) {
            int id = w.id(x, y, z);
            if (id == Integer.MIN_VALUE) return id;
            if (w.solid(id)) return y;
        }
        return Integer.MIN_VALUE;
    }

    static FootstepCrushHandler.Print plan(
            String kind,
            Vector3d at,
            double yaw,
            double s,
            FootstepCrushHandler.Land w,
            FootstepCrushHandler.Trodden old,
            IntPredicate made,
            long seed) {
        return plan(kind, at, yaw, s, w, old, made, seed, null);
    }

    static FootstepCrushHandler.Print plan(
            String kind,
            Vector3d at,
            double yaw,
            double s,
            FootstepCrushHandler.Land w,
            FootstepCrushHandler.Trodden old,
            IntPredicate made,
            long seed,
            @javax.annotation.Nullable TunnelNetwork.Own own) {
        FootstepCrushHandler.Print p = new FootstepCrushHandler.Print();
        double half = rule(kind, "half", 9) * s,
                length = rule(kind, "length", 13) * s,
                deep =
                        Math.min(
                                rule(kind, "deep", 3.6) * Math.pow(s, 0.7),
                                rule(kind, "deepest", 6)),
                rim = rule(kind, "rim", 0.55),
                heap = rule(kind, "heap", 2.2) * Math.sqrt(s);
        int leave = (int) rule(kind, "leave", 4),
                R = (int) Math.ceil(Math.max(half, length) * (1.25 + rim)),
                cx = (int) Math.floor(at.x),
                cz = (int) Math.floor(at.z),
                cy = (int) Math.floor(at.y),
                up = (int) Math.ceil(4 + 5 * s),
                over = (int) Math.ceil(12 * s);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        TitanShape.Noise noise = new TitanShape.Noise(TitanShape.Noise.mix(seed));
        Map<Long, double[]> out = new HashMap<>();
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double dx = x + 0.5 - at.x,
                        dz = z + 0.5 - at.z,
                        e =
                                Math.hypot(
                                        (dx * sin + dz * cos) / length,
                                        (dx * cos - dz * sin) / half);
                e *= 1 + 0.22 * noise.fbm(x * 0.22 / Math.sqrt(s), 4.4, z * 0.22 / Math.sqrt(s), 2);
                if (e > 1 + rim + 0.5) continue;
                int t = top(w, x, z, cy, up, up);
                if (t == Integer.MIN_VALUE) {
                    if (e < 1) {
                        p.why = "no even ground";
                        if (w.id(x, cy, z) == Integer.MIN_VALUE) {
                            p.why = "not loaded";
                            return p;
                        }
                    }
                    continue;
                }
                if (e < 1 + rim && made.test(w.id(x, t, z))) {
                    p.why = "somebody has built there";
                    p.under.clear();
                    p.touched.clear();
                    return p;
                }
                out.put(TitanShape.key(x, 0, z), new double[] {e, t});
            }
        Map<int[], Double> when = new IdentityHashMap<>();
        List<int[]> earth = new ArrayList<>();
        for (Map.Entry<Long, double[]> c : out.entrySet()) {
            double e = c.getValue()[0];
            int x = TitanShape.kx(c.getKey()),
                    z = TitanShape.kz(c.getKey()),
                    t = (int) c.getValue()[1];
            if (e >= 1) continue;
            int
                    d =
                            (int)
                                    Math.round(
                                            deep * Math.pow(1 - e * e, 0.75)
                                                    + 0.8 * noise.fbm(x * 0.4, 8.8, z * 0.4, 2)),
                    low = t + 1 - d;
            Integer was = old.floor.get(c.getKey());
            if (was != null) low = Math.max(low, was);
            for (int y = t - d - leave + 1; y < t + 1 - d; y++)
                if (!w.solid(w.id(x, y, z)) && (own == null || !own.air(x, y, z))) {
                    low = Math.max(low, Math.min(t + 1, y + 1 + leave));
                }
            for (int y = t; y >= low; y--)
                if (!w.breaks(x, y, z, w.id(x, y, z))) {
                    low = y + 1;
                    break;
                }
            for (int y = t + over; y >= low; y--) {
                int id = w.id(x, y, z);
                if (id == 0 || id == Integer.MIN_VALUE || !w.breaks(x, y, z, id)) continue;
                if (low > t && y > t + 1) continue;
                int[] b = {x, y, z, id};
                if (w.tree(id)) {
                    p.touched.add(b);
                    continue;
                }
                p.under.add(b);
                when.put(b, e + 0.25 * noise.u(x, y, z) - 0.03 * (y - t));
                if (w.loose(id)) earth.add(b);
            }
            if (low <= t) {
                p.floor.put(c.getKey(), low);
                p.sinks = Math.max(p.sinks, t + 1 - low);
            }
        }
        p.under.sort(
                (a, b) -> Double.compare(when.getOrDefault(a, 1.5), when.getOrDefault(b, 1.5)));
        int much = (int) (rule(kind, "thrown", 0.5) * earth.size());
        for (Map.Entry<Long, double[]> c : out.entrySet()) {
            double e = c.getValue()[0];
            int x = TitanShape.kx(c.getKey()),
                    z = TitanShape.kz(c.getKey()),
                    t = (int) c.getValue()[1];
            if (e < 0.93 || p.floor.containsKey(c.getKey()) && e < 1) continue;
            double u = noise.u(x, 3, z),
                    wild =
                            KinematicRig.clamp(
                                    0.5 + 1.2 * noise.fbm(x * 0.3, 6.1, z * 0.3, 2), 0, 1),
                    a = (e - 1) / rim;
            int high =
                    p.pushed.size() >= much || old.rim.contains(c.getKey()) || a < 0
                            ? 0
                            : a < 1
                                    ? (int)
                                            Math.round(
                                                    heap
                                                                    * Math.sin(
                                                                            Math.PI
                                                                                    * Math.min(
                                                                                            1,
                                                                                            0.28
                                                                                                    + 0.72
                                                                                                            * a))
                                                                    * (0.35 + 0.95 * wild)
                                                            + 0.5 * (u - 0.5))
                                    : u > 0.955 ? 1 : 0;
            int plant = w.id(x, t + 1, z);
            boolean free =
                    plant == 0
                            || plant > 0
                                    && !w.solid(plant)
                                    && !w.tree(plant)
                                    && w.breaks(x, t + 1, z, plant);
            if (high > 0 && free && w.breaks(x, t, z, w.id(x, t, z))) {
                if (plant != 0) p.rim.add(new int[] {x, t + 1, z, plant});
                for (int i = 1; i <= high && w.id(x, t + i, z) == (i == 1 ? plant : 0); i++)
                    p.pushed.add(
                            new int[] {
                                x,
                                t + i,
                                z,
                                earth.get((int) (noise.u(x, 20 + i, z) * 0.999 * earth.size()))[3]
                            });
            } else if (a > 0 && a < 1.4 && u < 0.6)
                p.cracked.add(
                        new int[] {
                            x, t, z, (int) KinematicRig.clamp(15 + 45 * a + 25 * u, 10, 90)
                        });
        }
        return p;
    }

    public interface Put {
        boolean at(int x, int y, int z, int id);
    }

    private static final int OVER = 5;

    static FootstepCrushHandler.Print clears(
            Vector3d at,
            double radius,
            double high,
            FootstepCrushHandler.Land w,
            IntPredicate bush,
            Put put) {
        FootstepCrushHandler.Print p = new FootstepCrushHandler.Print();
        int R = (int) Math.ceil(radius),
                cx = (int) Math.floor(at.x),
                cz = (int) Math.floor(at.z),
                low = (int) Math.floor(at.y) - 1,
                top = (int) Math.ceil(at.y + high);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double d = Math.hypot(x + 0.5 - at.x, z + 0.5 - at.z) / radius;
                if (d > 1) continue;
                int up = (int) Math.ceil(low + (top - low) * Math.sqrt(1 - 0.7 * d * d));
                for (int y = up; y >= low; y--) {
                    int id = w.id(x, y, z);
                    if (id <= 0) continue;
                    if (y > low && put.at(x, y, z, id)) {
                        if (!w.breaks(x, y, z, id)) continue;
                        p.under.add(new int[] {x, y, z, id});
                        if (y == up)
                            for (int u = y + 1; u <= y + OVER; u++) {
                                int q = w.id(x, u, z);
                                if (q <= 0 || !put.at(x, u, z, q) || !w.breaks(x, u, z, q)) break;
                                p.under.add(new int[] {x, u, z, q});
                            }
                        continue;
                    }
                    boolean tree = w.tree(id);
                    if (!tree && (w.solid(id) || !bush.test(id)) || !w.breaks(x, y, z, id))
                        continue;
                    (tree ? p.touched : p.under).add(new int[] {x, y, z, id});
                }
            }
        p.touched.sort((a, b) ->
                Double.compare(
                        Math.hypot(a[0] - at.x, a[2] - at.z),
                        Math.hypot(b[0] - at.x, b[2] - at.z)));
        p.under.sort((a, b) ->
                Double.compare(
                        Math.hypot(a[0] - at.x, a[2] - at.z),
                        Math.hypot(b[0] - at.x, b[2] - at.z)));
        return p;
    }

    private static final Map<Integer, Boolean>
            built = new java.util.concurrent.ConcurrentHashMap<>(),
            bushes = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Pattern BUSH =
            Pattern.compile("^Plant_(Bush|Sapling|Cactus|Fern|Seed|Bramble|Hay|Reed|Leaves).*");

    public static boolean made(int id) {
        return id > 0
                && built.computeIfAbsent(
                        id, i -> SkyAtmosphereAdapter.made(TitanEngine.blockName(i)));
    }

    private static final Map<Integer, Boolean> leaves =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean leaf(int id) {
        return id > 0
                && leaves.computeIfAbsent(
                        id,
                        i -> {
                            String n = TitanEngine.blockName(i);
                            return !n.startsWith("Soil_") && n.contains("Leaves");
                        });
    }

    private static final Map<World, Set<Long>> falling = new java.util.WeakHashMap<>();

    public static void fallen(World w, ForestGroveScanner.Tree t) {
        Set<Long> all = falling.get(w);
        if (all != null) for (int[] c : t.goes) all.remove(TitanShape.key(c[0], c[1], c[2]));
    }

    public static boolean bush(String name) {
        return BUSH.matcher(name).matches();
    }

    static boolean bush(int id) {
        return id > 0
                && bushes.computeIfAbsent(
                        id, i -> BUSH.matcher(TitanEngine.blockName(i)).matches());
    }

    private static final class Felling {
        World w;
        TitanPart root;
        @javax.annotation.Nullable TitanBody k;
        final Vector3d at = new Vector3d();
        int most, trees, clumps;
        String left = "";
        double ms, worst;
        double s = 1;
        @javax.annotation.Nullable Vector3d way;
        @javax.annotation.Nullable java.util.function.IntConsumer told;
        final List<int[]> standing = new ArrayList<>();
        final Set<Long> hit = new HashSet<>();
        private ForestGroveScanner.Search search;
        private ForestGroveScanner.Tree ready;
        double fell;
        int ticks;

        boolean next() {
            long t0 = System.nanoTime();
            Set<Long> all = falling.computeIfAbsent(w, x -> new HashSet<>());
            if (search == null)
                search =
                        new ForestGroveScanner(
                                new FootstepCrushHandler.Live(w),
                                BurrowController::leaf,
                                i -> false,
                                new HashSet<>(all))
                        .new Search(standing);
            ticks++;
            ForestGroveScanner.Tree one = ready;
            if (one != null) ready = null;
            else {
                one = search.next(t0 + (long) (1e6 * rule("all", "searchMs", 1.5)));
                if (one != null && !one.loose && !one.goes.isEmpty()) {
                    ready = one;
                    double took = (System.nanoTime() - t0) / 1e6;
                    ms += took;
                    worst = Math.max(worst, took);
                    return false;
                }
            }
            if (k != null && k.shape != null && k.shape.kind == TitanSpecies.SLOTH) return true;
            for (ForestGroveScanner.Tree t :
                    one == null ? List.<ForestGroveScanner.Tree>of() : List.of(one)) {
                if (t.goes.isEmpty()) {
                    if (!t.why.isEmpty()) left = ", one left alone: " + t.why;
                    continue;
                }
                FootstepCrushHandler.Print q = new FootstepCrushHandler.Print();
                if (t.loose) {
                    clumps++;
                    q.under.addAll(t.goes);
                    job(w, q, 0.2);
                    continue;
                }
                if (t.goes.stream().anyMatch(c -> all.contains(TitanShape.key(c[0], c[1], c[2]))))
                    continue;
                trees++;
                for (int[] c : t.stump)
                    if (hit.contains(TitanShape.key(c[0], c[1], c[2]))) q.under.add(c);
                job(w, q, 0.1);
                for (int[] c : t.goes) all.add(TitanShape.key(c[0], c[1], c[2]));
                Vector3d away = new Vector3d(t.x - at.x, 0, t.z - at.z);
                if (away.lengthSquared() < 1)
                    away.set(
                            TitanEngine.rng.nextDouble() - 0.5,
                            0,
                            TitanEngine.rng.nextDouble() - 0.5);
                away.normalize();
                if (way != null) away.mul(0.6).fma(0.8 + 0.3 * TitanEngine.rng.nextDouble(), way);
                else if (k != null) away.add(0.35 * Math.sin(k.yaw()), 0, 0.35 * Math.cos(k.yaw()));
                if (away.lengthSquared() < 1e-4) away.set(1, 0, 0);
                away.normalize();
                long t1 = System.nanoTime();
                DebrisSnapshotManager.fells(w, t, away, k != null ? k.scale : s, root);
                fell = Math.max(fell, (System.nanoTime() - t1) / 1e6);
            }
            double took = (System.nanoTime() - t0) / 1e6;
            ms += took;
            worst = Math.max(worst, took);
            if (one == null ? !search.done() : --most > 0) return false;
            if (told != null) told.accept(trees);
            else if (trees + clumps > 0)
                TitanEngine.log(
                        String.format(
                                "BURROW %s: runs down %d trees, %d loose clumps or stumps%s | %.1f"
                                    + " ms in %d ticks, at most %.1f in one (felling the dearest"
                                    + " tree: %.1f)",
                                root.name, trees, clumps, left, ms, ticks, worst, fell));
            return true;
        }
    }

    private static final List<Felling> fellings = new ArrayList<>();

    public static Object fells(
            World w,
            TitanPart root,
            double s,
            List<int[]> wood,
            Vector3d at,
            @javax.annotation.Nullable Vector3d way,
            int most,
            java.util.function.IntConsumer told) {
        Felling f = new Felling();
        f.w = w;
        f.root = root;
        f.s = s;
        f.at.set(at);
        f.way = way;
        f.most = most;
        f.told = told;
        for (int[] c : wood) {
            f.standing.add(c);
            f.hit.add(TitanShape.key(c[0], c[1], c[2]));
        }
        fellings.add(f);
        return f;
    }

    public static boolean felling(@javax.annotation.Nullable Object f) {
        return f != null && fellings.contains(f);
    }

    private static final class Job {
        World w;
        FootstepCrushHandler.Print p;
        int ticks, t, done, laid;
    }

    private static final List<Job> jobs = new ArrayList<>();

    public static boolean busy(World w) {
        if (TunnelNetwork.busy(w)) return true;
        for (Felling f : fellings) if (f.w == w) return true;
        for (Job j : jobs) if (j.w == w) return true;
        return false;
    }

    private static void job(World w, FootstepCrushHandler.Print p, double seconds) {
        if (p.under.isEmpty() && p.pushed.isEmpty()) return;
        Job j = new Job();
        j.w = w;
        j.p = p;
        j.ticks =
                Math.max(
                        2,
                        (int)
                                Math.ceil(
                                        Math.max(
                                                seconds * 30,
                                                p.under.size() / rule("all", "perTick", 400))));
        jobs.add(j);
    }

    public static void work(World w) {
        fellings.removeIf(f -> !f.w.isAlive());
        TunnelNetwork.work(w);
        for (Felling f : fellings)
            if (f.w == w) {
                fellings.remove(f);
                if (!f.next()) fellings.add(f.told == null ? 0 : fellings.size(), f);
                break;
            }
        for (Job j : new ArrayList<>(jobs)) {
            if (j.w != w) continue;
            FootstepCrushHandler.Print p = j.p;
            j.t++;
            int to = (int) Math.ceil(p.under.size() * Math.min(1, j.t / (double) j.ticks)),
                    loud = Math.max(1, p.under.size() / 12);
            for (; j.done < to; j.done++) {
                int[] c = p.under.get(j.done);
                BlockReleaseQueue.set(
                        w,
                        c[0],
                        c[1],
                        c[2],
                        c[3],
                        0,
                        0,
                        0,
                        j.done % loud == 0 ? 0 : BlockReleaseQueue.SILENT);
            }
            if (j.t == j.ticks / 3)
                for (int[] c : p.rim)
                    BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], c[3], 0, 0, 0, BlockReleaseQueue.SILENT);
            int lay =
                    (int)
                            Math.ceil(
                                    p.pushed.size()
                                            * KinematicRig.clamp(
                                                    (3.0 * j.t / j.ticks - 1) / 2, 0, 1));
            for (; j.laid < lay; j.laid++) {
                int[] c = p.pushed.get(j.laid);
                if (!FootstepCrushHandler.someone(w, c))
                    BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], 0, c[3], 0, 0, BlockReleaseQueue.SILENT);
            }
            if (j.t >= j.ticks) {
                jobs.remove(j);
                if (!p.under.isEmpty()) OverhangCollapseTracker.decayLeaves(w, p.under);
            }
        }
    }

    public static final class Live implements Digs {
        private final World w;
        private final TitanPart root;
        private final TitanBody k;
        private final String kind;
        private double passed = -9, stirred = -9, rumbled = -9, heaved = -9;

        public Live(World w, TitanPart root, TitanBody k) {
            this.w = w;
            this.root = root;
            this.k = k;
            kind = k.shape.kind.id();
            dig =
                    rule(kind, "bore", 0) > 0
                            ? new TunnelNetwork.Digger(w, root.name, kind, k.scale, k.shape.seed)
                            : null;
        }

        @javax.annotation.Nullable private final TunnelNetwork.Digger dig;

        @Override
        public void bores(
                Vector3d belly,
                Vector3d way,
                double sill,
                double grows,
                double length,
                double land) {
            if (dig != null)
                SafeExecutor.on(w, () -> dig.bores(belly, way, sill, grows, length, land));
        }

        @Override
        public void starts() {
            if (dig != null) SafeExecutor.on(w, dig::starts);
        }

        @Override
        public void fills(
                Vector3d belly,
                Vector3d way,
                double sill,
                double grows,
                double length,
                double land) {
            if (dig != null)
                SafeExecutor.on(w, () -> dig.fills(belly, way, sill, grows, length, land));
        }

        @Override
        public double[] old(Vector3d belly, double heading, double to) {
            return dig == null ? null : dig.old(belly, heading, to);
        }

        @Override
        public double behind() {
            return dig == null ? 0 : dig.behind();
        }

        @Override
        public void mouth(Vector3d spot, double yaw) {
            if (!wet(spot) && dig != null)
                SafeExecutor.on(
                        w,
                        () -> {
                            if (!TitanCombatController.nearSpawn(w, spot))
                                digs(spot, yaw, "its head lies in the ground");
                        });
        }

        private Store<EntityStore> es() {
            return w.getEntityStore().getStore();
        }

        private static double now() {
            return System.nanoTime() / 1e9;
        }

        private double any() {
            return TitanEngine.rng.nextDouble();
        }

        private boolean wet(Vector3d a) {
            return k.water != null && !Double.isNaN(k.water.surface(a.x, a.z, a.y + 1));
        }

        private void ring(
                String what,
                Vector3d at,
                double yaw,
                double half,
                double length,
                int n,
                double up,
                double size) {
            double turn = any() * 6;
            for (int i = 0; i < n; i++) {
                double a = turn + (i + 0.6 * any()) * 2 * Math.PI / n,
                        x = Math.cos(a) * half,
                        z = Math.sin(a) * length;
                SleepingTitanManager.dust(
                        es(),
                        what,
                        new Vector3d(
                                at.x + z * Math.sin(yaw) + x * Math.cos(yaw),
                                at.y + up,
                                at.z + z * Math.cos(yaw) - x * Math.sin(yaw)),
                        size);
            }
        }

        private void fells(FootstepCrushHandler.Print p, Vector3d at, int most) {
            Felling f = new Felling();
            for (int[] c : p.touched)
                if (DebrisSettlementHandler.lies(w, c[0], c[1], c[2])) p.under.add(c);
                else {
                    f.standing.add(c);
                    f.hit.add(TitanShape.key(c[0], c[1], c[2]));
                }
            if (f.standing.isEmpty()) return;
            f.w = w;
            f.root = root;
            f.k = k;
            f.at.set(at);
            f.most = most;
            fellings.add(f);
        }

        @Override
        public void passes(Vector3d top, double yaw) {
            if (wet(top)) return;
            SafeExecutor.on(
                    w,
                    () -> {
                        double s = k.scale, r = rule(kind, "trail", 5.5) * s;
                        FootstepCrushHandler.crack(
                                w,
                                FootstepCrushHandler.cracks(
                                                new FootstepCrushHandler.Sole(
                                                        new Vector3d(top),
                                                        new org.joml.Quaterniond(),
                                                        0,
                                                        0,
                                                        r),
                                                rule(kind, "cracks", 0.4),
                                                new FootstepCrushHandler.Live(w))
                                        .cracked);
                        for (int i = 0; i < 4; i++) {
                            double a = any() * 6.28, d = r * (0.2 + 0.8 * any());
                            SleepingTitanManager.dust(
                                    es(),
                                    i == 0 ? "heave" : "bulge",
                                    new Vector3d(top).add(Math.sin(a) * d, 0.3, Math.cos(a) * d),
                                    0.7 * Math.sqrt(s));
                        }
                        CameraQuakeEffects.thump(
                                es(), root.name, root.className, "swims", top, 1, root);
                        if (now() - passed > 2.2) {
                            passed = now();
                            SleepingTitanManager.hear(es(), "stir", top, 0.8);
                        }
                    });
        }

        @Override
        public void hums(Vector3d spot) {
            if (wet(spot)) return;
            SafeExecutor.on(
                    w,
                    () -> {
                        double s = k.scale;
                        for (int i = 0; i < 7; i++) {
                            double a = (i + any()) * 2 * Math.PI / 7,
                                    d = (2 + 9 * any()) * s,
                                    x = spot.x + Math.sin(a) * d,
                                    z = spot.z + Math.cos(a) * d,
                                    h =
                                            TitanEngine.groundTop(
                                                    w,
                                                    (int) Math.floor(x),
                                                    (int) Math.floor(z),
                                                    (int) Math.floor(spot.y) + 5,
                                                    (int) Math.floor(spot.y) - 8);
                            SleepingTitanManager.dust(
                                    es(),
                                    i % 3 == 2 ? "puffs" : "hops",
                                    new Vector3d(x, (Double.isNaN(h) ? spot.y : h) + 0.25, z),
                                    0.7 * Math.min(1.3, Math.sqrt(s)));
                        }
                        SleepingTitanManager.hear(es(), "stir", spot, 0.5);
                        CameraQuakeEffects.thump(
                                es(), root.name, root.className, "swims", spot, 0.5, root);
                    });
        }

        @Override
        public void stirs(Vector3d spot, double near) {
            if (wet(spot)) return;
            SafeExecutor.on(
                    w,
                    () -> {
                        double s = k.scale,
                                q = Math.sqrt(s),
                                in = rule(kind, "warnsFrom", 4),
                                out = Math.max(in + 4, rule(kind, "warnsTo", 10) * q);
                        boolean first = now() - stirred > 4;
                        int n = first ? 10 : 6;
                        double turn = any() * 6.28;
                        for (int i = 0; i < n; i++) {
                            double a = turn + (i + 0.7 * any()) * 2 * Math.PI / n,
                                    d = in + (out - in) * any();
                            Vector3d at =
                                    new Vector3d(spot).add(Math.sin(a) * d, 0, Math.cos(a) * d);
                            double h =
                                    TitanEngine.groundTop(
                                            w,
                                            (int) Math.floor(at.x),
                                            (int) Math.floor(at.z),
                                            (int) Math.floor(spot.y) + 5,
                                            (int) Math.floor(spot.y) - 8);
                            at.y = (Double.isNaN(h) ? spot.y : h) + 0.25;
                            SleepingTitanManager.dust(
                                    es(),
                                    i % 3 == 0
                                            ? "hops"
                                            : i % 3 == 1 ? "puffs" : near > 0.5 ? "heave" : "hops",
                                    at,
                                    (0.6 + 0.6 * near) * Math.min(1.3, q));
                        }
                        if (now() - stirred < 0.32) return;
                        stirred = now();
                        if (first || now() - rumbled > 0.8) {
                            rumbled = now();
                            SleepingTitanManager.hear(es(), "push", spot, 0.6 + 0.35 * near);
                            SleepingTitanManager.hear(es(), "stir", spot, 0.85 + 0.3 * near);
                        }
                        FootstepCrushHandler.crack(
                                w,
                                FootstepCrushHandler.cracks(
                                                new FootstepCrushHandler.Sole(
                                                        new Vector3d(spot),
                                                        new org.joml.Quaterniond(),
                                                        0,
                                                        0,
                                                        out * (0.6 + 0.4 * near)),
                                                0.45 + 0.5 * near,
                                                new FootstepCrushHandler.Live(w))
                                        .cracked);
                        CameraQuakeEffects.thump(
                                es(),
                                root.name,
                                root.className,
                                "heave",
                                spot,
                                0.4 + 1.1 * near,
                                root);
                    });
        }

        @Override
        public void lifts(Vector3d foot, double yaw, double wide, double much) {
            if (wet(foot)) return;
            SafeExecutor.on(
                    w,
                    () -> {
                        double s = k.scale,
                                q = Math.sqrt(s),
                                cos = Math.cos(yaw),
                                sin = Math.sin(yaw);
                        int n = much > 0.35 ? 3 : 1;
                        for (int side = -1; side <= 1; side += 2) {
                            for (int i = 0; i < n; i++) {
                                double a = side * wide * (1 + 0.15 * any()),
                                        b = (any() - 0.5) * 9 * s;
                                SleepingTitanManager.dust(
                                        es(),
                                        i == 1 ? "clods" : i == 0 ? "heave" : "bulge",
                                        new Vector3d(
                                                foot.x + cos * a + sin * b,
                                                foot.y + 0.4,
                                                foot.z - sin * a + cos * b),
                                        (0.55 + 0.75 * much) * q);
                            }
                            FootstepCrushHandler.crack(
                                    w,
                                    FootstepCrushHandler.cracks(
                                                    new FootstepCrushHandler.Sole(
                                                            new Vector3d(
                                                                    foot.x
                                                                            + cos * side * wide
                                                                                    * 1.1,
                                                                    foot.y,
                                                                    foot.z
                                                                            - sin * side * wide
                                                                                    * 1.1),
                                                            new org.joml.Quaterniond(),
                                                            0,
                                                            0,
                                                            4.5 * s),
                                                    0.2 + 0.5 * much,
                                                    new FootstepCrushHandler.Live(w))
                                            .cracked);
                        }
                        CameraQuakeEffects.thump(
                                es(),
                                root.name,
                                root.className,
                                "heave",
                                foot,
                                0.25 + 0.75 * much,
                                root);
                        if (now() - heaved > 0.4) {
                            heaved = now();
                            SleepingTitanManager.hear(
                                    es(), much > 0.35 ? "push" : "stir", foot, 0.75 + 0.25 * much);
                        }
                    });
        }

        @Override
        public void opens(Vector3d spot, double yaw, boolean out) {
            boolean wet = wet(spot);
            SafeExecutor.on(
                    w,
                    () -> {
                        double s = k.scale,
                                q = Math.sqrt(s),
                                half = rule(kind, "half", 9) * s,
                                length = rule(kind, "length", 13) * s;
                        if (wet) {
                            SleepingTitanManager.sea(
                                    w, "splash", new Vector3d(spot), 3 * q, k.low(spot));
                            return;
                        }
                        SleepingTitanManager.hear(es(), out ? "burst" : "push", spot, 0.9);
                        CameraQuakeEffects.thump(
                                es(),
                                root.name,
                                root.className,
                                out ? "burst" : "push",
                                spot,
                                out ? 1 : 0.8,
                                root);
                        ring(
                                "erupt",
                                spot,
                                yaw,
                                1.15 * half,
                                1.1 * length,
                                out ? 12 : 9,
                                0.4,
                                0.8 * q);
                        ring(
                                "erupt",
                                spot,
                                yaw,
                                1.35 * half,
                                1.25 * length,
                                out ? 10 : 7,
                                1 + 3 * s,
                                0.7 * q);
                        if (out) ring("clods", spot, yaw, 1.1 * half, 0.9 * length, 10, 7 * s, q);
                        if (TitanCombatController.nearSpawn(w, spot)) return;
                        digs(spot, yaw, out ? "breaks out" : "goes in");
                    });
        }

        private void digs(Vector3d spot, double yaw, String what) {
            double s = k.scale, q = Math.sqrt(s);
            long t0 = System.nanoTime();
            FootstepCrushHandler.Trodden old =
                    FootstepCrushHandler.trodden.computeIfAbsent(
                            w, x -> new FootstepCrushHandler.Trodden());
            FootstepCrushHandler.Print p =
                    plan(
                            kind,
                            spot,
                            yaw,
                            s,
                            new FootstepCrushHandler.Live(w),
                            old,
                            i -> false,
                            TitanEngine.rng.nextLong(),
                            dig);
            old.add(p);
            if (dig != null && !p.floor.isEmpty())
                dig.opened(p.floor, spot, (rule(kind, "length", 13) + 14) * s);
            fells(p, spot, 12);
            FootstepCrushHandler.crack(w, p.cracked);
            job(w, p, 0.4 * q);
            TitanEngine.log(
                    String.format(
                            "BURROW %s: %s at %s, %d blocks gone, %d deep, %d thrown up round it%s"
                                    + " | planned in %.1f ms",
                            root.name,
                            what,
                            TitanEngine.formatVector(spot),
                            p.under.size(),
                            p.sinks,
                            p.pushed.size(),
                            p.why.isEmpty() ? "" : " (" + p.why + ")",
                            (System.nanoTime() - t0) / 1e6));
        }

        @Override
        public void clears(Vector3d at, double radius, double high) {
            Vector3d a = new Vector3d(at);
            SafeExecutor.on(
                    w,
                    () -> {
                        if (TitanCombatController.nearSpawn(w, a)) return;
                        FootstepCrushHandler.Print p =
                                BurrowController.clears(
                                        a,
                                        radius,
                                        high,
                                        new FootstepCrushHandler.Live(w),
                                        BurrowController::bush,
                                        PlayerClaimTracker.put(w));
                        fells(p, a, 4);
                        if (p.under.isEmpty()) return;
                        int n = p.under.size();
                        for (int i = 0; i < Math.min(6, 1 + n / 30); i++) {
                            int[] c = p.under.get(TitanEngine.rng.nextInt(n));
                            SleepingTitanManager.dust(
                                    es(),
                                    "leaves",
                                    new Vector3d(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5),
                                    Math.sqrt(k.scale),
                                    TitanEngine.blockName(c[3]));
                        }
                        if (n > 25) SleepingTitanManager.hear(es(), "biteWood", a, 0.55);
                        job(w, p, 0.15);
                    });
        }
    }

    private BurrowController() {}
}
