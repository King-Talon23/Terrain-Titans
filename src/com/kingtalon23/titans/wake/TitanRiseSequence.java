package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public abstract class TitanRiseSequence {
    static final int TPS = 30;
    static double hillHeight = 13, seconds = 11;

    final TitanShape g;
    final double s, k;
    final Map<String, Bone> bones = new LinkedHashMap<>();
    int level;
    int crest;

    TitanRiseSequence(TitanShape g) {
        this.g = g;
        s = g.scale;
        k = Math.sqrt(s);
        for (TitanShape.Part q : g.parts) {
            TitanShape.V j = g.joint(q);
            Vector3d off = null;
            if (q.parent != null) {
                TitanShape.V p = g.joint(q.parent);
                off = new Vector3d(j.x() - p.x(), j.y() - p.y(), j.z() - p.z());
            }
            bones.put(
                    q.name,
                    new Bone(
                            q.name,
                            q.parent == null ? null : bones.get(q.parent.name),
                            off,
                            new Quaterniond(),
                            () -> true));
        }
    }

    abstract TitanBody body();

    abstract void sleep();

    abstract Plan plan(Ground base);

    abstract Box box();

    abstract Vector3d middle();

    abstract boolean needs(String part);

    boolean elsewhere(Map<String, Double> held) {
        return false;
    }

    int rough;

    boolean rougher() {
        return false;
    }

    record Beat(String kind, int tick, Vector3d at, double power) {}

    record Plant(String bone, Vector3d local, int from, int to, Vector3d at) {}

    static final class Plan {
        final List<Plant> plants = new ArrayList<>();
        String problem;
        double[][] frames;
        final List<Beat> beats = new ArrayList<>();
        final Map<String, Vector3d> stands = new LinkedHashMap<>();
        int stirEnds, crackEnds, shakeAt;
        double stretch;
    }

    double[] write() {
        double[] f = new double[3 + 4 * g.parts.size()];
        Bone root = bones.get(g.parts.get(0).name);
        f[0] = root.pos.x;
        f[1] = root.pos.y;
        f[2] = root.pos.z;
        int i = 3;
        for (TitanShape.Part q : g.parts) {
            Quaterniond r = q.parent == null ? root.rot : bones.get(q.name).local;
            f[i++] = r.x;
            f[i++] = r.y;
            f[i++] = r.z;
            f[i++] = r.w;
        }
        return f;
    }

    static void read(
            double[] a, double[] b, double u, List<TitanShape.Part> parts, Map<String, Bone> to) {
        int i = 3;
        for (TitanShape.Part q : parts) {
            Bone o = to.get(q.name);
            Quaterniond r = new Quaterniond(a[i], a[i + 1], a[i + 2], a[i + 3]);
            if (u > 0) r.slerp(new Quaterniond(b[i], b[i + 1], b[i + 2], b[i + 3]), u);
            i += 4;
            if (q.parent == null) {
                o.rot.set(r);
                o.pos.set(
                        KinematicRig.lerp(a[0], b[0], u),
                        KinematicRig.lerp(a[1], b[1], u),
                        KinematicRig.lerp(a[2], b[2], u));
            } else {
                o.local.set(r);
                o.follow();
            }
        }
    }

    static final class Box {
        final int x0, y0, z0, nx, ny, nz;
        final byte[] kind;
        final short[] first, last;
        final boolean[] gone;

        Box(int x0, int y0, int z0, int x1, int y1, int z1) {
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            nx = x1 - x0 + 1;
            ny = y1 - y0 + 1;
            nz = z1 - z0 + 1;
            int n = nx * ny * nz;
            kind = new byte[n];
            first = new short[n];
            last = new short[n];
            gone = new boolean[n];
            Arrays.fill(first, (short) -1);
            Arrays.fill(last, (short) -1);
        }

        Box(Box o) {
            this(o.x0, o.y0, o.z0, o.x0 + o.nx - 1, o.y0 + o.ny - 1, o.z0 + o.nz - 1);
            System.arraycopy(o.kind, 0, kind, 0, kind.length);
        }

        int at(int x, int y, int z) {
            x -= x0;
            y -= y0;
            z -= z0;
            return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz
                    ? -1
                    : (y * nz + z) * nx + x;
        }

        int x(int i) {
            return i % nx + x0;
        }

        int y(int i) {
            return i / nx / nz + y0;
        }

        int z(int i) {
            return i / nx % nz + z0;
        }

        int breaks(int i, int lead) {
            return first[i] < 0 ? -1 : gone[i] ? first[i] : Math.max(0, first[i] - lead);
        }

        double top(double x, double z, int from, int to) {
            int a = (int) Math.floor(x), b = (int) Math.floor(z);
            for (int y = from; y >= to; y--) {
                int i = at(a, y, b);
                if (i < 0) return Double.NaN;
                if (kind[i] == 1) return y + 1;
            }
            return Double.NaN;
        }
    }

    static final double BITE = 0.3;

    void sweep(Plan plan, Box box, Map<String, ? extends Collection<Long>> cells) {
        for (TitanShape.Part q : g.parts) {
            java.util.Set<Long> all = new java.util.HashSet<>(cells.get(q.name));
            TitanShape.V j = g.joint(q);
            double[][] full = points(all, false, j), shell = points(all, true, j);
            for (int f = 0; f < plan.frames.length; f++) {
                Bone b = bones.get(q.name);
                Vector3d was = new Vector3d(b.pos);
                read(plan.frames[f], plan.frames[f], 0, g.parts, bones);
                int sub = f == 0 ? 1 : Math.min(8, 1 + (int) ((was.distance(b.pos) + 0.35) / 0.8));
                mark(box, f == 0 ? full : shell, b.pos, b.rot, f);
                for (int i = 1; i < sub; i++) {
                    read(plan.frames[f - 1], plan.frames[f], i / (double) sub, g.parts, bones);
                    mark(box, shell, b.pos, b.rot, f);
                }
                if (sub > 1) read(plan.frames[f], plan.frames[f], 0, g.parts, bones);
            }
        }
    }

    final double footClearance(KinematicRig.Limb l) {
        String fname = (l.end != null ? l.end : l.lower).name;
        for (TitanShape.Part p : g.parts) {
            if (!p.name.equals(fname)) continue;
            TitanShape.V j = g.joint(p);
            double minBelow = 0;
            for (long q : p.vox.keySet()) {
                double below = (l.end != null ? j.y() : j.y() + l.b.y) - TitanShape.ky(q);
                if (below > minBelow) minBelow = below;
            }
            return Math.max(0.25, minBelow);
        }
        return 0.5;
    }

    static double[][] points(Collection<Long> cells, boolean shell, TitanShape.V pivot) {
        List<double[]> out = new ArrayList<>();
        for (long c : cells) {
            int x = TitanShape.kx(c), y = TitanShape.ky(c), z = TitanShape.kz(c);
            boolean outer = open(cells, x, y, z, 1);
            if (shell && !outer && !open(cells, x, y, z, 2)) continue;
            out.add(
                    new double[] {
                        x + 0.5 - pivot.x(),
                        y + 0.5 - pivot.y(),
                        z + 0.5 - pivot.z(),
                        outer ? 0.5 - BITE : 0.4999
                    });
        }
        return out.toArray(new double[0][]);
    }

    private static boolean open(Collection<Long> c, int x, int y, int z, int d) {
        return !c.contains(TitanShape.key(x + d, y, z))
                || !c.contains(TitanShape.key(x - d, y, z))
                || !c.contains(TitanShape.key(x, y + d, z))
                || !c.contains(TitanShape.key(x, y - d, z))
                || !c.contains(TitanShape.key(x, y, z + d))
                || !c.contains(TitanShape.key(x, y, z - d));
    }

    static void mark(Box box, double[][] points, Vector3d pos, Quaterniond rot, int f) {
        Vector3d i0 = rot.transform(new Vector3d(1, 0, 0)),
                i1 = rot.transform(new Vector3d(0, 1, 0)),
                i2 = rot.transform(new Vector3d(0, 0, 1));
        for (double[] p : points) {
            double x = i0.x * p[0] + i1.x * p[1] + i2.x * p[2] + pos.x,
                    y = i0.y * p[0] + i1.y * p[1] + i2.y * p[2] + pos.y,
                    z = i0.z * p[0] + i1.z * p[1] + i2.z * p[2] + pos.z;
            double e = p[3];
            int ax = (int) Math.floor(x - e),
                    bx = (int) Math.floor(x + e),
                    ay = (int) Math.floor(y - e),
                    by = (int) Math.floor(y + e),
                    az = (int) Math.floor(z - e),
                    bz = (int) Math.floor(z + e);
            for (int cy = ay; cy <= by; cy++)
                for (int cz = az; cz <= bz; cz++)
                    for (int cx = ax; cx <= bx; cx++) {
                        int i = box.at(cx, cy, cz);
                        if (i < 0) continue;
                        if (box.first[i] < 0 || box.first[i] > f) box.first[i] = (short) f;
                        if (box.last[i] < f) box.last[i] = (short) f;
                    }
        }
    }

    static int loose(Box b) {
        int n = b.kind.length, plane = b.nx * b.nz, count = 0;
        boolean[] held = new boolean[n];
        int[] stack = new int[n];
        int sp = 0;
        for (int i = 0; i < n; i++) {
            if (b.kind[i] == 0 || b.first[i] >= 0) continue;
            int x = i % b.nx, z = i / b.nx % b.nz;
            if (i < plane || x == 0 || z == 0 || x == b.nx - 1 || z == b.nz - 1) {
                held[i] = true;
                stack[sp++] = i;
            }
        }
        int[] step = {1, -1, b.nx, -b.nx, plane, -plane};
        while (sp > 0) {
            int i = stack[--sp];
            for (int d : step) {
                int o = i + d;
                if (o < 0 || o >= n || held[o] || b.kind[o] == 0 || b.first[o] >= 0) continue;
                if ((d == 1 || d == -1) && o / b.nx != i / b.nx
                        || (d == b.nx || d == -b.nx) && o / plane != i / plane) continue;
                if (b.kind[o] == 2 && d != plane && b.kind[i] == 1) continue;
                held[o] = true;
                stack[sp++] = o;
            }
        }
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < n; i++)
            if (b.kind[i] != 0 && !held[i] && b.first[i] < 0) {
                int t = -1;
                for (int d : step) {
                    int o = i + d;
                    if (o >= 0 && o < n && b.first[o] >= 0 && !b.gone[o])
                        t = Math.max(t, b.first[o]);
                }
                if (t >= 0) {
                    b.first[i] = b.last[i] = (short) t;
                    b.gone[i] = true;
                    queue.add(i);
                    count++;
                }
            }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            for (int d : step) {
                int o = i + d;
                if (o >= 0 && o < n && b.kind[o] != 0 && !held[o] && b.first[o] < 0) {
                    b.first[o] = b.last[o] = (short) Math.min(Short.MAX_VALUE, b.first[i] + 1);
                    b.gone[o] = true;
                    queue.add(o);
                    count++;
                }
            }
        }
        return count;
    }

    static final class Slab {
        final List<int[]> cells = new ArrayList<>();
        String holder;
        int release;
        boolean onShake;
        final Vector3d out = new Vector3d();
    }

    static final class Solved {
        Plan plan;
        Box box;
        List<Slab> slabs = List.of();
        int loose;
        double support;
        int tries;
    }

    Solved up(
            Ground base,
            Box ground,
            Map<String, ? extends Collection<Long>> cells,
            java.util.function.IntPredicate hill,
            int lead,
            int slabs) {
        Solved v = solve(base, ground, cells, hill, lead, slabs);
        while (v.plan.problem != null && rougher())
            v = solve(base, ground, cells, hill, lead, slabs);
        return v;
    }

    Solved solve(
            Ground base,
            Box ground,
            Map<String, ? extends Collection<Long>> cells,
            java.util.function.IntPredicate hill,
            int lead,
            int slabs) {
        Solved best = null;
        for (int t = 0; t < 4; t++) {
            Solved now = new Solved();
            now.tries = t + 1;
            now.plan = plan(base);
            if (now.plan.problem != null) {
                if (best == null) best = now;
                break;
            }
            now.box = new Box(ground);
            sweep(now.plan, now.box, cells);
            Map<String, Double> held = support(now.plan, now.box, cells, lead);
            now.support = held.values().stream().mapToDouble(v -> v).min().orElse(1);
            if (best == null || now.support > best.support) best = now;
            if (now.support >= 0.7) break;
            if (!elsewhere(held)) break;
        }
        if (best.plan.problem != null) return best;
        best.slabs = slabs(best.plan, best.box, cells, hill, slabs);
        best.loose = loose(best.box);
        return best;
    }

    Map<String, Double> support(
            Plan plan, Box box, Map<String, ? extends Collection<Long>> cells, int lead) {
        Map<String, Double> out = new HashMap<>();
        for (Plant pl : plan.plants) {
            if (pl.from <= 0) continue;
            TitanShape.Part q =
                    g.parts.stream().filter(x -> x.name.equals(pl.bone)).findFirst().get();
            read(plan.frames[pl.to], plan.frames[pl.to], 0, g.parts, bones);
            Bone b = bones.get(pl.bone);
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            int ok = 0;
            Vector3d v = new Vector3d();
            for (double[] p : points(cells.get(pl.bone), true, g.joint(q))) {
                b.rot.transform(v.set(p[0], p[1], p[2])).add(b.pos);
                if (v.y > pl.at.y + 0.9) continue;
                int c =
                        box.at(
                                (int) Math.floor(v.x),
                                (int) Math.floor(pl.at.y - 0.8 - (q.sole ? 0 : 2 * s)),
                                (int) Math.floor(v.z));
                if (c < 0 || box.kind[c] != 1 || !seen.add(c)) continue;
                int t = box.breaks(c, lead);
                if (t < 0 || t > pl.to) ok++;
            }
            out.merge(pl.bone, seen.isEmpty() ? 0 : ok / (double) seen.size(), Math::min);
        }
        return out;
    }

    List<Slab> slabs(
            Plan plan,
            Box box,
            Map<String, ? extends Collection<Long>> allCells,
            java.util.function.IntPredicate hill,
            int want) {
        Random r = new Random(g.seed * 911 + 5);
        String rootName = g.parts.get(0).name;
        Collection<Long> own = allCells.get(rootName);
        List<Integer> cand = new ArrayList<>();
        int reach = (int) Math.ceil(3.6 * s);
        for (long c : own) {
            int x = TitanShape.kx(c), y = TitanShape.ky(c), z = TitanShape.kz(c);
            if (y < level - 1) continue;
            for (int dy = 1; dy <= 4; dy++) {
                int i = box.at(x, y + dy, z);
                if (i < 0 || box.kind[i] != 1) continue;
                if (own.contains(TitanShape.key(x, y + dy, z)) || !hill.test(i)) continue;
                int u = box.at(x, y + dy + 1, z);
                if (u >= 0 && box.kind[u] != 1) {
                    cand.add(i);
                    break;
                }
            }
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                for (int e = 1; e <= reach; e++) {
                    int i = box.at(x + d[0] * e, y, z + d[1] * e);
                    if (i < 0 || box.kind[i] != 1) break;
                    if (own.contains(TitanShape.key(x + d[0] * e, y, z + d[1] * e))
                            || !hill.test(i)) continue;
                    int u = box.at(x + d[0] * e, y + 1, z + d[1] * e);
                    if (u >= 0 && box.kind[u] != 1) {
                        cand.add(i);
                        break;
                    }
                }
        }
        cand.sort(null);
        List<Slab> out = new ArrayList<>();
        java.util.Set<Integer> used = new java.util.HashSet<>();
        List<int[]> seeds = new ArrayList<>();
        Vector3d mid = new Vector3d(middle().x, 0, middle().z);
        int torsoWant = Math.max(want, 12);
        for (int tries = 0;
                tries < torsoWant * 3 && out.size() < torsoWant && !cand.isEmpty();
                tries++) {
            int best = -1;
            double far = -1;
            for (int t = 0; t < 60; t++) {
                int i = cand.get(r.nextInt(cand.size()));
                double d = 1e9;
                for (int[] q : seeds)
                    d =
                            Math.min(
                                    d,
                                    Math.hypot(
                                            Math.hypot(q[0] - box.x(i), q[1] - box.y(i)),
                                            q[2] - box.z(i)));
                if (d > far) {
                    far = d;
                    best = i;
                }
            }
            int[] c = {box.x(best), box.y(best), box.z(best)};
            seeds.add(c);
            double ra = (2.8 + 1.8 * r.nextDouble()) * Math.min(s, 1.7),
                    rb = ra * (0.5 + 0.3 * r.nextDouble());
            java.util.Set<Long> blob = new java.util.HashSet<>();
            int m = (int) Math.ceil(ra * 1.3);
            for (int x = -m; x <= m; x++)
                for (int y = -m; y <= m; y++)
                    for (int z = -m; z <= m; z++) {
                        double e =
                                Math.sqrt((x * x + z * z) / (ra * ra) + y * y / (rb * rb))
                                        + 0.3
                                                * g.noise.fbm(
                                                        (c[0] + x) * 0.3,
                                                        (c[1] + y) * 0.3,
                                                        (c[2] + z) * 0.3,
                                                        2);
                        int i = box.at(c[0] + x, c[1] + y, c[2] + z);
                        if (e > 1
                                || i < 0
                                || box.kind[i] != 1
                                || used.contains(i)
                                || !hill.test(i)
                                || own.contains(TitanShape.key(c[0] + x, c[1] + y, c[2] + z)))
                            continue;
                        blob.add(TitanShape.key(c[0] + x, c[1] + y, c[2] + z));
                    }
            if (blob.isEmpty()) continue;
            blob = TitanShape.largest(blob);
            if (blob.size() < 14 * Math.min(s, 1.7)) continue;
            Slab b = new Slab();
            b.holder = rootName;
            b.onShake = c[1] >= level + 2 || out.size() % 3 != 0;
            for (long q : blob) {
                b.cells.add(new int[] {TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q)});
                used.add(box.at(TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q)));
            }
            b.cells.sort((u, v) ->
                    u[1] != v[1] ? u[1] - v[1] : u[0] != v[0] ? u[0] - v[0] : u[2] - v[2]);
            b.out.set(c[0] + 0.5 - mid.x, 0, c[2] + 0.5 - mid.z);
            if (b.out.length() < 1) b.out.set(0, 0, -1);
            else b.out.normalize();
            ride(plan, box, b, blob);
            out.add(b);
        }

        int[] surfY = new int[box.nx * box.nz];
        java.util.Arrays.fill(surfY, Integer.MIN_VALUE);
        for (int gx = 0; gx < box.nx; gx++) {
            int bx = box.x0 + gx;
            for (int gz = 0; gz < box.nz; gz++) {
                int bz = box.z0 + gz;
                for (int gy = box.y0 + box.ny - 1; gy >= box.y0; gy--) {
                    int idx = box.at(bx, gy, bz);
                    if (idx >= 0 && box.kind[idx] == 1) {
                        surfY[gx + gz * box.nx] = gy;
                        break;
                    }
                }
            }
        }
        read(plan.frames[0], plan.frames[0], 0, g.parts, bones);
        Vector3d tv = new Vector3d();
        int attachCount = 0;
        for (TitanShape.Part part : g.parts) {
            if (attachCount >= 8) break;
            if (part.parent == null) continue;
            boolean isProtrusion =
                    part.name.startsWith("antler")
                            || part.name.startsWith("horn")
                            || part.name.startsWith("wing_")
                            || part.name.startsWith("tail")
                            || part.name.startsWith("claw")
                            || part.name.startsWith("pincer")
                            || (part.name.startsWith("arm_") && part.name.endsWith("_lower"));
            boolean isFeature =
                    isProtrusion || part.name.equals("head") || part.name.equals("neck");
            if (!isFeature) continue;
            Bone hb = bones.get(part.name);
            TitanShape.V pj = g.joint(part);
            Collection<Long> pCells = allCells.get(part.name);
            if (hb == null || pCells == null || pCells.isEmpty()) continue;
            List<Integer> pCand = new ArrayList<>();
            java.util.Set<Integer> pSeen = new java.util.HashSet<>();
            for (long c : pCells) {
                hb.rot
                        .transform(
                                tv.set(
                                        TitanShape.kx(c) + 0.5 - pj.x(),
                                        TitanShape.ky(c) + 0.5 - pj.y(),
                                        TitanShape.kz(c) + 0.5 - pj.z()))
                        .add(hb.pos);
                int bx = (int) Math.floor(tv.x),
                        by = (int) Math.floor(tv.y),
                        bz = (int) Math.floor(tv.z);
                int gx = bx - box.x0, gz = bz - box.z0;
                if (gx < 0 || gx >= box.nx || gz < 0 || gz >= box.nz) continue;
                int sy = surfY[gx + gz * box.nx];
                if (sy <= by) continue;
                int i = box.at(bx, sy, bz);
                if (i < 0 || used.contains(i) || own.contains(TitanShape.key(bx, sy, bz))) continue;
                if (!isProtrusion && !hill.test(i)) continue;
                if (pSeen.add(i)) pCand.add(i);
            }
            if (pCand.isEmpty()) continue;
            int perPart = isProtrusion ? 3 : 2;
            List<int[]> pSeeds = new ArrayList<>();
            for (int tries = 0;
                    tries < perPart * 4 && pSeeds.size() < perPart && attachCount < 8;
                    tries++) {
                int best = -1;
                double far = -1;
                for (int t = 0; t < 40; t++) {
                    int i = pCand.get(r.nextInt(pCand.size()));
                    if (used.contains(i)) continue;
                    double d = 1e9;
                    for (int[] q : pSeeds)
                        d =
                                Math.min(
                                        d,
                                        Math.hypot(
                                                Math.hypot(q[0] - box.x(i), q[1] - box.y(i)),
                                                q[2] - box.z(i)));
                    if (d > far) {
                        far = d;
                        best = i;
                    }
                }
                if (best < 0) break;
                int[] c = {box.x(best), box.y(best), box.z(best)};
                double ra = (1.5 + 0.7 * r.nextDouble()) * Math.min(s, 1.3), rb = ra * 0.65;
                java.util.Set<Long> blob = new java.util.HashSet<>();
                int m = (int) Math.ceil(ra * 1.25);
                for (int x = -m; x <= m; x++)
                    for (int y = -m; y <= m; y++)
                        for (int z = -m; z <= m; z++) {
                            double e =
                                    Math.sqrt((x * x + z * z) / (ra * ra) + y * y / (rb * rb))
                                            + 0.25
                                                    * g.noise.fbm(
                                                            (c[0] + x) * 0.35,
                                                            (c[1] + y) * 0.35,
                                                            (c[2] + z) * 0.35,
                                                            2);
                            int i = box.at(c[0] + x, c[1] + y, c[2] + z);
                            if (e > 1
                                    || i < 0
                                    || box.kind[i] != 1
                                    || used.contains(i)
                                    || own.contains(TitanShape.key(c[0] + x, c[1] + y, c[2] + z)))
                                continue;
                            if (!isProtrusion && !hill.test(i)) continue;
                            blob.add(TitanShape.key(c[0] + x, c[1] + y, c[2] + z));
                        }
                if (blob.isEmpty()) continue;
                blob = TitanShape.largest(blob);
                if (blob.size() < 6 || blob.size() > 24) continue;
                pSeeds.add(c);
                Slab b = new Slab();
                b.holder = part.name;
                b.onShake = true;
                for (long q : blob) {
                    b.cells.add(new int[] {TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q)});
                    used.add(box.at(TitanShape.kx(q), TitanShape.ky(q), TitanShape.kz(q)));
                }
                b.cells.sort((u, v) ->
                        u[1] != v[1] ? u[1] - v[1] : u[0] != v[0] ? u[0] - v[0] : u[2] - v[2]);
                b.out.set(c[0] + 0.5 - mid.x, 0, c[2] + 0.5 - mid.z);
                if (b.out.length() < 1) b.out.set(0, 0, 1);
                else b.out.normalize();
                ride(plan, box, b, blob);
                out.add(b);
                attachCount++;
                read(plan.frames[0], plan.frames[0], 0, g.parts, bones);
            }
        }
        return out;
    }

    private void ride(Plan plan, Box box, Slab b, java.util.Set<Long> cells) {
        read(plan.frames[0], plan.frames[0], 0, g.parts, bones);
        Bone hb = bones.get(b.holder != null ? b.holder : g.parts.get(0).name);
        Quaterniond inv = new Quaterniond(hb.rot).conjugate();
        List<double[]> fullList = new ArrayList<>(), shellList = new ArrayList<>();
        Vector3d loc = new Vector3d();
        for (long c : cells) {
            int x = TitanShape.kx(c), y = TitanShape.ky(c), z = TitanShape.kz(c);
            boolean outer = open(cells, x, y, z, 1);
            inv.transform(loc.set(x + 0.5 - hb.pos.x, y + 0.5 - hb.pos.y, z + 0.5 - hb.pos.z));
            double[] pt = {loc.x, loc.y, loc.z, outer ? 0.5 - BITE : 0.4999};
            fullList.add(pt);
            if (outer || open(cells, x, y, z, 2)) shellList.add(pt);
        }
        double[][] full = fullList.toArray(new double[0][]),
                shell = shellList.toArray(new double[0][]);
        int from =
                plan.beats.stream()
                        .filter(q -> q.kind.equals("push"))
                        .map(q -> q.tick)
                        .findFirst()
                        .orElse(Math.max(1, plan.frames.length / 3));
        int slot = Math.floorMod((int) Math.round(b.out.x * 31 + b.out.z * 17 + 48), 14);
        int shakeRelease =
                Math.min(plan.frames.length - 2, Math.max(from + 4, plan.shakeAt - 3 + slot));
        for (int f = 0; f < plan.frames.length; f++) {
            read(plan.frames[f], plan.frames[f], 0, g.parts, bones);
            mark(box, f == 0 ? full : shell, hb.pos, hb.rot, f);
            if (b.onShake) {
                b.release = f;
                if (f >= shakeRelease) return;
                continue;
            }
            if (f < from + slot) continue;
            b.release = f;
            if (f >= plan.shakeAt + 4 || clear(box, shell, hb.pos, hb.rot, f)) return;
        }
    }

    private static boolean clear(Box box, double[][] shell, Vector3d pos, Quaterniond rot, int f) {
        Vector3d v = new Vector3d();
        for (double[] p : shell) {
            rot.transform(v.set(p[0], p[1], p[2])).add(pos);
            for (double d : new double[] {0, -0.6, -1.6}) {
                int i =
                        box.at(
                                (int) Math.floor(v.x),
                                (int) Math.floor(v.y + d),
                                (int) Math.floor(v.z));
                if (i >= 0 && box.kind[i] == 1 && (box.first[i] < 0 || box.first[i] > f + 2))
                    return false;
            }
        }
        return true;
    }
}
