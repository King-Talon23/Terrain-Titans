package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.combat.TitanCombatController;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.physics.FootstepCrushHandler;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Vector3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

import javax.annotation.Nullable;

public final class TunnelNetwork {
    record Slice(
            Vector3d foot,
            Vector3d way,
            double wide,
            double high,
            double sill,
            double grows,
            double length,
            double land) {}

    interface Wet {
        boolean at(int x, int y, int z);

        boolean none(int x0, int y0, int z0, int x1, int y1, int z1);
    }

    static final class Plan {
        final List<int[]> goes = new ArrayList<>(), puts = new ArrayList<>();
        int floor;
        int ores;
        final List<int[]> foot = new ArrayList<>();
        String why = "";

        private Plan no(String w) {
            why = w;
            goes.clear();
            puts.clear();
            ores = floor = 0;
            return this;
        }
    }

    static final class Columns {
        static final int OLD = 45;
        private final Map<Long, int[]> all = new HashMap<>();
        private int now;

        void forget() {
            all.clear();
        }

        void at(double seconds) {
            now = (int) seconds;
        }

        int[] of(FootstepCrushHandler.Land w, IntPredicate made, int x, int z, int from, int to) {
            if (all.size() > 60000) all.clear();
            long k = TitanShape.key(x, 0, z);
            int[] c = all.get(k);
            if (c == null || now - c[3] >= OLD)
                all.put(k, c = new int[] {Integer.MIN_VALUE, 0, from + 1, now});
            for (int y = c[2] - 1; y >= to && c[1] == 0; y--) {
                int id = w.id(x, y, z);
                if (id == Integer.MIN_VALUE) {
                    if (c[2] > from) all.remove(k);
                    return null;
                }
                if (id > 0 && made.test(id)) c[1] = 1;
                if (c[0] == Integer.MIN_VALUE && w.solid(id)) c[0] = y;
                c[2] = y;
            }
            return c;
        }
    }

    static final class Ramps {
        static final int THICK = 3, OWN = 40;
        private final Map<Long, int[]> all = new HashMap<>();
        private Map<Long, Integer> open = new HashMap<>();
        private int now;

        boolean keeps(int x, int y, int z) {
            int[] a = all.isEmpty() ? null : all.get(TitanShape.key(x, 0, z));
            return a != null && y < a[0] && y >= a[0] - THICK && now - a[1] > OWN;
        }

        @Nullable
        Map<Long, Integer> dug(Slice p, Plan o) {
            now++;
            if (Math.abs(p.way.y) > 0.12 || p.sill > 0.5) {
                for (int[] c : o.foot) {
                    int[] was = all.get(TitanShape.key(c[0], 0, c[2]));
                    int y = was != null && now - was[1] <= OWN ? Math.min(was[0], c[1]) : c[1];
                    all.put(TitanShape.key(c[0], 0, c[2]), new int[] {y, now});
                    open.put(TitanShape.key(c[0], 0, c[2]), y);
                }
                return null;
            }
            if (open.isEmpty()) return null;
            Map<Long, Integer> done = open;
            open = new HashMap<>();
            return done;
        }

        void old(Map<Long, Integer> floor) {
            floor.forEach((k, y) -> all.put(k, new int[] {y, -OWN - 1}));
        }
    }

    private static double out(Slice p, double side, double over, double tall) {
        double v = (over - tall / 2) / (tall / 2), h = side / p.wide;
        return Math.sqrt(h * h + v * v);
    }

    static Plan plan(
            Slice p,
            FootstepCrushHandler.Land w,
            Wet wet,
            IntPredicate made,
            IntPredicate ore,
            Columns cols,
            Map<Long, Integer> mouths,
            Ramps ramps,
            int lid,
            int keeps,
            TitanShape.Noise noise) {
        Work k = new Work(p, w, wet, made, ore, cols, mouths, ramps, lid, keeps, noise);
        while (!k.goes(Long.MAX_VALUE)) {}
        return k.o;
    }

    static final class Work {
        final Plan o = new Plan();
        private final Slice p;
        private final FootstepCrushHandler.Land w;
        private final Wet wet;
        private final IntPredicate made, ore;
        private final Columns cols;
        private final Map<Long, Integer> mouths;
        private final Ramps ramps;
        private final int lid, keeps;
        private final TitanShape.Noise noise;
        private final double fx, fz, slope, tall, half, ahead;
        private final int R, cx, cz, n, lowest, highest;
        private final int[][] top;
        private final List<int[]> floors = new ArrayList<>();
        private int pass, i, rock;
        private boolean over;

        Work(
                Slice p,
                FootstepCrushHandler.Land w,
                Wet wet,
                IntPredicate made,
                IntPredicate ore,
                Columns cols,
                Map<Long, Integer> mouths,
                Ramps ramps,
                int lid,
                int keeps,
                TitanShape.Noise noise) {
            this.p = p;
            this.w = w;
            this.wet = wet;
            this.made = made;
            this.ore = ore;
            this.cols = cols;
            this.mouths = mouths;
            this.ramps = ramps;
            this.lid = lid;
            this.keeps = keeps;
            this.noise = noise;
            double l = Math.max(1e-6, Math.hypot(p.way.x, p.way.z));
            fx = p.way.x / l;
            fz = p.way.z / l;
            slope = p.way.y;
            tall = p.high * Math.sqrt(1 + slope * slope);
            half = p.length / 2 + 0.75;
            ahead = Math.max(half, keeps);
            R = (int) Math.ceil(p.wide * 1.12 + keeps + 1);
            cx = (int) Math.floor(p.foot.x);
            cz = (int) Math.floor(p.foot.z);
            n = 2 * R + 1;
            lowest = (int) Math.floor(p.foot.y - Math.abs(slope) * ahead + Math.min(0, p.sill)) - 1;
            highest = (int) Math.ceil(p.foot.y + tall * 1.1 + Math.abs(slope) * ahead) + 1;
            top = new int[n * n][];
            if (lowest < 4) no("too deep");
        }

        private void no(String why) {
            o.no(why);
            over = true;
        }

        boolean goes(long until) {
            int looked = 0;
            while (!over) {
                if (pass < 3 ? i >= n * n : i >= floors.size()) {
                    i = 0;
                    if (++pass == 1
                            && wet.none(
                                    cx - R,
                                    lowest - keeps,
                                    cz - R,
                                    cx + R,
                                    highest + keeps,
                                    cz + R)) pass = 2;
                    if (pass == 3) {
                        for (int[] c : o.goes)
                            if (!ore.test(c[3])
                                    && (rock == 0 || !w.loose(c[3]))
                                    && w.breaks(c[0], c[1], c[2], c[3])) {
                                rock = c[3];
                                if (!w.loose(rock)) break;
                            }
                        if (rock == 0) over = true;
                    }
                    if (pass > 3) over = true;
                    continue;
                }
                int at = i++;
                boolean much =
                        pass == 0
                                ? column(at)
                                : pass == 1
                                        ? water(at)
                                        : pass == 2 ? digs(at) : floor(floors.get(at));
                if (much && (++looked & 3) == 0 && System.nanoTime() > until) return over;
            }
            return true;
        }

        private boolean column(int i) {
            int x = cx - R + i % n, z = cz - R + i / n;
            double dx = x + 0.5 - p.foot.x,
                    dz = z + 0.5 - p.foot.z,
                    along = dx * fx + dz * fz,
                    side = Math.abs(dx * fz - dz * fx);
            if (Math.abs(along) > ahead + 1 || side > p.wide * 1.1 + keeps) return false;
            top[i] = cols.of(w, made, x, z, Math.min(319, (int) p.land + 16), lowest - keeps);
            if (top[i] == null) no("not loaded");
            else if (top[i][1] != 0) no("built");
            return true;
        }

        private boolean water(int i) {
            if (top[i] == null) return false;
            int x = cx - R + i % n, z = cz - R + i / n;
            double dx = x + 0.5 - p.foot.x,
                    dz = z + 0.5 - p.foot.z,
                    side = Math.abs(dx * fz - dz * fx);
            for (int y = lowest - keeps; y <= highest + keeps; y++) {
                double over = y + 0.5 - p.foot.y - (dx * fx + dz * fz) * slope;
                if (over > -keeps
                        && over < tall + keeps
                        && out(
                                        p,
                                        side * p.wide / (p.wide + keeps),
                                        over < tall / 2
                                                ? Math.min(tall / 2, over + keeps)
                                                : Math.max(tall / 2, over - keeps),
                                        tall)
                                < 1
                        && wet.at(x, y, z)) {
                    no("water");
                    return true;
                }
            }
            return true;
        }

        private boolean digs(int i) {
            if (top[i] == null) return false;
            int x = cx - R + i % n, z = cz - R + i / n;
            double dx = x + 0.5 - p.foot.x,
                    dz = z + 0.5 - p.foot.z,
                    along = dx * fx + dz * fz,
                    side = Math.abs(dx * fz - dz * fx),
                    floor = along * slope + p.foot.y;
            if (Math.abs(along) > half || side > p.wide * 1.12) return false;
            Integer mouth = mouths.get(TitanShape.key(x, 0, z));
            int most = mouth != null ? mouth - 1 : Integer.MAX_VALUE,
                    crown = Integer.MIN_VALUE,
                    under = Integer.MAX_VALUE;
            if (mouth == null)
                for (int a = -2; a <= 2; a++)
                    for (int b = -2; b <= 2; b++) {
                        int j = i + a + b * n;
                        if (i % n + a < 0
                                || i % n + a >= n
                                || j < 0
                                || j >= n * n
                                || top[j] == null
                                || mouths.containsKey(TitanShape.key(x + a, 0, z + b))) continue;
                        most =
                                Math.min(
                                        most,
                                        top[j][0] == Integer.MIN_VALUE
                                                ? Integer.MIN_VALUE
                                                : top[j][0] - lid);
                    }
            int up = 0;
            double sill = sill(p, along, dx * fz - dz * fx);
            for (int y = (int) Math.floor(floor + sill);
                    y <= Math.min(most, floor + tall * 1.12);
                    y++) {
                double over = y + 0.5 - floor,
                        wall = sill < 0 ? Math.max(over, 0.3 * tall) : over,
                        far = out(p, side, wall, tall);
                if (over < sill || far > 1.12) continue;
                double rough = 1 + 0.11 * noise.fbm(x * 0.22, y * 0.22, z * 0.22, 2);
                if (far > rough || ramps.keeps(x, y, z)) continue;
                under = Math.min(under, y);
                crown = y;
                if (!takes(o, p, w, made, ore, x, y, z, side, wall, tall, rough, under, up)) {
                    over();
                    return true;
                }
                up = o.puts.size();
            }
            if (under < Integer.MAX_VALUE) {
                o.foot.add(new int[] {x, under, z});
                if (mouth == null) floors.add(new int[] {x, under, z});
            }
            if (mouth != null && crown > Integer.MIN_VALUE && most - crown <= 3)
                for (int y = crown + 1; y <= most; y++)
                    if (!takes(o, p, w, made, ore, x, y, z, 0, 1, tall, 9, under, up)) {
                        over();
                        return true;
                    }
            return true;
        }

        private void over() {
            over = true;
        }

        private boolean floor(int[] c) {
            int y = c[1] - 1;
            while (y > c[1] - 5 && w.id(c[0], y, c[2]) == 0) y--;
            if (y == c[1] - 5) {
                o.puts.add(new int[] {c[0], c[1] - 1, c[2], rock});
                o.floor++;
            }
            return true;
        }
    }

    static List<int[]> fill(Slice p, FootstepCrushHandler.Land w, Own own) {
        List<int[]> o = new ArrayList<>();
        double l = Math.max(1e-6, Math.hypot(p.way.x, p.way.z)),
                fx = p.way.x / l,
                fz = p.way.z / l,
                half = p.length / 2 + 1.2;
        int R = (int) Math.ceil(p.wide * 1.12 + 1),
                cx = (int) Math.floor(p.foot.x),
                cz = (int) Math.floor(p.foot.z);
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = cz - R; z <= cz + R; z++) {
                double dx = x + 0.5 - p.foot.x,
                        dz = z + 0.5 - p.foot.z,
                        along = dx * fx + dz * fz,
                        side = Math.abs(dx * fz - dz * fx),
                        floor = along * p.way.y + p.foot.y;
                if (along < -half || along > half + 1.5 || side > p.wide * 1.12) continue;
                double ahead = Math.min(along, p.length / 2),
                        to = ahead * p.way.y + p.foot.y + sill(p, ahead, dx * fz - dz * fx);
                int low = (int) Math.ceil(to - 0.5) - 1;
                while (low > floor - 2 && own.air(x, low, z) && w.id(x, low, z) == 0) low--;
                int id = w.id(x, low, z);
                if (low >= (int) Math.ceil(to - 0.5) - 1 || !w.loose(id)) continue;
                for (int y = low + 1; y + 0.5 < to; y++) o.add(new int[] {x, y, z, id});
            }
        return o;
    }

    private static double sill(Slice p, double along, double aside) {
        double steep = Math.abs(p.way.y + p.grows);
        return p.sill
                + p.grows * along
                + (steep < 0.4
                        ? 0
                        : (0.08 + 0.12 * KinematicRig.clamp(2 * steep - 1.5, 0, 1))
                                * Math.max(0, p.wide + aside));
    }

    private static boolean takes(
            Plan o,
            Slice p,
            FootstepCrushHandler.Land w,
            IntPredicate made,
            IntPredicate ore,
            int x,
            int y,
            int z,
            double side,
            double over,
            double tall,
            double rough,
            int floor,
            int laid) {
        int id = w.id(x, y, z);
        if (id == 0 || w.tree(id)) return true;
        if (id == Integer.MIN_VALUE) {
            o.no("not loaded");
            return false;
        }
        if (made.test(id)) {
            o.no("built");
            return false;
        }
        if (ore.test(id)) {
            if (out(p, side + 1, over, tall) > rough
                    || out(p, side, over + 1, tall) > rough
                    || over - 1 < p.sill
                    || out(p, side, over - 1, tall) > rough) {
                o.ores++;
                return true;
            }
            o.goes.add(new int[] {x, y, z, id});
            int at = floor;
            for (int[] c : o.puts) if (c[0] == x && c[2] == z) at = Math.max(at, c[1] + 1);
            if (at < y) o.puts.add(new int[] {x, at, z, id});
            else {
                o.goes.remove(o.goes.size() - 1);
                o.ores++;
            }
            return true;
        }
        if (!w.breaks(x, y, z, id)) {
            if (w.solid(id)) {
                o.no("kept land");
                return false;
            }
            return true;
        }
        o.goes.add(new int[] {x, y, z, id});
        return true;
    }

    static final class Way {
        double wide, high;
        List<int[]> p = new ArrayList<>();
    }

    @Nullable
    static double[] follow(
            List<Way> ways,
            Vector3d foot,
            double heading,
            double to,
            double wide,
            double near,
            double ahead) {
        double best = 1e9;
        double[] out = null;
        for (Way a : ways) {
            if (a.wide < 0.8 * wide || a.p.size() < 4) continue;
            for (int i = 0; i < a.p.size(); i++) {
                int[] c = a.p.get(i);
                double dx = c[0] + 0.5 - foot.x, dz = c[2] + 0.5 - foot.z, d = Math.hypot(dx, dz);
                if (d > near || Math.abs(c[1] - foot.y) > 0.6 * near) continue;
                for (int turn = -1; turn <= 1; turn += 2) {
                    int j = i;
                    double run = 0, on = Math.max(ahead, 1.3 * d);
                    while (run < on && j + turn >= 0 && j + turn < a.p.size()) {
                        int[] e = a.p.get(j), f = a.p.get(j + turn);
                        run += Math.hypot(f[0] - e[0], f[2] - e[2]);
                        j += turn;
                    }
                    if (run < 0.5 * on) continue;
                    int[] e = a.p.get(j);
                    double dir = Math.atan2(e[0] - c[0], e[2] - c[2]),
                            yaw = Math.atan2(e[0] + 0.5 - foot.x, e[2] + 0.5 - foot.z);
                    if (Math.abs(KinematicRig.wrap(dir - to)) > 0.75
                            || Math.abs(KinematicRig.wrap(yaw - heading)) > 0.8) continue;
                    double cost = d + 12 * Math.abs(KinematicRig.wrap(dir - to));
                    if (cost < best) {
                        best = cost;
                        out = new double[] {yaw, a.p.get((i + j) / 2)[1]};
                    }
                }
            }
        }
        return out;
    }

    private static final class Hole {
        private static final String HIGH =
                "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        int x, z, wide, low;
        String floor;

        static Hole of(Map<Long, Integer> f) {
            Hole h = new Hole();
            int x1 = Integer.MIN_VALUE, z1 = x1;
            h.x = h.z = h.low = Integer.MAX_VALUE;
            for (Map.Entry<Long, Integer> e : f.entrySet()) {
                int x = TitanShape.kx(e.getKey()), z = TitanShape.kz(e.getKey());
                h.x = Math.min(h.x, x);
                x1 = Math.max(x1, x);
                h.z = Math.min(h.z, z);
                z1 = Math.max(z1, z);
                h.low = Math.min(h.low, e.getValue());
            }
            h.wide = x1 - h.x + 1;
            char[] c = new char[h.wide * (z1 - h.z + 1)];
            java.util.Arrays.fill(c, '.');
            f.forEach((k, y) ->
                    c[TitanShape.kx(k) - h.x + (TitanShape.kz(k) - h.z) * h.wide] =
                            HIGH.charAt(Math.min(HIGH.length() - 1, y - h.low)));
            h.floor = new String(c);
            return h;
        }

        void into(Map<Long, Integer> to) {
            for (int i = 0; i < floor.length(); i++) {
                int y = HIGH.indexOf(floor.charAt(i));
                if (y >= 0) to.put(TitanShape.key(x + i % wide, 0, z + i / wide), low + y);
            }
        }
    }

    private static final class Saved {
        List<Way> ways = new ArrayList<>();
        List<Hole> holes = new ArrayList<>(), ramps = new ArrayList<>();
        Map<String, Integer> dug = new HashMap<>();

        Saved copy() {
            Saved o = new Saved();
            for (Way a : ways) {
                Way b = new Way();
                b.wide = a.wide;
                b.high = a.high;
                b.p = new ArrayList<>(a.p);
                o.ways.add(b);
            }
            o.holes = new ArrayList<>(holes);
            o.ramps = new ArrayList<>(ramps);
            o.dug = new HashMap<>(dug);
            return o;
        }
    }

    private static final class Den {
        final Ramps ramps = new Ramps();
        final Map<Long, Integer> mouths = new java.util.concurrent.ConcurrentHashMap<>();
        Saved all = new Saved();
        volatile boolean dirty;
        @Nullable java.util.concurrent.CompletableFuture<Void> writing;
        long saved;
        Digger owner;
        final ArrayDeque<Object[]> todo = new ArrayDeque<>();
        final ArrayDeque<int[]> cells = new ArrayDeque<>();
    }

    private static final Map<World, Den> dens = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long BORN = System.nanoTime();
    private static final int AREA = 7;

    private static String area(double x, double z) {
        return ((int) Math.floor(x) >> AREA) + " " + ((int) Math.floor(z) >> AREA);
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-tunnels.json");
    }

    public static Map<Long, Integer> mouths(World w) {
        return den(w).mouths;
    }

    public static double over(
            Map<Long, Integer> mouths,
            double t,
            double x,
            double z,
            double near,
            double up,
            double down) {
        if (mouths.isEmpty() || t > near - 2) return t;
        Integer m = mouths.get(TitanShape.key((int) Math.floor(x), 0, (int) Math.floor(z)));
        return m == null || m > near + up || m < near - down || t >= m - 2 ? t : m;
    }

    private static Den den(World w) {
        Den d = dens.get(w);
        return d != null ? d : reads(w);
    }

    private static synchronized Den reads(World w) {
        Den d = dens.get(w);
        if (d != null) return d;
        dens.keySet().removeIf(q -> !q.isAlive());
        d = new Den();
        try {
            if (Files.exists(file(w))) {
                Saved s = new Gson().fromJson(Files.readString(file(w)), Saved.class);
                if (s != null && s.ways != null && s.dug != null) d.all = s;
                d.all.ways.removeIf(a -> a == null || a.p == null);
                if (d.all.holes == null) d.all.holes = new ArrayList<>();
                d.all.holes.removeIf(h -> h == null || h.floor == null || h.wide < 1);
                for (Hole h : d.all.holes) h.into(d.mouths);
                if (d.all.ramps == null) d.all.ramps = new ArrayList<>();
                d.all.ramps.removeIf(h -> h == null || h.floor == null || h.wide < 1);
                for (Hole h : d.all.ramps) {
                    Map<Long, Integer> m = new HashMap<>();
                    h.into(m);
                    d.ramps.old(m);
                }
                if (!d.all.ways.isEmpty())
                    TitanEngine.log(
                            w.getName()
                                    + ": "
                                    + d.all.ways.size()
                                    + " old tunnel(s) in the ground");
            }
        } catch (Exception e) {
            TitanEngine.log("could not read " + file(w) + ": " + e);
        }
        dens.put(w, d);
        return d;
    }

    private static void save(World w, Den d) {
        if (d.writing != null && !d.writing.isDone()) return;
        d.dirty = false;
        d.saved = System.nanoTime();
        Saved s = d.all.copy();
        Path to = file(w);
        d.writing =
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    if (!write(to, s)) d.dirty = true;
                });
    }

    static boolean write(Path to, Object s) {
        try {
            Path t = to.resolveSibling("titans-tunnels.json.new");
            Files.writeString(t, new Gson().toJson(s));
            Files.move(t, to, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            TitanEngine.log("could not save " + to + ": " + e);
            return false;
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) {
            Den d = e.getValue();
            if (d.writing != null)
                try {
                    d.writing.get(20, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception x) {
                    TitanEngine.log(
                            "titans-tunnels.json of "
                                    + e.getKey().getName()
                                    + " is still being written: "
                                    + x);
                    continue;
                }
            if (d.dirty) {
                d.dirty = false;
                write(file(e.getKey()), d.all.copy());
            }
        }
    }

    interface Own {
        boolean air(int x, int y, int z);
    }

    static final class Digger implements Own {
        private final World w;
        private final String name, kind;
        private final double s;
        private final Map<Long, Integer> mouths = new HashMap<>();
        private final Columns cols = new Columns();
        private final ArrayDeque<Slice> last = new ArrayDeque<>();
        private final Set<Long> air = new HashSet<>();
        private final FootstepCrushHandler.Live land;
        private final TitanShape.Noise noise;
        private final Water water;
        @Nullable private Work now;
        @Nullable private Slice of;
        @Nullable private Way way;
        private Slice was;
        private int slices, undug, ores, laid, again;
        private long blocks;
        private double run, ms, worst;
        private int ticks, mostInTick, tick, second, full;
        private long sent, sends;
        private long quiet;
        private int waiting;
        private final Map<String, Integer> why = new HashMap<>();

        Digger(World w, String name, String kind, double s, long seed) {
            this.w = w;
            this.name = name;
            this.kind = kind;
            this.s = s;
            land = new FootstepCrushHandler.Live(w);
            water = new Water(w);
            noise = new TitanShape.Noise(TitanShape.Noise.mix(seed * 77 + 5));
        }

        private double rule(String k, double d) {
            return BurrowController.rule(kind, k, d);
        }

        @Override
        public boolean air(int x, int y, int z) {
            return air.contains(TitanShape.key(x, y, z));
        }

        void bores(
                Vector3d foot, Vector3d dir, double sill, double grows, double length, double top) {
            Slice p =
                    new Slice(
                            foot,
                            dir,
                            rule("boreWide", 7) * s,
                            rule("boreHigh", 11) * s,
                            sill,
                            grows,
                            length,
                            top);
            last.add(p);
            if (last.size() > 90) last.poll();
            waiting++;
            den(w).todo.add(new Object[] {this, p, false});
        }

        double behind() {
            return waiting * (last.isEmpty() ? 0 : last.getLast().length);
        }

        void starts() {
            cols.forget();
        }

        void fills(
                Vector3d foot, Vector3d dir, double sill, double grows, double length, double top) {
            den(w).todo
                    .add(
                            new Object[] {
                                this,
                                new Slice(
                                        foot,
                                        dir,
                                        rule("boreWide", 7) * s,
                                        rule("boreHigh", 11) * s,
                                        sill,
                                        grows,
                                        length,
                                        top),
                                null
                            });
        }

        void opened(Map<Long, Integer> floor, Vector3d spot, double far) {
            if (mouths.size() > 30000) mouths.clear();
            mouths.putAll(floor);
            Den d = den(w);
            d.mouths.putAll(floor);
            d.all.holes.add(Hole.of(floor));
            d.dirty = true;
            if (d.all.holes.size() > 200) d.all.holes.remove(0);
            for (Slice p : last)
                if (Math.hypot(p.foot.x - spot.x, p.foot.z - spot.z) < far)
                    den(w).todo.add(new Object[] {this, p, true});
        }

        @Nullable
        double[] old(Vector3d foot, double heading, double to) {
            return follow(
                    den(w).all.ways,
                    foot,
                    heading,
                    to,
                    rule("boreWide", 7) * s,
                    rule("boreFinds", 16) * s,
                    24 * s);
        }

        private boolean digs(Den d, Slice p, @Nullable Boolean once, long until) {
            if (once == null) {
                land.forget();
                for (int[] c : fill(p, land, this)) {
                    d.cells.add(new int[] {c[0], c[1], c[2], 0, c[3]});
                    air.remove(TitanShape.key(c[0], c[1], c[2]));
                }
                return true;
            }
            Plan o;
            if (TitanCombatController.nearSpawn(w, p.foot)) o = new Plan().no("near the spawn");
            else {
                land.forget();
                water.forget();
                if (now == null || of != p) {
                    cols.at((System.nanoTime() - BORN) / 1e9);
                    of = p;
                    now =
                            new Work(
                                    p,
                                    land,
                                    water,
                                    i -> false,
                                    OreDistribution::is,
                                    cols,
                                    mouths,
                                    d.ramps,
                                    (int) rule("boreLid", 4),
                                    (int) rule("boreKeeps", 3),
                                    noise);
                }
                if (!now.goes(until)) return false;
                o = now.o;
                now = null;
                of = null;
                if (d.all.dug.getOrDefault(area(p.foot.x, p.foot.z), 0)
                                > rule("boreMost", 90000) * s
                        && o.goes.size() > 0.3 * Math.PI * p.wide * p.high / 2 * p.length)
                    o.no("dug out enough here");
            }
            quiet = System.nanoTime();
            if (!once) {
                waiting--;
                slices++;
                run += p.length;
            } else again++;
            if (!o.why.isEmpty()) {
                if (!once) {
                    undug++;
                    way = null;
                }
                why.merge(o.why, 1, Integer::sum);
                return true;
            }
            if (air.size() > 60000) air.clear();
            for (int[] c : o.goes) {
                d.cells.add(new int[] {c[0], c[1], c[2], c[3], 0});
                air.add(TitanShape.key(c[0], c[1], c[2]));
            }
            for (int[] c : o.puts) {
                d.cells.add(new int[] {c[0], c[1], c[2], 0, c[3]});
                air.remove(TitanShape.key(c[0], c[1], c[2]));
            }
            ores += o.ores;
            laid += o.puts.size() - o.floor;
            blocks += o.goes.size();
            if (!o.goes.isEmpty()) {
                d.all.dug.merge(area(p.foot.x, p.foot.z), o.goes.size(), Integer::sum);
                d.dirty = true;
            }
            if (once) return true;
            Map<Long, Integer> up = d.ramps.dug(p, o);
            if (up != null) {
                d.all.ramps.add(Hole.of(up));
                if (d.all.ramps.size() > 200) d.all.ramps.remove(0);
            }
            int[] c = {
                (int) Math.floor(p.foot.x), (int) Math.floor(p.foot.y), (int) Math.floor(p.foot.z)
            };
            if (way != null && !way.p.isEmpty()) {
                int[] e = way.p.get(way.p.size() - 1);
                if (Math.hypot(e[0] - c[0], e[2] - c[2]) < 4) return true;
            }
            for (Way a : d.all.ways)
                if (a != way && a.wide >= 0.8 * p.wide)
                    for (int[] e : a.p)
                        if (Math.hypot(e[0] - c[0], e[2] - c[2]) < 0.6 * p.wide
                                && Math.abs(e[1] - c[1]) < 0.4 * p.high) {
                            way = null;
                            return true;
                        }
            if (way == null) {
                way = new Way();
                way.wide = p.wide;
                way.high = p.high;
                d.all.ways.add(way);
                if (d.all.ways.size() > 400) d.all.ways.remove(0);
            }
            way.p.add(c);
            d.dirty = true;
            return true;
        }

        private void sends(int n, int at) {
            if (at / 30 != second) {
                second = at / 30;
                tick = 0;
            }
            tick += n;
            full = Math.max(full, tick);
            sent += n;
            if (n > 0) sends++;
        }

        private void tells() {
            TitanEngine.log(
                    String.format(
                            "TUNNEL %s: %.0f blocks of way, %d blocks dug away, %d ore left in the"
                                + " wall, %d laid on the floor%s | %.1f ms in %d ticks, at most"
                                + " %.2f ms and %d blocks in one | %.0f blocks sent a second while"
                                + " it digs, %d in the fullest second",
                            name,
                            run,
                            blocks,
                            ores,
                            laid,
                            why.isEmpty()
                                    ? ""
                                    : ", " + undug + " of " + slices + " slices left undug " + why,
                            ms,
                            ticks,
                            worst,
                            mostInTick,
                            30.0 * sent / Math.max(1, sends),
                            full));
            slices = undug = ores = laid = again = ticks = mostInTick = full = tick = 0;
            blocks = sent = sends = 0;
            run = ms = worst = 0;
            why.clear();
            quiet = 0;
        }
    }

    private static final class Water implements Wet {
        private final World w;
        private int sx = Integer.MIN_VALUE, sy, sz;
        private FluidSection in;

        Water(World w) {
            this.w = w;
        }

        void forget() {
            sx = Integer.MIN_VALUE;
            in = null;
        }

        private FluidSection of(int x, int y, int z) {
            if (sx != x >> 5 || sy != y >> 5 || sz != z >> 5) {
                sx = x >> 5;
                sy = y >> 5;
                sz = z >> 5;
                var r = w.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
                in =
                        r == null || !r.isValid()
                                ? null
                                : r.getStore().getComponent(r, FluidSection.getComponentType());
                if (in != null && in.isEmpty()) in = null;
            }
            return in;
        }

        @Override
        public boolean at(int x, int y, int z) {
            FluidSection f = of(x, y, z);
            return f != null && f.getFluidId(x, y, z) > 0;
        }

        @Override
        public boolean none(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0 >> 5; x <= x1 >> 5; x++)
                for (int y = Math.max(0, y0) >> 5; y <= y1 >> 5; y++)
                    for (int z = z0 >> 5; z <= z1 >> 5; z++)
                        if (of(x << 5, y << 5, z << 5) != null) return false;
            return true;
        }
    }

    private static final Set<Digger> busy = new HashSet<>();

    static boolean busy(World w) {
        Den d = dens.get(w);
        return d != null && (!d.todo.isEmpty() || !d.cells.isEmpty() || d.dirty)
                || busy.stream().anyMatch(q -> q.w == w);
    }

    static void work(World w) {
        Den d = dens.get(w);
        if (d == null) return;
        long t0 = System.nanoTime(),
                most = t0 + (long) (1e6 * BurrowController.rule("all", "boreMs", 2));
        int n = 0;
        Digger who = null;
        double cells = 0;
        while (true) {
            if (d.cells.isEmpty()) {
                if (d.todo.isEmpty() || System.nanoTime() > most) break;
                Object[] a = d.todo.poll();
                Digger g = (Digger) a[0];
                if (who != null && g != who) {
                    d.todo.addFirst(a);
                    break;
                }
                who = g;
                busy.add(g);
                d.owner = g;
                if (!g.digs(d, (Slice) a[1], (Boolean) a[2], most)) {
                    d.todo.addFirst(a);
                    break;
                }
                continue;
            }
            if (who == null) who = d.owner;
            if (cells == 0)
                cells = BurrowController.rule("all", "borePerTick", 130) * Math.max(1, who.s);
            if (n >= cells || (n & 15) == 15 && System.nanoTime() > most) break;
            int[] c = d.cells.poll();
            BlockReleaseQueue.set(w, c[0], c[1], c[2], c[3], c[4], 0, 0, BlockReleaseQueue.SILENT);
            n++;
        }
        long now = System.nanoTime();
        if (who != null) {
            double ms = (now - t0) / 1e6;
            who.ticks++;
            who.ms += ms;
            who.worst = Math.max(who.worst, ms);
            who.mostInTick = Math.max(who.mostInTick, n);
            who.sends(n, (int) ((now - BORN) / 33_333_333L));
        } else if (d.dirty && now - d.saved > 20_000_000_000L) save(w, d);
        busy.removeIf(g -> {
            if (!g.w.isAlive()) return true;
            if (g.w != w
                    || !d.todo.isEmpty()
                    || !d.cells.isEmpty()
                    || now - g.quiet < 3_000_000_000L) return false;
            g.tells();
            return true;
        });
    }

    private TunnelNetwork() {}
}
