package com.kingtalon23.titans.wake;

import com.google.gson.JsonObject;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.shape.OreDistribution;
import com.kingtalon23.titans.shape.TitanShape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

public final class UndergroundChamber {
    public static final String CAGE_BLOCK = "Metal_Goblin_Iron";
    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    private static final int[] GROWS = {5, 7, 0, 8, 4, 6};

    final TitanShape g;
    public final TitanShape.Part part;
    public final Set<Long> air = new HashSet<>();
    public final Set<Long> thin = new HashSet<>();
    String where = "nowhere";
    int wide, high, wanted, wall, crystals;
    private final Set<Long> foot = new HashSet<>();
    private int[] mid;
    private double[] out;

    public record Way(String name, double x, double y, double z) {}

    public static final List<Way> WAYS =
            List.of(
                    new Way("chest", 0, -0.1, 1),
                    new Way("back", 0, 0.1, -1),
                    new Way("left side", 1, 0, 0.1),
                    new Way("right side", -1, 0, 0.1),
                    new Way("under the neck", 0, 0.5, 0.85));

    private UndergroundChamber(TitanShape g, TitanShape.Part part) {
        this.g = g;
        this.part = part;
    }

    static JsonObject rules() {
        return OreDistribution.table().getAsJsonObject("room");
    }

    @Nullable
    public static UndergroundChamber plan(
            TitanShape g, TitanShape.Part part, int yFrom, int yTo, int core) {
        JsonObject all = rules(), my = all == null ? null : all.getAsJsonObject(g.cls);
        if (my == null) return null;
        UndergroundChamber c = new UndergroundChamber(g, part);
        c.wanted = my.get("wide").getAsInt();
        int wall = my.get("wall").getAsInt();
        Map<Long, Integer> deep = c.depths();
        for (int heart = core; heart >= 1; heart--)
            for (double whole : new double[] {1, 0.75, 0.5})
                for (int w = Math.max(c.wanted, heart + 2); w >= heart + 2; w--)
                    for (c.wall = wall; c.wall >= 2; c.wall--) {
                        int h =
                                Math.max(
                                        heart + 2,
                                        (int)
                                                Math.round(
                                                        my.get("high").getAsDouble()
                                                                * w
                                                                / c.wanted));
                        if (c.fit(
                                deep, heart, w, h, yFrom, yTo, my.get("way").getAsDouble(), whole))
                            return c;
                    }
        return null;
    }

    private Map<Long, Integer> depths() {
        Set<Long> joint = new HashSet<>();
        for (TitanShape.Part q : g.parts)
            for (Set<Long> s : List.of(q.neck, q.ball))
                for (long k : s)
                    for (int i = 0; i < 27; i++)
                        joint.add(
                                TitanShape.key(
                                        TitanShape.kx(k) + i % 3 - 1,
                                        TitanShape.ky(k) + i / 3 % 3 - 1,
                                        TitanShape.kz(k) + i / 9 - 1));
        Map<Long, Integer> d = new HashMap<>(part.vox.size() * 2);
        ArrayDeque<Long> todo = new ArrayDeque<>();
        for (long k : part.vox.keySet()) {
            for (int i = 0; i < 27; i++)
                if (!part.vox.containsKey(
                        TitanShape.key(
                                TitanShape.kx(k) + i % 3 - 1,
                                TitanShape.ky(k) + i / 3 % 3 - 1,
                                TitanShape.kz(k) + i / 9 - 1))) {
                    d.put(k, 1);
                    todo.add(k);
                    break;
                }
        }
        while (!todo.isEmpty()) {
            long k = todo.poll();
            int n = d.get(k) + 1;
            for (int i = 0; i < 27; i++) {
                long o =
                        TitanShape.key(
                                TitanShape.kx(k) + i % 3 - 1,
                                TitanShape.ky(k) + i / 3 % 3 - 1,
                                TitanShape.kz(k) + i / 9 - 1);
                if (!part.vox.containsKey(o) || d.getOrDefault(o, 1 << 20) <= n) continue;
                d.put(o, n);
                todo.add(o);
            }
        }
        for (long k : joint) if (d.containsKey(k)) d.put(k, 0);
        return d;
    }

    private boolean fit(
            Map<Long, Integer> deep,
            int heart,
            int w,
            int h,
            int yFrom,
            int yTo,
            double way,
            double whole) {
        Random r = new Random(g.seed * 0x9E3779B97F4A7C15L + 77);
        TitanShape.Noise noise = new TitanShape.Noise(TitanShape.Noise.mix(g.seed * 131 + 5));
        double half = heart % 2 == 1 ? 0.5 : 0,
                rx = w / 2.0,
                ry = h / 2.0,
                rz = w / 2.0,
                lump = Math.min(0.2, 0.03 * Math.max(0, w - 4));
        double longer = 1 + (r.nextDouble() - 0.5) * 0.25;
        if (w >= 7) {
            rx = Math.max(heart / 2.0 + 1, rx * longer);
            rz = Math.max(heart / 2.0 + 1, rz / longer);
        }
        int R = (int) Math.ceil(Math.max(rx, Math.max(ry, rz))) + 1, a = heart / 2;
        List<int[]> room = new ArrayList<>();
        Set<Long> core = new HashSet<>();
        for (int i = 0; i < heart * heart * heart; i++)
            core.add(TitanShape.key(i % heart - a, i / heart % heart - a, i / heart / heart - a));
        for (int x = -R; x <= R; x++)
            for (int y = -R; y <= R; y++)
                for (int z = -R; z <= R; z++) {
                    double px = Math.abs(x + 0.5 - half) / rx,
                            py = Math.abs(y + 0.5 - half) / ry,
                            pz = Math.abs(z + 0.5 - half) / rz;
                    double q =
                            Math.cbrt(
                                            Math.cbrt(
                                                    px * px * px * px * px * px * px * px * px
                                                            + py * py * py * py * py * py * py * py
                                                                    * py
                                                            + pz * pz * pz * pz * pz * pz * pz * pz
                                                                    * pz))
                                    + lump
                                            * noise.value(x * 0.31 + 9, y * 0.31, z * 0.31 - 4)
                                            * (w >= 7 ? 1 : 0);
                    boolean near =
                            x >= -a - 1
                                    && x <= heart - a
                                    && y >= -a - 1
                                    && y <= heart - a
                                    && z >= -a - 1
                                    && z <= heart - a;
                    if (Math.abs(x + 0.5 - half) > w / 2.0
                            || Math.abs(z + 0.5 - half) > w / 2.0
                            || Math.abs(y + 0.5 - half) > h / 2.0) continue;
                    if (near && w > 3 ? corners(x, y, z, a, heart) < 3 || q < 1 : near || q < 1)
                        room.add(new int[] {x, y, z});
                }
        int need = wall + (whole < 1 ? a - 1 : a);
        List<Long> at = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : deep.entrySet()) {
            int x = TitanShape.kx(e.getKey()), y = TitanShape.ky(e.getKey());
            if (e.getValue() > need && Math.abs(x) <= 2 + w / 4 && y >= yTo - h / 2 && y <= yFrom)
                at.add(e.getKey());
        }
        double want = (yFrom + yTo) / 2.0;
        double high = want + (r.nextDouble() - 0.5) * 0.4 * (yFrom - yTo);
        Map<Long, Double> worth = new HashMap<>();
        for (long k : at)
            worth.put(
                    k,
                    deep.get(k)
                            - 0.7 * Math.abs(TitanShape.kx(k))
                            - 0.25 * Math.abs(TitanShape.ky(k) - high));
        at.sort((p, q) -> {
            int c = Double.compare(worth.get(q), worth.get(p));
            return c != 0 ? c : Long.compare(p, q);
        });
        for (int tries = 0; tries < at.size() && tries < 4000; tries++) {
            long c = at.get(tries);
            int cx = TitanShape.kx(c), cy = TitanShape.ky(c), cz = TitanShape.kz(c);
            boolean ok = true;
            Set<Long> fits = new HashSet<>();
            int miss = 0, may = (int) ((1 - whole) * (room.size() - core.size()));
            for (int[] v : room) {
                if (deep.getOrDefault(TitanShape.key(cx + v[0], cy + v[1], cz + v[2]), 0) > wall)
                    fits.add(TitanShape.key(v[0], v[1], v[2]));
                else if (core.contains(TitanShape.key(v[0], v[1], v[2])) || ++miss > may) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            if (miss > 0) fits = TitanShape.largest(fits);
            mid = new int[] {cx, cy, cz};
            wide = w;
            this.high = h;
            int lowest = Integer.MAX_VALUE, left = 1 << 20, right = -left;
            for (int[] v : room) {
                long k = TitanShape.key(cx + v[0], cy + v[1], cz + v[2]);
                if (!fits.contains(TitanShape.key(v[0], v[1], v[2]))) continue;
                if (!core.contains(TitanShape.key(v[0], v[1], v[2]))) air.add(k);
                lowest = Math.min(lowest, cy + v[1]);
                left = Math.min(left, v[0]);
                right = Math.max(right, v[0]);
            }
            for (long k : core)
                part.vox.put(
                        TitanShape.key(
                                cx + TitanShape.kx(k),
                                cy + TitanShape.ky(k),
                                cz + TitanShape.kz(k)),
                        TitanShape.HEART);
            wide = right - left + 1;
            g.heartSize = heart;
            int lean = heart >= 5 ? 1 : 0;
            for (int x = -a + lean; x < heart - a - lean; x++)
                for (int z = -a + lean; z < heart - a - lean; z++)
                    for (int y = cy - a - 1; y >= lowest; y--)
                        foot.add(TitanShape.key(cx + x, y, cz + z));
            air.removeAll(foot);
            wayIn(deep, r, way);
            return true;
        }
        return false;
    }

    private static int corners(int x, int y, int z, int a, int n) {
        return (x == -a - 1 || x == n - a ? 1 : 0)
                + (y == -a - 1 || y == n - a ? 1 : 0)
                + (z == -a - 1 || z == n - a ? 1 : 0);
    }

    private void wayIn(Map<Long, Integer> deep, Random r, double radius) {
        List<Way> ways = new ArrayList<>(g.ways());
        Collections.shuffle(ways, r);
        Map<Long, TitanShape.Part> other = new HashMap<>();
        for (TitanShape.Part q : g.parts)
            if (q != part) for (long k : q.vox.keySet()) other.put(k, q);
        double[] best = null;
        String name = "";
        double least = 1e9;
        for (int round = 0; round < 3 && best == null; round++)
            for (Way w : ways) {
                for (int t = 0; t < 14 && best == null; t++) {
                    double loose = 0.12 + 0.25 * round + 0.02 * t,
                            x = w.x + (r.nextDouble() - 0.5) * 2 * loose,
                            y = w.y + (r.nextDouble() - 0.5) * 2 * loose,
                            z = w.z + (r.nextDouble() - 0.5) * 2 * loose,
                            l = Math.sqrt(x * x + y * y + z * z);
                    double[] d = {x / l, y / l, z / l};
                    double len = through(deep, other, d, radius);
                    if (len > 0) {
                        best = d;
                        name = w.name;
                        least = len;
                    }
                }
                if (best != null) break;
            }
        if (best == null) return;
        out = best;
        where = name;
        int R = (int) Math.ceil(least) + 2;
        for (int x = -R; x <= R; x++)
            for (int y = -R; y <= R; y++)
                for (int z = -R; z <= R; z++) {
                    double along = x * best[0] + y * best[1] + z * best[2];
                    if (along < 0) continue;
                    double off = Math.sqrt(Math.max(0, x * x + y * y + z * z - along * along));
                    long k = TitanShape.key(mid[0] + x, mid[1] + y, mid[2] + z);
                    Integer n = deep.get(k);
                    if (n == null
                            || n == 0
                            || off > radius + 0.5
                            || air.contains(k)
                            || foot.contains(k)
                            || part.vox.get(k) == TitanShape.HEART) continue;
                    if (n > wall) {
                        if (off <= radius) air.add(k);
                    } else if (along > least * 0.4) thin.add(k);
                }
        thin.removeIf(k -> {
            double x = TitanShape.kx(k) - mid[0],
                    y = TitanShape.ky(k) - mid[1],
                    z = TitanShape.kz(k) - mid[2];
            return x * best(0) + y * best(1) + z * best(2) < 0;
        });
        closer(radius);
    }

    private void closer(double radius) {
        Map<Long, Integer> left = new HashMap<>();
        ArrayDeque<Long> todo = new ArrayDeque<>();
        for (long k : thin)
            for (int[] d : N6)
                if (!part.vox.containsKey(
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]))) {
                    left.put(k, 1);
                    todo.add(k);
                    break;
                }
        while (!todo.isEmpty()) {
            long k = todo.poll();
            for (int[] d : N6) {
                long o =
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]);
                if (thin.contains(o) && !left.containsKey(o)) {
                    left.put(o, left.get(k) + 1);
                    todo.add(o);
                }
            }
        }
        for (long k : air)
            for (int[] d : N6)
                if (thin.contains(
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]))) {
                    todo.add(k);
                    break;
                }
        while (!todo.isEmpty()) {
            long k = todo.poll();
            for (int[] d : N6) {
                long o =
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]);
                if (!thin.contains(o) || left.getOrDefault(o, 9) <= 3) continue;
                double x = TitanShape.kx(o) - mid[0],
                        y = TitanShape.ky(o) - mid[1],
                        z = TitanShape.kz(o) - mid[2],
                        t = x * out[0] + y * out[1] + z * out[2];
                if (x * x + y * y + z * z - t * t > radius * radius || rim(o)) continue;
                thin.remove(o);
                air.add(o);
                todo.add(o);
            }
        }
    }

    private boolean rim(long k) {
        for (int[] d : N6)
            for (int n = 1; n <= 2; n++)
                if (!part.vox.containsKey(
                        TitanShape.key(
                                TitanShape.kx(k) + d[0] * n,
                                TitanShape.ky(k) + d[1] * n,
                                TitanShape.kz(k) + d[2] * n))) return true;
        return false;
    }

    private double best(int i) {
        return out[i];
    }

    private double through(
            Map<Long, Integer> deep, Map<Long, TitanShape.Part> other, double[] d, double radius) {
        double end = 0;
        for (double t = 0; t < 200; t += 0.5) {
            long k =
                    TitanShape.key(
                            (int) Math.floor(mid[0] + 0.5 + d[0] * t),
                            (int) Math.floor(mid[1] + 0.5 + d[1] * t),
                            (int) Math.floor(mid[2] + 0.5 + d[2] * t));
            if (part.vox.containsKey(k)) {
                if (deep.get(k) == 0) return 0;
                if (end > 0 && t > end + 1) return 0;
                end = t;
            } else if (t > end + 5) break;
        }
        int R = (int) Math.ceil(radius) + 1;
        for (double t = end * 0.5; t < end + 6; t++)
            for (int i = -R; i <= R; i++)
                for (int j = -R; j <= R; j++)
                    for (int l = -R; l <= R; l++) {
                        long k =
                                TitanShape.key(
                                        (int) Math.floor(mid[0] + 0.5 + d[0] * t) + i,
                                        (int) Math.floor(mid[1] + 0.5 + d[1] * t) + j,
                                        (int) Math.floor(mid[2] + 0.5 + d[2] * t) + l);
                        if (other.containsKey(k) || t < end && deep.getOrDefault(k, 1) == 0)
                            return 0;
                    }
        return end + 0.5;
    }

    public static String crystal(String cls, String size) {
        String d = TitanHealthConfig.size(cls).drop();
        return "Rock_Crystal_" + d.substring(d.lastIndexOf('_') + 1) + "_" + size;
    }

    public void carve() {
        Random r = new Random(g.seed * 6007 + 41);
        for (long k : foot) part.vox.put(k, TitanShape.CORE);
        Map<Long, String> rock = new HashMap<>();
        for (long k : air) rock.put(k, part.blocks.get(k));
        for (long k : air) {
            part.vox.remove(k);
            part.blocks.remove(k);
            part.rot.remove(k);
        }
        armorCage();
        crystals(r);
        mark(r);
    }

    private void armorCage() {
        for (long k : walls()) {
            Byte v = part.vox.get(k);
            if (v != null
                    && v != TitanShape.HEART
                    && v != TitanShape.HINT
                    && v != TitanShape.ORE
                    && !foot.contains(k)) {
                part.blocks.put(k, CAGE_BLOCK);
            }
        }
        for (long k : thin) {
            Byte v = part.vox.get(k);
            if (v != null
                    && v != TitanShape.HEART
                    && v != TitanShape.HINT
                    && v != TitanShape.ORE
                    && !foot.contains(k)) {
                part.blocks.put(k, CAGE_BLOCK);
            }
        }
    }

    public List<long[]> sprouts(boolean up) {
        List<long[]> l = new ArrayList<>();
        List<Long> cells = new ArrayList<>(air);
        cells.sort(null);
        int a = g.heartSize / 2 + 1;
        for (long k : cells) {
            int x = TitanShape.kx(k), y = TitanShape.ky(k), z = TitanShape.kz(k), on = -1, n = 0;
            for (int i = 0; i < 6; i++)
                if (wall(TitanShape.key(x - N6[i][0], y - N6[i][1], z - N6[i][2]))) {
                    n++;
                    if (on < 0 || i != 2) on = i;
                }
            if (on < 0 || alongWay(x, y, z)) continue;
            boolean head =
                    !air.contains(TitanShape.key(x, y - 1, z))
                            || !air.contains(TitanShape.key(x, y - 2, z));
            boolean corner = Math.abs(x - mid[0]) >= a && Math.abs(z - mid[2]) >= a && n >= 2;
            if (up && head && !corner) continue;
            l.add(new long[] {k, on});
        }
        return l;
    }

    public boolean holds(long k) {
        return foot.contains(k);
    }

    private boolean wall(long k) {
        Byte c = part.vox.get(k);
        return c != null
                && c != TitanShape.HEART
                && c != TitanShape.HINT
                && c != TitanShape.ORE
                && !foot.contains(k);
    }

    private boolean alongWay(int x, int y, int z) {
        if (out == null) return false;
        double dx = x - mid[0],
                dy = y - mid[1],
                dz = z - mid[2],
                t = dx * out[0] + dy * out[1] + dz * out[2];
        return t > 0 && Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - t * t)) < 1.8;
    }

    public void grow(long k, int side, String block, byte code) {
        air.remove(k);
        part.vox.put(k, code);
        part.blocks.put(k, block);
        if (GROWS[side] != 0) part.rot.put(k, GROWS[side]);
    }

    private void crystals(Random r) {
        int n = rules().getAsJsonObject(g.cls).get("crystals").getAsInt();
        List<long[]> l = sprouts(true);
        Collections.shuffle(l, r);
        List<Long> seeds = new ArrayList<>();
        while (n > 0 && !l.isEmpty()) {
            long[] c = l.get(0);
            for (int t = 0; t < 8 && !seeds.isEmpty(); t++) {
                long[] o = l.get(r.nextInt(l.size()));
                if (near(o[0], seeds) > near(c[0], seeds)) c = o;
            }
            long first = c[0];
            seeds.add(first);
            List<long[]> by = new ArrayList<>(l);
            by.sort((p, q) ->
                    Double.compare(near(p[0], List.of(first)), near(q[0], List.of(first))));
            int bunch = Math.min(n, 2 + r.nextInt(3));
            for (int i = 0; i < bunch && i < by.size(); i++) {
                long[] o = by.get(i);
                if (near(o[0], List.of(first)) > 2.3) break;
                grow(
                        o[0],
                        (int) o[1],
                        crystal(g.cls, i == 0 ? "Large" : r.nextBoolean() ? "Medium" : "Small"),
                        TitanShape.HINT);
                l.remove(o);
                n--;
                crystals++;
            }
        }
    }

    private static double near(long k, List<Long> l) {
        double d = 1e9;
        for (long o : l)
            d =
                    Math.min(
                            d,
                            Math.sqrt(
                                    Math.pow(TitanShape.kx(k) - TitanShape.kx(o), 2)
                                            + Math.pow(TitanShape.ky(k) - TitanShape.ky(o), 2)
                                            + Math.pow(TitanShape.kz(k) - TitanShape.kz(o), 2)));
        return d;
    }

    private void mark(Random r) {
        if (out == null || !g.marksThin()) return;
        List<Long> l = new ArrayList<>(thin);
        l.sort(null);
        Collections.shuffle(l, r);
        for (int i = 0; i < Math.max(2, l.size() * 0.3) && i < l.size(); i++) {
            part.vox.put(l.get(i), TitanShape.HINT);
            part.blocks.put(l.get(i), crystal(g.cls, "Block"));
        }
        Set<Long> full = new HashSet<>();
        for (TitanShape.Part q : g.parts) full.addAll(q.vox.keySet());
        List<long[]> spots = new ArrayList<>();
        for (long k : l)
            for (int dx = -2; dx <= 2; dx++)
                for (int dy = -2; dy <= 2; dy++)
                    for (int dz = -2; dz <= 2; dz++) {
                        long at =
                                TitanShape.key(
                                        TitanShape.kx(k) + dx,
                                        TitanShape.ky(k) + dy,
                                        TitanShape.kz(k) + dz);
                        Byte v = part.vox.get(at);
                        if (v == null
                                || v == TitanShape.COVER
                                || v == TitanShape.VINE
                                || v == TitanShape.NECK) continue;
                        for (int i = 0; i < 6; i++) {
                            int x = TitanShape.kx(at) + N6[i][0],
                                    y = TitanShape.ky(at) + N6[i][1],
                                    z = TitanShape.kz(at) + N6[i][2];
                            long o = TitanShape.key(x, y, z);
                            if (N6[i][0] * out[0] + N6[i][1] * out[1] + N6[i][2] * out[2] < 0.3
                                    || full.contains(o)
                                    || air.contains(o)
                                    || g.clear.contains(o)) continue;
                            spots.add(new long[] {o, i});
                        }
                    }
        spots.sort((p, q) -> p[0] != q[0] ? Long.compare(p[0], q[0]) : Long.compare(p[1], q[1]));
        Collections.shuffle(spots, r);
        Set<Long> used = new HashSet<>();
        int n = (int) Math.round(4 + 5 * g.scale);
        for (long[] o : spots) {
            if (n <= 0) break;
            if (!used.add(o[0])) continue;
            part.vox.put(o[0], TitanShape.HINT);
            part.blocks.put(
                    o[0], crystal(g.cls, n % 3 == 0 ? "Large" : n % 3 == 1 ? "Medium" : "Small"));
            if (GROWS[(int) o[1]] != 0) part.rot.put(o[0], GROWS[(int) o[1]]);
            n--;
        }
    }

    public List<Long> walls() {
        Set<Long> s = new HashSet<>();
        for (long k : air)
            for (int[] d : N6) {
                long o =
                        TitanShape.key(
                                TitanShape.kx(k) + d[0],
                                TitanShape.ky(k) + d[1],
                                TitanShape.kz(k) + d[2]);
                if (wall(o) && !thin.contains(o)) s.add(o);
            }
        List<Long> l = new ArrayList<>(s);
        l.sort(null);
        return l;
    }

    @Override
    public String toString() {
        return String.format(
                "heart chamber %d wide, %d high%s, %d blocks of air, wall %d, thin place: %s (%d"
                        + " blocks), %d crystals",
                wide,
                high,
                wide < wanted - 1 ? " (no room for " + wanted + ")" : "",
                air.size(),
                wall,
                where,
                thin.size(),
                crystals);
    }
}
