package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

public final class WormShape extends SerpentineShape {
    static final double HEAD = 17, RIM = 9.5;
    private static final double R = 8.6, CLEFT = 1.7;

    private record Ring(
            double from, double to, double r, int plates, double turn, boolean crystal) {}

    private record Joint(double z, double r) {}

    private final List<Ring> rings = new ArrayList<>();
    private final List<Joint> joints = new ArrayList<>();
    private final double front, end, petalTurn;
    private final int petals;
    private final List<Jaw> jaws = new ArrayList<>();
    private final List<Part> jawParts = new ArrayList<>();
    private Part headPart;
    private final List<double[]> teeth = new ArrayList<>();

    public WormShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.WORM, skin, seed, scale, cls);
    }

    public static WormShape mineshaft(TitanSkin skin, long seed, double scale, String cls) {
        return new WormShape(TitanSpecies.of("mineshaftwurm"), skin, seed, scale, cls);
    }

    private WormShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(kind, skin, seed, scale, cls == null ? TitanHealthConfig.classFor(48 * scale) : cls);
        final double s = scale;
        underground = true;
        Random r = new Random(seed * 0x5DEECE66DL + 97);
        petals = 5 + r.nextInt(2);
        petalTurn = r.nextDouble() * 360;
        int n = 10 + r.nextInt(2);
        double stout = lerp(r, 0.96, 1.07), longer = lerp(r, 0.94, 1.06);
        heart = 3 + r.nextInt(3);
        double z = 0;
        int shines = r.nextInt(3), every = 3 + r.nextInt(2), k = 0;
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4707);
        stout *= lerp(rv, 0.88, 1.15);
        longer *= lerp(rv, 0.92, 1.1);
        every = 2 + rv.nextInt(4);
        double plates = lerp(rv, 0.75, 1.3);
        shines = Math.min(shines, every - 1);
        joints.add(new Joint(0, 0.94 * R * stout - CLEFT));
        for (int i = 0; i < n; i++) {
            int in = i == heart ? 3 : 2;
            for (int j = 0; j < in; j++, k++) {
                double left = n - 1 - i + (in - 1 - j) / (double) in,
                        thin =
                                left < 4
                                        ? 0.30 + 0.70 * Math.sin(Math.PI / 2 * (left + 0.35) / 4.35)
                                        : 1,
                        l = lerp(r, 4.9, 6.1) * longer * (0.55 + 0.45 * thin);
                double rr = R * stout * thin * lerp(r, 0.95, 1.05) * (i == 0 && j == 0 ? 0.97 : 1);
                rings.add(
                        new Ring(
                                z,
                                z - l,
                                rr,
                                (int)
                                        Math.max(
                                                6,
                                                Math.round(
                                                        lerp(r, 9, 12) * plates * Math.sqrt(thin))),
                                r.nextDouble() * 6.28,
                                k % every == shines && k > 0));
                z -= l;
            }
            joints.add(new Joint(z, Math.max(1.6, rings.get(k - 1).r - CLEFT)));
        }
        end = z;
        variety =
                String.format(
                        "girth %.2f, length %.2f, a glowing ring every %d, plates %.2f",
                        stout, longer, every, plates);
        double half = (HEAD + z) / 2;
        front = -half;
        names = new String[n];
        for (int i = 0; i < n; i++)
            names[i] = i == 0 ? "neck" : i > n - 5 ? "tail_" + (i - n + 5) : "ring_" + i;
        proportions =
                String.format(
                        "%d rings in %d parts, %d petals, %.0f long, %.0f thick, heart in %s",
                        rings.size(), n, petals, (HEAD - z) * s, 2 * R * stout * s, names[heart]);

        Part[] seg = new Part[n];
        seg[heart] =
                part(
                        names[heart],
                        null,
                        new V(
                                0,
                                axis((joints.get(heart).z + joints.get(heart + 1).z) / 2),
                                front + (joints.get(heart).z + joints.get(heart + 1).z) / 2),
                        null,
                        0,
                        0,
                        0,
                        0.5,
                        false);
        for (int i = heart - 1; i >= 0; i--) seg[i] = link(seg[i + 1], i, i + 1, 1);
        Joint j0 = joints.get(0);
        Part head =
                headPart =
                        part(
                                "head",
                                seg[0],
                                new V(0, axis(0), front),
                                new V(0, 0, 1),
                                j0.r - 0.3,
                                1 / s,
                                0,
                                0.35,
                                false);
        head.rootLen = 2;
        head.rootR = 0.1;
        head.seat = -0.3;
        head.holds = "head";
        for (int i = heart + 1; i < n; i++) seg[i] = link(seg[i - 1], i, i, -1);
        for (Part q : seg) if (q.parent == seg[heart]) q.deep = 0.5 * q.neckR;
        for (int i = 0; i < n; i++) {
            Part q = seg[i];
            Joint a = joints.get(i), b = joints.get(i + 1);
            double len = a.z - b.z;
            q.prims.add(
                    0,
                    Prim.form(
                            new V(0, R * s, (front + (a.z + b.z) / 2) * s),
                            new V((R + 3) * s, (R + 3) * s, (len / 2 + 3) * s),
                            this::body));
            for (Ring g : rings)
                if (g.from <= a.z + 0.01 && g.to >= b.z - 0.01) spines(q, g, r, i > n - 5);
            final int me = i, root = heart;
            final boolean last = i == n - 1;
            q.only =
                    (x, y, zz) -> {
                        double f = (front + a.z) * s - zz, e = zz - (front + b.z) * s;
                        if (me <= root && f < 0 && !lip(a, x, y, -f) || me > root && f < 0)
                            return false;
                        return last || e >= 0 || me >= root && lip(b, x, y, -e);
                    };
            q.holds = i == 0 ? "head" : i > n - 5 ? "legs" : "back";
        }
        V mid = new V(0, R * s, (front + RIM / 2) * s),
                size = new V((R + 2) * s, (R + 2) * s, (RIM / 2 + 3) * s);
        head.prims.add(0, Prim.form(mid, size, this::headForm));
        head.only =
                (x, y, zz) -> {
                    double z0 = zz / s - front, px = x / s, py = y / s - axis(0);
                    return z0 < RIM + 1 / s
                            && (z0 < 1.6
                                    || Math.hypot(px, py) >= throat(z0)
                                    || toothed(px, py, z0));
                };
        for (int row = 0; row < 3; row++) {
            double at = RIM - 1.5 - 2.5 * row, in = throat(at), l = lerp(r, 1.7, 2.1) - 0.15 * row;
            int many = 11 - row;
            double turn = r.nextDouble() * 6.28;
            for (int i = 0; i < many; i++) {
                double a = turn + i * 2 * Math.PI / many;
                tooth(head, a, in + 0.6, at + 0.5, in - l, at - 0.7, 0.78, 0.2);
            }
        }
        for (int i = 0; i < petals; i++) {
            double deg = petalTurn + i * 360.0 / petals,
                    a = Math.toRadians(deg),
                    wide = Math.PI / petals;
            V hinge = new V(Math.cos(a) * 6.5, axis(0) + Math.sin(a) * 6.5, front + RIM);
            Part q =
                    part(
                            "petal_" + (i + 1),
                            head,
                            hinge,
                            new V(0, 0, 1),
                            1.15,
                            1 / s,
                            0,
                            0.2,
                            false);
            q.rootLen = 1.6;
            q.rootR = 0.1;
            q.seat = 0;
            q.holds = "head";
            jaws.add(new Jaw(q.name, deg, 66));
            jawParts.add(q);
            q.prims.add(
                    0,
                    Prim.form(
                            new V(0, R * s, (front + (RIM + HEAD) / 2) * s),
                            new V((R + 2) * s, (R + 2) * s, ((HEAD - RIM) / 2 + 2) * s),
                            this::dome));
            for (int row = 0; row < 2; row++)
                for (int d = -1; d <= 1; d += 2) {
                    double at = RIM + 1.7 + 2.3 * row,
                            in = dome(at) - 2.1,
                            b = a + d * wide * (0.46 - 0.1 * row);
                    tooth(q, b, in + 0.7, at, in - 1.6, at + 0.2, 0.66, 0.2);
                }
            tooth(q, a, 3.1, HEAD - 2.6, 0.95, HEAD + 1.3, 0.8, 0.2);
            final double me = a;
            q.only =
                    (x, y, zz) -> {
                        if (zz / s < front + RIM) return false;
                        double px = x / s,
                                py = y / s - axis(0),
                                rr = Math.hypot(px, py),
                                off = Math.abs(KinematicRig.wrap(Math.atan2(py, px) - me));
                        return off <= wide + 1e-6;
                    };
        }
        grow(seg[heart], (int) Math.ceil(2 * R * s), 0);
    }

    private double axis(double z) {
        return z >= 0 ? rings.get(0).r : envelope(z);
    }

    private double envelope(double z) {
        for (int i = 0; i < rings.size(); i++) {
            Ring g = rings.get(i);
            if (z < g.to && i < rings.size() - 1) continue;
            double m = (g.from + g.to) / 2,
                    o =
                            z > m
                                    ? i == 0 ? g.r : rings.get(i - 1).r
                                    : i == rings.size() - 1 ? g.r : rings.get(i + 1).r,
                    k = KinematicRig.clamp(Math.abs(z - m) / (g.from - g.to), 0, 1);
            return KinematicRig.lerp(g.r, o, k);
        }
        return R;
    }

    private Part link(Part up, int i, int at, int way) {
        Joint j = joints.get(at);
        Part q =
                part(
                        names[i],
                        up,
                        new V(0, axis(j.z), front + j.z),
                        new V(0, 0, way),
                        j.r - 0.3,
                        1 / scale,
                        0,
                        0.5,
                        false);
        q.rootLen = 2;
        q.rootR = 0.1;
        q.seat = -0.3;
        return q;
    }

    private boolean lip(Joint j, double x, double y, double over) {
        double yy = y - axis(j.z) * scale, b = (j.r - 0.3) * scale;
        return over < 1 && x * x + yy * yy > b * b;
    }

    private void tooth(
            Part q,
            double a,
            double r0,
            double z0,
            double r1,
            double z1,
            double thick,
            double tip) {
        double c = Math.cos(a), n = Math.sin(a), y = axis(0);
        if (q == headPart) teeth.add(new double[] {c * r0, n * r0, z0, c * r1, n * r1, z1, thick});
        q.cap(
                new V(c * r0, y + n * r0, front + z0),
                new V(c * r1, y + n * r1, front + z1),
                thick,
                Math.max(tip, 0.45 / scale));
    }

    private boolean toothed(double x, double y, double z) {
        for (double[] t : teeth) {
            double ax = t[3] - t[0],
                    ay = t[4] - t[1],
                    az = t[5] - t[2],
                    u =
                            KinematicRig.clamp(
                                    ((x - t[0]) * ax + (y - t[1]) * ay + (z - t[2]) * az)
                                            / (ax * ax + ay * ay + az * az),
                                    0,
                                    1);
            double dx = x - t[0] - ax * u,
                    dy = y - t[1] - ay * u,
                    dz = z - t[2] - az * u,
                    r = Math.max(t[6] * (1 - 0.8 * u), 0.55 / scale);
            if (dx * dx + dy * dy + dz * dz < r * r) return true;
        }
        return false;
    }

    private void spines(Part q, Ring g, Random r, boolean tail) {
        double y = axis((g.from + g.to) / 2), big = g.r / R;
        int many = g.crystal ? 5 : r.nextDouble() < 0.45 ? 2 : 0;
        for (int i = 0; i < many; i++) {
            double
                    a =
                            Math.PI / 2
                                    + (g.crystal
                                            ? (i - 2) * 0.62 + lerp(r, -0.15, 0.15)
                                            : lerp(r, -1.5, 1.5)),
                    l = lerp(r, 1.5, g.crystal ? 3.6 : 2.6) * big,
                    z = g.to + 0.22 * (g.from - g.to),
                    c = Math.cos(a),
                    n = Math.sin(a),
                    in = g.r - 0.8;
            q.cap(
                    new V(c * in, y + n * in, front + z),
                    new V(c * (g.r + l), y + n * (g.r + l), front + z - 0.9 * l),
                    (g.crystal ? 0.95 : 1.15) * Math.max(0.6, big),
                    Math.max(0.15, 0.45 / scale));
        }
    }

    @Override
    public V[] spine() {
        V[] v = new V[joints.size() + 1];
        double s = scale;
        v[0] = new V(0, axis(0) * s + yShift, (front + 0.78 * HEAD) * s);
        for (int i = 0; i < joints.size(); i++)
            v[i + 1] = new V(0, axis(joints.get(i).z) * s + yShift, (front + joints.get(i).z) * s);
        return v;
    }

    @Override
    public double back(int i) {
        return 2 * axis(i == 0 ? 0 : joints.get(i - 1).z) * scale;
    }

    @Override
    public double longest() {
        return (HEAD - end) * scale;
    }

    @Override
    public List<Jaw> jaws() {
        return jaws;
    }

    @Override
    public double broad() {
        return 0.5;
    }

    @Override
    public double deep() {
        return 26;
    }

    @Override
    public double girth() {
        return 1.35;
    }

    @Override
    public double crest() {
        return 18;
    }

    private Ring ring(double z) {
        for (Ring g : rings) if (z >= g.to) return g;
        return rings.get(rings.size() - 1);
    }

    private double plate(Ring g, double a) {
        double k = (a + g.turn) / (2 * Math.PI) * g.plates;
        return k;
    }

    private double body(double bx, double by, double bz) {
        double s = scale, x = bx / s, z = bz / s - front;
        Ring g = ring(z);
        double y = by / s - axis(z),
                rr = Math.hypot(x, y),
                a = Math.atan2(y, x),
                past = Math.max(0, end - z);
        if (past > 3.2) return 9 * s;
        double u = KinematicRig.clamp((g.from - z) / (g.from - g.to), 0, 1);
        double k = plate(g, a), f = k - Math.floor(k);
        int no = Math.floorMod((int) Math.floor(k), g.plates), id = rings.indexOf(g);
        double lump = noise.u(no, 31 + id, 5),
                begins = 0.04 + 0.12 * noise.u(no, 77 + id, 9),
                ends = 0.80 + 0.14 * noise.u(no, 55 + id, 2);
        double p =
                u < begins
                        ? 0
                        : u < ends
                                ? 0.45
                                        + 0.55
                                                * KinematicRig.ease(
                                                        (u - begins) / (ends - begins) * 1.15)
                                : 1 - KinematicRig.ease((u - ends) / Math.max(0.02, 0.99 - ends));
        double cleft = Math.min(CLEFT, 0.3 * g.r),
                edge = Math.min(f, 1 - f) * 2 * Math.PI * g.r / g.plates;
        double out =
                g.r
                        - cleft
                        + cleft * p * (0.82 + 0.36 * lump)
                        - (p > 0 && edge < 0.38 ? 0.55 * cleft * p : 0);
        if (y < -0.72 * g.r) out = Math.min(out, g.r - 0.25 * cleft);
        if (past > 0) out *= Math.sqrt(Math.max(0, 1 - past * past / 10.3));
        return (rr - out) * s;
    }

    private static double throat(double z) {
        return z < 1.6 ? 0 : 5.35 * Math.sqrt(Math.min(1, (z - 1.6) / 4.5));
    }

    private double headForm(double bx, double by, double bz) {
        double s = scale,
                x = bx / s,
                z = bz / s - front,
                y = by / s - axis(0),
                rr = Math.hypot(x, y),
                a = Math.atan2(y, x),
                r0 = rings.get(0).r;
        double u = KinematicRig.clamp(z / RIM, 0, 1),
                k = (a - Math.toRadians(petalTurn)) / (2 * Math.PI) * 2 * petals,
                f = k - Math.floor(k),
                edge = Math.min(f, 1 - f) * Math.PI * r0 / petals;
        int no = Math.floorMod((int) Math.floor(k), 2 * petals);
        double p =
                u < 0.06
                        ? 0
                        : u < 0.62 + 0.1 * noise.u(no, 3, 3)
                                ? 0.35 + 0.65 * KinematicRig.ease((u - 0.06) / 0.5)
                                : 0.55;
        double out =
                r0
                        - CLEFT
                        + CLEFT * p * (0.85 + 0.3 * noise.u(no, 4, 1))
                        - (edge < 0.36 && p > 0 ? 0.6 * p : 0);
        double d = Math.max(rr - out, -z);
        return Math.max(d, throat(z) - rr) * s;
    }

    private static double dome(double z) {
        double u = KinematicRig.clamp((z - RIM) / (HEAD - RIM), 0, 1);
        return 7.7 * Math.pow(Math.max(0, 1 - Math.pow(u, 1.9)), 0.62) + 0.5 * (1 - u);
    }

    private double dome(double bx, double by, double bz) {
        double s = scale,
                x = bx / s,
                z = bz / s - front,
                y = by / s - axis(0),
                rr = Math.hypot(x, y),
                a = Math.atan2(y, x);
        if (z > HEAD || rr < 1.9) return 9 * s;
        double k = (a - Math.toRadians(petalTurn)) / (2 * Math.PI) * petals + 0.5,
                off = Math.abs(k - Math.floor(k) - 0.5) * 2,
                u = (z - RIM) / (HEAD - RIM);
        double out =
                dome(z)
                        + 0.75 * Math.max(0, 1 - off * 3.2) * (1 - 0.6 * u)
                        - 0.5 * Math.max(0, (off - 0.82) / 0.18);
        double step = u * 3.0, st = step - Math.floor(step);
        out += 0.4 * st - 0.2;
        return Math.max(rr - out, (dome(z) - 2.3) - rr) * s;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("top of the ring", 0, 1, 0.05),
                new UndergroundChamber.Way("left flank", 1, 0.35, 0),
                new UndergroundChamber.Way("right flank", -1, 0.35, 0));
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q == headPart || jawParts.contains(q);
    }

    private boolean inside(double x, double y, double z, boolean petal) {
        double rr = Math.hypot(x, y - axis(0));
        return petal ? rr < dome(z) - 1.5 : z > 1.2 && rr < 6.1;
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale,
                x = (bx + 0.5) / s,
                y = (by - yShift + 0.5) / s,
                z = (bz + 0.5) / s - front;
        boolean petal = jawParts.contains(q);
        double rr = Math.hypot(x, y - axis(Math.min(0, z)));
        if (q == headPart || petal) {
            if (layer == NECK && petal) return skin.neck.pick(u);
            if (petal && (z > HEAD - 0.6 || rr > dome(z) + 0.9 || rr < 2.4 && z > HEAD - 2.4))
                return skin.beak.pick(u);
            if (inside(x, y, z, petal)) {
                double wall = petal ? dome(z) - 2.3 : throat(z);
                if (rr < wall - 0.12) return skin.beak.pick(u);
                if (layer != CORE && layer != SUB)
                    return skin.maw.pick(0.5 + 0.5 * noise.fbm(x * 0.5, y * 0.5, z * 0.5, 2));
                return null;
            }
            if (layer == TOP || layer == SIDE) {
                if (!petal && z > RIM - 1.0 || petal && z < RIM + 0.5 / s) return skin.sub.pick(u);
                return petal
                        ? skin.skull.pick(0.5 + 0.5 * noise.fbm(x * 0.3, y * 0.3 + 20, z * 0.3, 2))
                        : skin.side.pick(u);
            }
            return null;
        }
        Ring g = ring(z);
        double a = Math.atan2(y - axis(z), x), k = plate(g, a), cleft = Math.min(CLEFT, 0.3 * g.r);
        int no = Math.floorMod((int) Math.floor(k), g.plates), id = rings.indexOf(g);
        if (layer == NECK) return rr < g.r - cleft - 1.4 ? null : skin.neck.pick(u);
        if (rr > g.r + 0.45 && layer != CORE)
            return g.crystal ? skin.band.pick(noise.u(bx / 2, by / 2, bz / 2)) : skin.skull.pick(u);
        if (layer != TOP && layer != SIDE && layer != SUB) return null;
        if (rr < g.r - 0.62 * cleft) {
            double shine = noise.fbm(a * 2.2 + id * 9.1, z * 0.4, 3.3, 2);
            return shine > 0.30 ? skin.band.pick(u) : skin.neck.pick(u);
        }
        if (layer == SUB) return null;
        double t = (g.from - z) / (g.from - g.to);
        if (g.crystal && t > 0.34 && noise.u(no, 13 + id, 8) < 0.8)
            return skin.band.pick(0.5 + 0.5 * noise.fbm(x * 0.35, y * 0.35, z * 0.35, 2));
        if (y < 0.3 * g.r) return skin.scute.pick(noise.u(no, 41 + id, 4));
        double pick = noise.u(no, 21 + id, 6);
        return t > 0.66 && pick < 0.6 ? skin.top.pick(u) : skin.side.pick(0.75 * pick + 0.25 * u);
    }
}
