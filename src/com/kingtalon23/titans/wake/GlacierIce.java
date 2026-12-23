package com.kingtalon23.titans.wake;

import com.google.gson.Gson;
import com.hypixel.hytale.server.core.universe.world.World;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.core.SafeExecutor;
import com.kingtalon23.titans.core.TitanEngine;
import com.kingtalon23.titans.core.TitanSpawner;
import com.kingtalon23.titans.physics.BlockReleaseQueue;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.world.DesertDunesAdapter;
import com.kingtalon23.titans.world.PlayerClaimTracker;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public final class GlacierIce {

    static final class Mark {
        String who, kind;
        double cx, cz, away;
        int stage;
        boolean done;
        List<int[]> cells = new ArrayList<>();
        List<int[]> thin = new ArrayList<>();
        transient boolean cancel;
    }

    private interface Job {
        int work(World w, int left, long t0, double ms, boolean[] done);
    }

    private static final class Den {
        final Map<String, Mark> beds = new LinkedHashMap<>();
        final List<Mark> scars = new ArrayList<>();
        final ArrayDeque<Job> jobs = new ArrayDeque<>();
        final Map<String, double[]> seen = new HashMap<>();
        long now;
        boolean loaded, dirty;
    }

    private static final Map<World, Den> dens = new ConcurrentHashMap<>();
    private static final Set<World> looked = ConcurrentHashMap.newKeySet();

    private static Den den(World w) {
        return dens.computeIfAbsent(w, q -> new Den());
    }

    private static double n(String key, double d) {
        return SwimmerBody.number("glacier", key, d);
    }

    private static final Map<String, Integer> ids = new HashMap<>();
    private static final Set<String> missing = new TreeSet<>();

    private static int id(String name) {
        return Math.max(0, TitanSpawner.blockId(name, ids, missing));
    }

    static final String THIN = "Rock_Ice_Permafrost",
            WALL = "Rock_Ice_Permafrost",
            GLOW = "Rock_Crystal_Cyan_Block",
            SPARK = "Rock_Crystal_Cyan_Small";

    public static void seen(World w, String who, double x, double z, double reach) {
        Den d = den(w);
        d.seen.put(who, new double[] {x, z, reach, d.now});
    }

    public static void bed(World w, String who, double[] req) {
        Den d = den(w);
        load(w, d);
        if (d.beds.containsKey(who)) return;
        Mark m = new Mark();
        m.who = who;
        m.kind = "bed";
        m.cx = req[0];
        m.cz = req[1];
        d.beds.put(who, m);
        d.dirty = true;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> plan(req))
                .whenCompleteAsync(
                        SafeExecutor.done((plan, err) -> {
                            if (err != null) {
                                TitanEngine.log(
                                        "GLACIER "
                                                + who
                                                + ": its ridge could not be planned: "
                                                + err);
                                d.beds.remove(who);
                                return;
                            }
                            if (m.cancel) return;
                            TitanEngine.log(
                                    String.format(
                                            "GLACIER %s: its ridge and its breath's crack, %d"
                                                    + " places to look at",
                                            who, plan.size()));
                            d.jobs.add(writes(m, plan, req[3]));
                        }),
                        w);
    }

    public static void unbed(World w, String who) {
        Den d = den(w);
        load(w, d);
        Mark m = d.beds.remove(who);
        if (m == null) return;
        m.cancel = true;
        d.dirty = true;
        d.jobs.add(restores(m, d));
        TitanEngine.log(
                "GLACIER " + who + ": its ridge goes, " + m.cells.size() + " blocks put back");
    }

    public static void slabs(World w, String who, double[] req) {
        Den d = den(w);
        load(w, d);
        Mark m = new Mark();
        m.who = who;
        m.kind = "scar";
        m.cx = req[0];
        m.cz = req[1];
        d.scars.add(m);
        d.dirty = true;
        d.jobs.add(tips(m, req));
    }

    static void dug(World w, String who, List<int[]> cells) {
        Den d = den(w);
        load(w, d);
        Mark m = new Mark();
        m.who = who;
        m.kind = "scar";
        for (int[] c : cells) {
            m.cells.add(new int[] {c[0], c[1], c[2], c[3], c.length > 4 ? c[4] : 0, 0, 0});
            m.cx += c[0] + 0.5;
            m.cz += c[2] + 0.5;
        }
        m.cx /= Math.max(1, cells.size());
        m.cz /= Math.max(1, cells.size());
        d.scars.add(m);
        d.dirty = true;
    }

    public static void clear(World w) {
        Den d = den(w);
        load(w, d);
        int n = 0;
        for (Mark m : d.beds.values()) {
            m.cancel = true;
            d.jobs.add(restores(m, d));
            n++;
        }
        d.beds.clear();
        for (Mark m : d.scars)
            if (m.stage < 2) {
                m.stage = 2;
                d.jobs.add(restores(m, d));
                n++;
            }
        d.scars.clear();
        d.dirty = true;
        if (n > 0) TitanEngine.log("GLACIER: cleared, " + n + " ridges and scars put back");
    }

    public static void tick(World w) {
        Den d = dens.get(w);
        if (d == null) {
            if (!looked.add(w) || !Files.exists(file(w))) return;
            d = den(w);
        }
        d.now++;
        load(w, d);
        if (d.now % 30 == 0)
            for (Mark m : new ArrayList<>(d.scars)) {
                if (m.stage >= 2) {
                    d.scars.remove(m);
                    continue;
                }
                double[] s = d.seen.get(m.who);
                boolean near =
                        s != null
                                && d.now - s[3] < 60
                                && Math.hypot(s[0] - m.cx, s[1] - m.cz) < s[2] + 40;
                if (near) {
                    if (m.away > 0) {
                        m.away = 0;
                        d.dirty = true;
                    }
                    continue;
                }
                m.away += 1;
                if (m.stage == 0 && m.away > n("refreeze", 420)) {
                    m.stage = 1;
                    m.away = 0;
                    d.jobs.add(thins(m));
                    d.dirty = true;
                    TitanEngine.log(
                            String.format(
                                    "GLACIER %s: the ice it broke at %.0f %.0f freezes over thinly",
                                    m.who, m.cx, m.cz));
                } else if (m.stage == 1 && m.away > n("refreezeFull", 300)) {
                    m.stage = 2;
                    d.jobs.add(restores(m, d));
                    d.dirty = true;
                    TitanEngine.log(
                            String.format(
                                    "GLACIER %s: the ice at %.0f %.0f is whole again",
                                    m.who, m.cx, m.cz));
                } else if (d.now % 1800 == 0) d.dirty = true;
            }
        long t0 = System.nanoTime();
        int per = (int) n("icePerTick", 300), done = 0;
        double ms = n("iceMs", 2);
        boolean[] fin = new boolean[1];
        while (!d.jobs.isEmpty() && done < per && (System.nanoTime() - t0) / 1e6 < ms) {
            fin[0] = false;
            done += d.jobs.peek().work(w, per - done, t0, ms, fin);
            if (fin[0]) {
                d.jobs.poll();
                d.dirty = true;
            }
        }
        if (d.dirty && d.now % 60 == 0) {
            d.dirty = false;
            write(w, d);
        }
    }

    private static final int RIDGE = 0, CARVE = 1, LINE = 2, FLOOR = 3, STAR = 4, OVER = 5;
    private static final String[] BLOCKS = {
        "Soil_Snow", "Rock_Ice", "Rock_Ice_Permafrost", GLOW, SPARK
    };

    static List<int[]> plan(double[] req) {
        double px = req[0],
                pz = req[1],
                yaw = req[2],
                front = req[4],
                tail = req[5],
                va = req[6],
                vl = req[7],
                s = req[9],
                k = s / 0.8;
        double sn = Math.sin(yaw), cs = Math.cos(yaw);
        Random r = new Random((long) req[10] * 31 + 5);
        Map<Long, Map<Integer, int[]>> cols = new HashMap<>();
        java.util.function.BiFunction<Double, Double, long[]> at =
                (a, l) ->
                        new long[] {
                            (long) Math.floor(px + sn * a + cs * l),
                            (long) Math.floor(pz + cs * a - sn * l)
                        };
        double a0 = tail * 0.5, a1 = front - 24 * s;
        for (double a = a1; a > a0; a -= (1.3 + r.nextDouble() * 1.4) * k) {
            double t = (a - a0) / (a1 - a0),
                    env = Math.pow(Math.max(0, Math.sin(Math.PI * Math.min(1, t * 1.2))), 0.6);
            double
                    cl =
                            vl * 0.6
                                    + 2.2 * k * Math.sin(a / (37 * k))
                                    + 1.2 * k * Math.sin(a / (13 * k)),
                    w = (3 + 7 * env) * k;
            double L = (4 + r.nextDouble() * 7 * (0.5 + env)) * k,
                    T = (1.6 + r.nextDouble() * 2) * k,
                    Wd = (3 + r.nextDouble() * 5) * k;
            double side = r.nextBoolean() ? 1 : -1, off = side * r.nextDouble() * w;
            double turn = Math.PI / 2 + r.nextGaussian() * 0.5,
                    tilt = Math.toRadians(20 + r.nextDouble() * 50) * -side;
            double cy = -1.5 + env * (1.5 + r.nextDouble() * 8) * k * (1 - Math.abs(off) / (w + 1));
            Quaterniond q = new Quaterniond().rotateY(turn).rotateX(tilt);
            Vector3d c = new Vector3d(cl + off, cy, a), p = new Vector3d();
            for (double u = -L / 2; u <= L / 2; u += 0.5)
                for (double v = -T / 2; v <= T / 2; v += 0.5)
                    for (double e = -Wd / 2; e <= Wd / 2; e += 0.5) {
                        q.transform(p.set(e, v, u)).add(c);
                        int y = (int) Math.floor(p.y);
                        if (y < -2) continue;
                        long[] xz = at.apply(p.z, p.x);
                        int b =
                                v > T / 2 - 0.6
                                        ? (hash(xz[0] * 7 + xz[1] * 13) < 0.75 ? 0 : 1)
                                        : v < -T / 2 + 0.6 ? 2 : 1;
                        Map<Integer, int[]> col =
                                cols.computeIfAbsent(
                                        xz[0] << 32 ^ xz[1] & 0xffffffffL, z -> new HashMap<>());
                        int[] old = col.get(y);
                        if (old == null || old[0] == 0 && b != 0)
                            col.put(y, new int[] {b, y < 0 ? OVER : RIDGE});
                    }
            if (env > 0.3 && r.nextDouble() < 0.06) {
                int sd = r.nextBoolean() ? 1 : -1;
                double ang = 0.3 + 0.9 * r.nextDouble(),
                        len = (6 + 14 * r.nextDouble()) * k,
                        fz = r.nextDouble() < 0.5 ? 0.5 : -0.5;
                for (double rr = w; rr < w + len; rr += 0.5) {
                    long[] xz = at.apply(a + Math.sin(ang) * rr * fz, cl + sd * Math.cos(ang) * rr);
                    cols.computeIfAbsent(xz[0] << 32 ^ xz[1] & 0xffffffffL, z -> new HashMap<>())
                            .putIfAbsent(-1, new int[] {2, STAR});
                }
            }
        }
        double L = 7 * k, top = 10 * k;
        int deep = (int) Math.round(12 * k);
        for (double e = -L - 2.5; e <= L + 2.5; e += 0.5)
            for (double u = -5 * k; u <= 5 * k; u += 0.5) {
                double f = e / L,
                        wid = 2.4 * k * Math.sqrt(Math.max(0, 1 - f * f)),
                        dd = Math.abs(u) - 0.15 * Math.sin(e * 0.9);
                long[] xz = at.apply(va + u, vl + e);
                Map<Integer, int[]> col =
                        cols.computeIfAbsent(
                                xz[0] << 32 ^ xz[1] & 0xffffffffL, z -> new HashMap<>());
                if (Math.abs(f) <= 1 && dd < wid) {
                    for (int y = (int) top; y >= -deep; y--)
                        col.put(
                                y,
                                y == -deep
                                        ? new int[] {3, FLOOR}
                                        : y >= 0 ? new int[] {0, CARVE} : new int[] {0, CARVE});
                    if (hash(xz[0] * 31 + xz[1]) < 0.35) col.put(-deep + 1, new int[] {4, RIDGE});
                } else if (Math.abs(f) <= 1.2 && dd < wid + 1.3) {
                    for (int y = -1; y >= -deep; y--)
                        if (!col.containsKey(y) || col.get(y)[1] != CARVE && col.get(y)[1] != FLOOR)
                            col.put(y, new int[] {2, LINE});
                    for (int y = 0; y <= top; y++) {
                        int[] o = col.get(y);
                        if (o != null && o[1] == RIDGE) o[0] = 2;
                    }
                }
            }
        for (int i = 0; i < 9; i++) {
            double ang = i * 2 * Math.PI / 9 + hash(i * 41L), len = (7 + 9 * hash(i * 43L)) * k;
            for (double rr = 4 * k; rr < len; rr += 0.5) {
                long[] xz = at.apply(va + Math.sin(ang) * rr, vl + Math.cos(ang) * rr * 1.6);
                cols.computeIfAbsent(xz[0] << 32 ^ xz[1] & 0xffffffffL, z -> new HashMap<>())
                        .putIfAbsent(-1, new int[] {2, STAR});
            }
        }
        List<int[]> out = new ArrayList<>();
        for (var e : cols.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            List<Integer> ys = new ArrayList<>(e.getValue().keySet());
            ys.sort(null);
            for (int y : ys) {
                int[] v = e.getValue().get(y);
                if (v[1] != CARVE) out.add(new int[] {x, z, y, v[0], v[1]});
            }
            for (int i = ys.size() - 1; i >= 0; i--) {
                int[] v = e.getValue().get(ys.get(i));
                if (v[1] == CARVE) out.add(new int[] {x, z, ys.get(i), v[0], v[1]});
            }
        }
        out.sort((p, q) ->
                p[0] != q[0]
                        ? Integer.compare(p[0], q[0])
                        : p[1] != q[1]
                                ? Integer.compare(p[1], q[1])
                                : Integer.compare(p[4] == CARVE ? 0 : 1, q[4] == CARVE ? 0 : 1));
        return out;
    }

    private static double hash(long s) {
        s = (s ^ (s >>> 33)) * 0xff51afd7ed558ccdL;
        s = (s ^ (s >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return ((s ^ (s >>> 33)) >>> 11) * 0x1.0p-53;
    }

    private static Job writes(Mark m, List<int[]> plan, double level) {
        return new Job() {
            int i;
            long col = Long.MIN_VALUE;
            int top;
            boolean skip;
            final Map<Long, Integer> tops = new HashMap<>();

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                if (m.cancel) {
                    fin[0] = true;
                    return 1;
                }
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                DesertDunesAdapter ice = new DesertDunesAdapter(w, true);
                BurrowController.Put made = PlayerClaimTracker.put(w);
                int n = 0, reads = 0;
                while (i < plan.size()
                        && n < left
                        && reads < 4000
                        && (System.nanoTime() - t0) / 1e6 < ms) {
                    int[] p = plan.get(i);
                    long c = (long) p[0] << 32 ^ p[1] & 0xffffffffL;
                    if (c != col) {
                        col = c;
                        reads += 40;
                        boolean[] icy = new boolean[1];
                        double t = ice.top(p[0], p[1], (int) Math.floor(level), icy);
                        skip =
                                Double.isNaN(t)
                                        || !icy[0]
                                        || Math.abs(t - level) > n("ridgeUneven", 12)
                                        || PlayerClaimTracker.lives(
                                                        w, p[0], p[1], n("wakeKeeps", 12))
                                                != null;
                        top = (int) t;
                    }
                    i++;
                    if (skip) continue;
                    int y = top + p[2];
                    String b = BLOCKS[p[3]];
                    boolean ok =
                            switch (p[4]) {
                                case RIDGE ->
                                        put(w, eye, made, m, p[0], y, p[1], id(b), true, false);
                                case CARVE -> put(w, eye, made, m, p[0], y, p[1], 0, false, true);
                                case LINE, FLOOR, STAR, OVER ->
                                        put(w, eye, made, m, p[0], y, p[1], id(b), false, true);
                                default -> false;
                            };
                    if (ok) n++;
                }
                if (i >= plan.size()) {
                    m.done = true;
                    fin[0] = true;
                    TitanEngine.log(
                            "GLACIER "
                                    + m.who
                                    + ": its ridge is there, "
                                    + m.cells.size()
                                    + " blocks");
                }
                return Math.max(1, n);
            }
        };
    }

    private static boolean put(
            World w,
            SleepingTitanManager.Eye eye,
            BurrowController.Put made,
            Mark m,
            int x,
            int y,
            int z,
            int want,
            boolean air,
            boolean ice) {
        if (!eye.at(x, y, z)) return false;
        int now = eye.blocks.get(x, y, z);
        if (now == want || air && now != 0 || ice && DesertDunesAdapter.of(now, true) != 1)
            return false;
        if (eye.blocks.getFiller(x, y, z) != 0
                || eye.extra(x, y, z)
                || now != 0 && made.at(x, y, z, now)) return false;
        int rot = eye.blocks.getRotationIndex(x, y, z);
        if (!BlockReleaseQueue.set(w, x, y, z, now, want, 0, 0, BlockReleaseQueue.SILENT | 8))
            return false;
        m.cells.add(new int[] {x, y, z, now, rot, want, 0});
        return true;
    }

    private static Job restores(Mark m, Den d) {
        Set<Long> thin = new HashSet<>();
        for (int[] t : m.thin) thin.add(TitanShape.key(t[0], t[1], t[2]));
        int thinId = id(THIN);
        return new Job() {
            int i = m.cells.size() - 1, n0;

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                int n = 0;
                while (i >= 0 && n < left && (System.nanoTime() - t0) / 1e6 < ms) {
                    int[] c = m.cells.get(i);
                    if (!eye.at(c[0], c[1], c[2])) {
                        if (++n0 > 200) i--;
                        return Math.max(1, n);
                    }
                    int now = eye.blocks.get(c[0], c[1], c[2]);
                    boolean frozen = now == thinId && thin.remove(TitanShape.key(c[0], c[1], c[2]));
                    if ((now == c[5] || frozen)
                            && (now != c[3]
                                    || eye.blocks.getRotationIndex(c[0], c[1], c[2]) != c[4])) {
                        BlockReleaseQueue.set(
                                w,
                                c[0],
                                c[1],
                                c[2],
                                now,
                                c[3],
                                c[4],
                                0,
                                BlockReleaseQueue.SILENT | 8);
                        n++;
                    }
                    i--;
                }
                if (i < 0) {
                    fin[0] = true;
                    d.dirty = true;
                }
                return Math.max(1, n);
            }
        };
    }

    private static Job thins(Mark m) {
        Map<Long, int[]> high = new HashMap<>();
        for (int[] c : m.cells)
            if (c[3] != 0 && c[5] == 0) {
                long k = (long) c[0] << 32 ^ c[2] & 0xffffffffL;
                int[] h = high.get(k);
                if (h == null || c[1] > h[1]) high.put(k, new int[] {c[0], c[1], c[2]});
            }
        List<int[]> todo = new ArrayList<>(high.values());
        int thinId = id(THIN);
        return new Job() {
            int i;

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                int n = 0;
                while (i < todo.size() && n < left && (System.nanoTime() - t0) / 1e6 < ms) {
                    int[] c = todo.get(i++);
                    if (!eye.at(c[0], c[1], c[2]) || eye.blocks.get(c[0], c[1], c[2]) != 0)
                        continue;
                    if (BlockReleaseQueue.set(
                            w, c[0], c[1], c[2], 0, thinId, 0, 0, BlockReleaseQueue.SILENT | 8)) {
                        m.thin.add(c);
                        n++;
                    }
                }
                if (i >= todo.size()) fin[0] = true;
                return Math.max(1, n);
            }
        };
    }

    private static Job tips(Mark m, double[] req) {
        double hx = req[0], hz = req[1], R = req[2], level = req[3];
        Random r = new Random((long) req[4] * 13 + 1);
        int ring = (int) Math.ceil(n("slabRing", 9));
        List<double[]> seeds = new ArrayList<>();
        int count = Math.max(8, (int) (2 * Math.PI * (R + ring / 2.0) / n("slabEvery", 6)));
        for (int i = 0; i < count; i++) {
            double a = (i + 0.3 * r.nextDouble()) * 2 * Math.PI / count,
                    d = R + 1 + r.nextDouble() * (ring - 1);
            seeds.add(new double[] {hx + Math.sin(a) * d, hz + Math.cos(a) * d});
        }
        Map<Integer, List<int[]>> patch = new HashMap<>();
        for (int x = (int) Math.floor(hx - R - ring - 1); x <= hx + R + ring + 1; x++)
            for (int z = (int) Math.floor(hz - R - ring - 1); z <= hz + R + ring + 1; z++) {
                double d = Math.hypot(x + 0.5 - hx, z + 0.5 - hz);
                if (d < R + 0.5 || d > R + ring) continue;
                int best = -1;
                double bd = 1e9;
                for (int i = 0; i < seeds.size(); i++) {
                    double e = Math.hypot(seeds.get(i)[0] - x - 0.5, seeds.get(i)[1] - z - 0.5);
                    if (e < bd) {
                        bd = e;
                        best = i;
                    }
                }
                patch.computeIfAbsent(best, q -> new ArrayList<>()).add(new int[] {x, z});
            }
        List<List<int[]>> slabs = new ArrayList<>(patch.values());
        return new Job() {
            int i;

            @Override
            public int work(World w, int left, long t0, double ms, boolean[] fin) {
                SleepingTitanManager.Eye eye = new SleepingTitanManager.Eye(w);
                DesertDunesAdapter ice = new DesertDunesAdapter(w, true);
                BurrowController.Put made = PlayerClaimTracker.put(w);
                int n = 0;
                while (i < slabs.size() && n < left && (System.nanoTime() - t0) / 1e6 < ms) {
                    List<int[]> cols = slabs.get(i++);
                    if (cols.size() < 6 || r.nextDouble() < 0.2) continue;
                    int thick = 3 + r.nextInt(3);
                    List<int[]> cells = new ArrayList<>();
                    double mx = 0, mz = 0;
                    for (int[] c : cols) {
                        if (PlayerClaimTracker.lives(w, c[0], c[1], n("wakeKeeps", 12)) != null) {
                            cells.clear();
                            break;
                        }
                        boolean[] icy = new boolean[1];
                        double t = ice.top(c[0], c[1], (int) Math.floor(level), icy);
                        if (Double.isNaN(t) || !icy[0] || Math.abs(t - level) > 8) continue;
                        for (int y = (int) t - 1; y >= (int) t - thick; y--) {
                            if (!eye.at(c[0], y, c[1])) continue;
                            int id = eye.blocks.get(c[0], y, c[1]);
                            if (DesertDunesAdapter.of(id, true) != 1
                                    || eye.blocks.getFiller(c[0], y, c[1]) != 0
                                    || eye.extra(c[0], y, c[1])
                                    || made.at(c[0], y, c[1], id)) continue;
                            cells.add(
                                    new int[] {
                                        c[0],
                                        y,
                                        c[1],
                                        id,
                                        eye.blocks.getRotationIndex(c[0], y, c[1])
                                    });
                        }
                        mx += c[0] + 0.5;
                        mz += c[1] + 0.5;
                    }
                    if (cells.isEmpty()) continue;
                    mx /= cols.size();
                    mz /= cols.size();
                    double ox = mx - hx, oz = mz - hz, ol = Math.max(1e-6, Math.hypot(ox, oz));
                    ox /= ol;
                    oz /= ol;
                    double far = -1e9, low = 1e9;
                    for (int[] c : cells) {
                        far = Math.max(far, (c[0] + 0.5 - mx) * ox + (c[2] + 0.5 - mz) * oz);
                        low = Math.min(low, c[1]);
                    }
                    Quaterniond rot =
                            new Quaterniond()
                                    .rotateAxis(
                                            -Math.toRadians(20 + 40 * r.nextDouble()), -oz, 0, ox);
                    Vector3d piv = new Vector3d(mx + ox * far, low, mz + oz * far),
                            p = new Vector3d();
                    for (int[] c : cells)
                        if (put(w, eye, made, m, c[0], c[1], c[2], 0, false, true)) n++;
                    Map<Long, int[]> to = new LinkedHashMap<>();
                    for (int[] c : cells)
                        for (double dx = 0.25; dx < 1; dx += 0.5)
                            for (double dy = 0.25; dy < 1; dy += 0.5)
                                for (double dz = 0.25; dz < 1; dz += 0.5) {
                                    p.set(c[0] + dx, c[1] + dy, c[2] + dz).sub(piv);
                                    rot.transform(p);
                                    p.add(piv);
                                    to.putIfAbsent(
                                            TitanShape.key(
                                                    (int) Math.floor(p.x),
                                                    (int) Math.floor(p.y),
                                                    (int) Math.floor(p.z)),
                                            c);
                                }
                    for (var e : to.entrySet())
                        if (put(
                                w,
                                eye,
                                made,
                                m,
                                TitanShape.kx(e.getKey()),
                                TitanShape.ky(e.getKey()),
                                TitanShape.kz(e.getKey()),
                                e.getValue()[3],
                                true,
                                false)) n++;
                }
                if (i >= slabs.size()) {
                    fin[0] = true;
                    TitanEngine.log(
                            "GLACIER "
                                    + m.who
                                    + ": the ice round where it broke out tips up in slabs, "
                                    + m.cells.size()
                                    + " blocks");
                }
                return Math.max(1, n);
            }
        };
    }

    private static final class Saved {
        List<Mark> beds = new ArrayList<>(), scars = new ArrayList<>();
    }

    private static Path file(World w) {
        return w.getSavePath().resolve("titans-glacier.json");
    }

    private static void write(World w, Den d) {
        try {
            Saved s = new Saved();
            s.beds.addAll(d.beds.values());
            for (Mark m : d.scars) if (m.stage < 2) s.scars.add(m);
            Path f = file(w);
            if (s.beds.isEmpty() && s.scars.isEmpty()) {
                Files.deleteIfExists(f);
                return;
            }
            Path t = f.resolveSibling(f.getFileName() + ".new");
            Files.writeString(t, new Gson().toJson(s));
            try {
                Files.move(
                        t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            TitanEngine.log("GLACIER: could not write " + file(w) + ": " + e);
        }
    }

    private static void load(World w, Den d) {
        if (d.loaded) return;
        d.loaded = true;
        try {
            if (!Files.exists(file(w))) return;
            Saved s = new Gson().fromJson(Files.readString(file(w)), Saved.class);
            if (s == null) return;
            int half = 0;
            for (Mark m : s.beds) {
                if (m.done) d.beds.put(m.who, m);
                else {
                    half++;
                    d.jobs.add(restores(m, d));
                }
            }
            for (Mark m : s.scars) {
                d.scars.add(m);
                if (m.stage == 2) d.jobs.add(restores(m, d));
            }
            TitanEngine.log(
                    String.format(
                            "GLACIER: %d ridges and %d scars in the ice from before the last"
                                    + " stop%s",
                            d.beds.size(),
                            d.scars.size(),
                            half > 0 ? ", " + half + " half-written ridges taken back" : ""));
        } catch (Exception e) {
            TitanEngine.log("GLACIER: could not read " + file(w) + ": " + e);
        }
    }

    public static void stop() {
        for (Map.Entry<World, Den> e : dens.entrySet()) write(e.getKey(), e.getValue());
    }

    private GlacierIce() {}
}
