package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class WhaleShape extends TitanShape {
    static final double WATER = 58;
    private final double[] cuts;
    private final String[] names = {
        "head", "back_1", "back_2", "back_3", "back_4", "stock", "fluke"
    };
    private final double snout, wide, end, beach, ragged;
    private final double[][] hills;
    private final double[][] coves, spits, stacks;
    private final double lean, salt;
    final V vent, ruin, pond;
    private final double pondR;
    private final double eyeZ, eyeY, mouthZ;

    public WhaleShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.WHALE, skin, seed, scale, cls);
    }

    public static WhaleShape sky(TitanSkin skin, long seed, double scale, String cls) {
        return new WhaleShape(TitanSpecies.SKYWHALE, skin, seed, scale, cls);
    }

    private WhaleShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(kind, skin, seed, scale, cls == null ? "primordial" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 4111);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 5010);
        final double hillK = lerp(rv, 0.72, 1.3), roll = lerp(rv, 0.0, 1.0);
        wide = lerp(r, 58, 61);
        snout = lerp(r, 150, 158);
        end = lerp(r, -114, -104);
        beach = lerp(r, 0.1, 0.14);
        ragged = lerp(r, 0.25, 0.4);
        cuts = new double[] {92, 34, -22, -76, -126, -174};
        for (int i = 1; i < 5; i++) cuts[i] += lerp(r, -4, 4);

        int side = r.nextBoolean() ? 1 : -1;
        lean = side * lerp(r, 4, 10);
        salt = lerp(r, 0, 100);
        List<double[]> hl = new ArrayList<>();
        vent = new V(side * lerp(r, 2, 8), 0, lerp(r, 68, 78));
        hl.add(new double[] {vent.x(), vent.z(), lerp(r, 26, 30), lerp(r, 24, 29)});
        double z = vent.z() - lerp(r, 34, 42);
        int k = 0;
        while (z > end + 30) {
            double
                    h =
                            lerp(r, 12, 22)
                                    * (z < -65 ? 0.75 : 1)
                                    * hillK
                                    * (z < 0 ? 0.8 + 0.4 * roll : 1.2 - 0.4 * roll),
                    rad = lerp(r, 18, 25),
                    x = -side * (k % 2 == 0 ? 1 : -1) * lerp(r, 4, 18);
            if (r.nextDouble() < 0.4) {
                x = Math.signum(x + 0.01) * halfWide(z) * lerp(r, 0.5, 0.62);
                h *= 0.85;
            }
            hl.add(new double[] {x, z, rad, h});
            z -= lerp(r, 28, 38);
            k++;
        }
        hills = hl.toArray(new double[0][]);
        List<double[]> cv = new ArrayList<>(), sp = new ArrayList<>(), st = new ArrayList<>();
        for (int i = 0, n = 3 + r.nextInt(4); i < n; i++)
            cv.add(
                    new double[] {
                        r.nextBoolean() ? 1 : -1, lerp(r, end + 24, snout - 50), lerp(r, 9, 20)
                    });
        sp.add(
                new double[] {
                    lean * 0.5,
                    end + 10,
                    lean * 0.5 + lerp(r, -6, 6),
                    end - lerp(r, 24, 34),
                    lerp(r, 3, 4.5)
                });
        for (int i = 0, n = r.nextInt(2); i <= n; i++) {
            int d = r.nextBoolean() ? 1 : -1;
            double zz = lerp(r, end + 30, cuts[0] - 8), w = halfWide(zz);
            sp.add(
                    new double[] {
                        d * w * 0.8,
                        zz,
                        d * w * lerp(r, 0.9, 0.95),
                        zz - lerp(r, 14, 24),
                        lerp(r, 2.5, 3.5)
                    });
        }
        if (kind != TitanSpecies.SKYWHALE) {
            for (int i = 0, n = 4 + r.nextInt(5); i < n; i++) {
                int d = r.nextBoolean() ? 1 : -1;
                double zz = lerp(r, end - 8, snout - 30), w = halfWide(zz);
                st.add(
                        new double[] {
                            d * w * lerp(r, 0.9, 0.96), zz, lerp(r, 1.8, 3.8), lerp(r, 3, 10)
                        });
            }
        }
        coves = cv.toArray(new double[0][]);
        spits = sp.toArray(new double[0][]);
        stacks = st.toArray(new double[0][]);
        ruin = new V(side * lerp(r, 16, 24), 0, lerp(r, -64, -48));
        pond = new V(-side * lerp(r, 20, 26), 0, lerp(r, -8, 12));
        pondR = lerp(r, 9, 12);
        eyeZ = snout - lerp(r, 46, 52);
        eyeY = WATER - lerp(r, 14, 18);
        mouthZ = eyeZ - 6;

        Part[] seg = new Part[7];
        seg[2] = part("back_2", null, new V(0, WATER - 6, 0), null, 0, 0, 0, 0.3, true);
        seg[2].sole = true;
        seg[1] = segment("back_1", seg[2], pivot(1));
        seg[0] = segment("head", seg[1], pivot(0));
        seg[3] = segment("back_3", seg[2], pivot(2));
        seg[4] = segment("back_4", seg[3], pivot(3));
        seg[5] = segment("stock", seg[4], pivot(4));
        seg[6] = segment("fluke", seg[5], pivot(5));
        for (int i = 0; i < 6; i++) {
            final int me = i;
            double lo = cuts[i] - bulge(i) - 2, hi = i == 0 ? snout + 4 : cuts[i - 1] + 2;
            seg[i].prims.add(
                    Prim.form(
                            new V(0, (WATER + 34) / 2 * s, (lo + hi) / 2 * s),
                            new V((wide + 6) * s, (WATER + 40) / 2 * s, (hi - lo) / 2 * s),
                            this::body));
            seg[i].only =
                    (x, y, zz) ->
                            owner(x / s, y / s, zz / s) == me
                                    && !(me == 0 && jaw(x / s, y / s, zz / s));
        }
        seg[6].prims.add(
                Prim.form(
                        new V(0, (WATER - 15) * s, (cuts[5] - 32) * s),
                        new V(70 * s, 12 * s, 40 * s),
                        this::fluke));
        seg[6].prims.add(
                Prim.form(
                        new V(0, (WATER + 34) / 2 * s, (cuts[5] + flukeR() / 2 - 2) * s),
                        new V(30 * s, (WATER + 40) / 2 * s, (flukeR() / 2 + 4) * s),
                        this::body));
        seg[6].only =
                (x, y, zz) ->
                        owner(x / s, y / s, zz / s) == 6 && zz / s > cuts[5] - 3
                                || fluke(x, y, zz) < 0;

        Part jaw =
                part(
                        "jaw",
                        seg[0],
                        new V(0, eyeY - 4, mouthZ),
                        new V(0, 0, 1),
                        3,
                        1,
                        0,
                        0.2,
                        false);
        jaw.rootLen = 0.5;
        jaw.rootR = 0.2;
        jaw.seat = 0.2;
        jaw.prims.add(
                Prim.form(
                        new V(0, (WATER / 2) * s, ((mouthZ + snout) / 2) * s),
                        new V((wide + 6) * s, (WATER / 2 + 4) * s, ((snout - mouthZ) / 2 + 4) * s),
                        this::body));
        jaw.only = (x, y, zz) -> owner(x / s, y / s, zz / s) == 0 && jaw(x / s, y / s, zz / s);

        for (int d = -1; d <= 1; d += 2) {
            double fz = cuts[0] - lerp(r, 4, 10);
            V hip = new V(d * (halfWide(fz) - 12), WATER - 26, fz),
                    out = new V(d * 0.86, -0.28, -0.42).norm(),
                    tip = hip.add(out.mul(lerp(r, 56, 64)));
            Part f =
                    part("flipper_" + (d > 0 ? "l" : "r"), seg[1], hip, out, 5, 1.5, 0, 0.2, false);
            f.rootLen = 1;
            f.rootR = 0.4;
            f.seat = 0.4;
            V across = new V(-out.z(), 0, out.x()).norm(), mid = hip.add(tip).mul(0.5);
            double l = tip.sub(hip).len();
            f.prims.add(
                    Prim.form(
                            mid.mul(s),
                            new V((l / 2 + 16) * s, (l / 2 * 0.45 + 10) * s, (l / 2 + 16) * s),
                            (x, y, zz) -> {
                                V v = new V(x / s, y / s, zz / s).sub(hip);
                                double u = v.dot(out) / l,
                                        w = v.dot(across),
                                        h = v.sub(out.mul(u * l)).sub(across.mul(w)).len();
                                if (u < -0.02 || u > 1.02) return 4 * s;
                                double
                                        b =
                                                14.5
                                                                * Math.sin(
                                                                        Math.PI
                                                                                * Math.min(
                                                                                        1,
                                                                                        0.2
                                                                                                + u
                                                                                                        * 0.92))
                                                        + 1.6,
                                        t = 6.2 * (1 - 0.65 * u) + 1.2,
                                        e = Math.abs(w) / b;
                                return e >= 1
                                        ? (Math.hypot((e - 1) * b, h) + 0.6) * s
                                        : (h - t * Math.sqrt(1 - e * e * 0.9)) * s;
                            }));
        }

        variety =
                String.format(
                        "hills %.2f high, the highest %s",
                        hillK, roll > 0.5 ? "towards its tail" : "towards its head");
        proportions =
                String.format(
                        "%.0f blocks from snout to fluke, its back %.0f wide, land %.0f long; %d"
                                + " hills, the breath %.0f over the water; %d grids for the body",
                        (snout - cuts[5] + 62) * s,
                        2 * wide * s,
                        (snout - 30 - end) * s,
                        hills.length,
                        hills[0][3] + 3,
                        parts.size());
        for (Part q : parts)
            q.holds =
                    q.name.startsWith("back")
                            ? "back"
                            : q.name.startsWith("flipper")
                                    ? "arms"
                                    : q.name.equals("stock") || q.name.equals("fluke")
                                            ? "legs"
                                            : "head";
        grow(seg[2], (int) Math.floor((WATER - 10) * s), (int) Math.ceil(6 * s));
    }

    private Part segment(String name, Part parent, double at) {
        Part q = part(name, parent, new V(0, -2, at), new V(0, 1, 0), 1.5, 1, 0, 0.3, true);
        q.rootLen = 0.3;
        q.rootR = 0.1;
        q.seat = 0.1;
        q.sole = true;
        return q;
    }

    private double arc(int i) {
        return 1.5 * Math.max(halfWide(cuts[i]), halfWide(cuts[i] - 20)) + 2;
    }

    double pivot(int i) {
        return cuts[i] - arc(i);
    }

    private double bulge(int i) {
        double a = arc(i), w = Math.max(halfWide(cuts[i]), halfWide(cuts[i] - 20)) + 6;
        return a - Math.sqrt(Math.max(0, a * a - w * w));
    }

    int owner(double x, double y, double z) {
        for (int i = 0; i < 5; i++) {
            double c = pivot(i), a = arc(i);
            if (z >= c && !(x * x + (z - c) * (z - c) < a * a)) return i;
        }
        double dy = y - flukeY(), dz = z - cuts[5];
        return dz >= 0 && dy * dy + dz * dz >= flukeR() * flukeR() ? 5 : 6;
    }

    private double flukeY() {
        return (belly(cuts[5]) + back(cuts[5])) / 2;
    }

    private double flukeR() {
        return (back(cuts[5]) - belly(cuts[5])) / 2 + 2;
    }

    @Override
    public V joint(Part q) {
        V j = super.joint(q);
        for (int i = 0; i < 7; i++)
            if (q.name.equals(names[i])) {
                if (i == 2) return j;
                int c = i < 2 ? i : i - 1;
                return i == 6
                        ? new V(0, flukeY() * scale + yShift, cuts[5] * scale)
                        : new V(0, (WATER - 6) * scale + yShift, pivot(c) * scale);
            }
        return j;
    }

    private boolean jaw(double x, double y, double z) {
        if (z < mouthZ) return false;
        double u = (z - mouthZ) / (snout - mouthZ);
        return y < eyeY - 2.5 - 3 * u + 4.5 * u * u;
    }

    private double halfWide(double z) {
        double widest = snout - 0.33 * (snout - cuts[5]);
        if (z > widest) {
            double u = Math.min(1, (z - widest) / (snout - widest));
            return wide * Math.pow(Math.max(0, 1 - Math.pow(u, 4.2)), 1 / 4.2) * (1 - 0.1 * u * u)
                    + 0.01;
        }
        double u = Math.min(1, (widest - z) / (widest - cuts[5]));
        return 9 + (wide - 9) * Math.pow(Math.max(0, 1 - Math.pow(u, 1.5)), 1.1);
    }

    private double belly(double z) {
        if (z > 75) {
            double u = (z - 75) / (snout - 75);
            return 28 * u * u;
        }
        if (z > -70) return 0;
        double u = (-70 - z) / (-70 - cuts[5]);
        return (WATER - 28) * u * u * (3 - 2 * u);
    }

    private double back(double z) {
        if (z > 0) return WATER + 1.2 - (z > snout - 30 ? 3 * (z - snout + 30) / 30 : 0);
        if (z > end - 20) return WATER + 1.2;
        double u = Math.min(1, (end - 20 - z) / 60);
        return WATER + 1.2 - 7 * u;
    }

    private double across(double x, double z) {
        return Math.abs(x) / halfWide(z);
    }

    private double inland(double x, double z) {
        double w = halfWide(z),
                side = x > lean ? 1 : -1,
                ends = KinematicRig.ease((snout - 26 - z) / 30) * KinematicRig.ease((z - end) / 34);
        double c =
                (0.8
                                + 0.12 * noise.fbm(z * 0.011 + side * 31 + salt, 3.3, side * 5, 3)
                                + ragged * 0.12 * noise.fbm(x * 0.05 + 30, 1.3, z * 0.05, 2))
                        * ends;
        double in = Math.min(c - Math.abs(x - lean) / w, 0.95 - Math.abs(x) / w);
        for (double[] v : coves)
            if (v[0] == side) {
                double cx = side * w * 0.86;
                in = Math.min(in, Math.max(in - 0.5, (Math.hypot(x - cx, z - v[1]) - v[2]) / w));
            }
        for (double[] p : spits) {
            double d = seg(x, z, p) - p[4] * (1 + 0.25 * noise.fbm(x * 0.2, 4, z * 0.2, 1));
            if (d < 0) in = Math.max(in, Math.min(-d / w, 0.6 * shore(x, z)));
        }
        return in;
    }

    private static double seg(double x, double z, double[] p) {
        double dx = p[2] - p[0],
                dz = p[3] - p[1],
                t =
                        Math.max(
                                0,
                                Math.min(
                                        1,
                                        ((x - p[0]) * dx + (z - p[1]) * dz) / (dx * dx + dz * dz)));
        return Math.hypot(x - p[0] - t * dx, z - p[1] - t * dz);
    }

    private double shore(double x, double z) {
        return beach
                * Math.max(
                        0,
                        -0.3
                                + 2.6
                                        * (0.5
                                                + 0.5
                                                        * noise.fbm(
                                                                z * 0.016 + salt,
                                                                x > lean ? 3 : 9,
                                                                2,
                                                                2)))
                * (1 - cliff(x, z));
    }

    private double cliff(double x, double z) {
        double c = 0;
        for (double[] m : hills)
            if (Math.abs(m[0]) > 0.4 * halfWide(m[1]) && Math.signum(m[0]) == Math.signum(x))
                c =
                        Math.max(
                                c,
                                1
                                        - KinematicRig.ease(
                                                (Math.hypot(x - m[0], (z - m[1]) * 0.8) / m[2]
                                                                - 0.75)
                                                        / 0.4));
        return c;
    }

    private double top(double x, double z) {
        double in = inland(x, z), y;
        if (in < 0) return WATER - 0.35 + 28 * in;
        double b = Math.max(0.012, shore(x, z)), cl = cliff(x, z), up = Math.min(1, in / b);
        y = WATER - 0.35 + 2.9 * up * (0.55 + 0.45 * up);
        double land = KinematicRig.ease((in - b * 0.7) / (0.2 - 0.17 * cl)), h = 0;
        for (double[] m : hills) {
            double d =
                    Math.hypot(x - m[0], (z - m[1]) * 0.8)
                            / (m[2] * (1 + 0.25 * noise.fbm(x * 0.05 + m[1], 2.5, z * 0.05, 2)));
            h = Math.max(h, m[3] * (d < 1 ? Math.pow(1 - d * d, 1.4) : 0));
        }
        y += land * (1 + h + (0.8 + 0.08 * h) * noise.fbm(x * 0.09 + 3, 7.7, z * 0.09, 3));
        if (z > cuts[0] + 20)
            y =
                    KinematicRig.lerp(
                            y,
                            WATER + 1.4 + 1.2 * noise.fbm(x * 0.15, 1, z * 0.15, 2),
                            KinematicRig.ease((z - cuts[0] - 20) / 25));
        double rb = Math.hypot((x - ruin.x()) / 15, (z - ruin.z()) / 15);
        if (rb < 1.6 && in > beach)
            y = KinematicRig.lerp(y, WATER + 3.2, 1 - KinematicRig.ease((rb - 1) / 0.6));
        double p = Math.hypot(x - pond.x(), (z - pond.z()) * 0.7) / pondR;
        if (p < 1.5)
            y =
                    Math.min(
                            y,
                            WATER
                                    - 3.5
                                    + 4.5 * Math.max(0, p - 0.55) / 0.95
                                    + 0.5 * noise.fbm(x * 0.3, 2, z * 0.3, 1));
        return y;
    }

    private double body(double bx, double by, double bz) {
        double s = scale, x = bx / s, y = by / s, z = bz / s;
        double w = halfWide(z),
                u = Math.abs(x) / w,
                lo = belly(z),
                hi = back(z),
                ry = (hi - lo) / 2,
                cy = lo + ry;
        double g = Math.pow(Math.pow(u, 2.3) + Math.pow(Math.abs(y - cy) / ry, 2.3), 1 / 2.3),
                hull = (g - 1) * Math.min(w, ry);
        double topY = top(x, z);
        double land = Math.max(y - topY, (u - 0.88) * w) * 0.85;
        if (y < cy) land = Math.max(land, (cy - y) * 0.85);
        double k = 7.0, h = Math.max(k - Math.abs(hull - land), 0) / k;
        double d = Math.min(hull, land) - h * h * k * 0.25;
        d = Math.min(d, stack(x, y, z));
        double v = Math.hypot(x - vent.x(), z - vent.z());
        if (v < 6) {
            double t = top(vent.x(), vent.z());
            if (y > t - 9) d = Math.max(d, (2.6 - v) * 0.9);
        }
        return Math.max(d, 0.4 - y) * s;
    }

    private double stack(double x, double y, double z) {
        double d = 1e9;
        for (double[] t : stacks) {
            double r0 =
                    t[2]
                            * (1 - 0.35 * Math.max(0, (y - WATER) / Math.max(1, t[3])))
                            * (1 + 0.3 * noise.fbm(x * 0.3, y * 0.3, z * 0.3, 2));
            double cyl =
                    Math.max(
                            Math.hypot(x - t[0], z - t[1]) - r0,
                            Math.max(y - WATER - t[3], (WATER - 10) - y));
            d = Math.min(d, cyl);
        }
        return d * 0.9;
    }

    private double fluke(double bx, double by, double bz) {
        double s = scale,
                x = bx / s,
                y = by / s,
                z = bz / s,
                c = cuts[5],
                ax = Math.abs(x),
                span = 61;
        if (ax > span + 2) return 6 * s;
        double u = ax / span,
                lead = c + 3 - 30 * Math.pow(u, 1.5),
                chord = 30 * Math.pow(Math.max(0, 1 - Math.pow(u, 2.6)), 0.55) + 0.5;
        double trail = lead - chord + Math.min(chord * 0.6, 11 * Math.exp(-Math.pow(ax / 7, 2)));
        if (lead - trail < 0.6) return 3 * s;
        double f = (lead - z) / (lead - trail);
        double t =
                (6.4 * (1 - 0.72 * u) + 0.75)
                                * (f < 0.28
                                        ? Math.sqrt(Math.max(0, f) / 0.28)
                                        : Math.pow(Math.max(0, (1 - f) / 0.72), 1.25))
                        + 0.5;
        double mid = WATER - 15 + 2.5 * u * u, along = Math.max(z - lead, trail - z);
        return Math.max(Math.max(along, Math.abs(y - mid) - t), ax - span) * s;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("belly", 0, -1, 0),
                new UndergroundChamber.Way("flank on the left", 1, -0.4, 0),
                new UndergroundChamber.Way("flank on the right", -1, -0.4, 0));
    }

    @Override
    String ledges() {
        return "up the beach, all round";
    }

    public double line() {
        return WATER * scale;
    }

    @Override
    public double keel() {
        return yShift;
    }

    public double broad() {
        return wide * scale;
    }

    public double[][] outline(int n) {
        double[][] o = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double z = snout - i * (snout - cuts[5] + 62) / n;
            o[i] =
                    new double[] {
                        z * scale,
                        (z < cuts[5] - 20 ? 36 : halfWide(Math.max(z, cuts[5])) + 3) * scale
                    };
        }
        return o;
    }

    public double front() {
        return snout * scale;
    }

    public double tailEnd() {
        return (cuts[5] - 62) * scale;
    }

    public double landHigh() {
        return (hills[0][3] + 3) * scale;
    }

    public V blowhole() {
        return new V(
                vent.x() * scale, (WATER + hills[0][3] + 3) * scale + yShift, vent.z() * scale);
    }

    @Override
    public double afloat() {
        return line() + keel();
    }

    @Override
    public boolean land(Part q) {
        return !q.name.equals("jaw") && !q.name.startsWith("flipper") && !q.name.equals("fluke");
    }

    double bendMost() {
        return 1.0;
    }

    @Override
    public int reach() {
        return (int) ((snout - cuts[5] + 70) * scale / 2) + 8;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.name.startsWith("back") && (y - yShift) / scale > WATER - 2.2;
    }

    @Override
    public int[] landmark() {
        int x = (int) Math.floor(ruin.x() * scale), z = (int) Math.floor(ruin.z() * scale);
        for (Part q : parts)
            if (q.name.startsWith("back"))
                for (int y = height + 2; y > 0; y--)
                    if (q.vox.containsKey(key(x, y, z)) && q.vox.get(key(x, y, z)) != COVER)
                        return new int[] {x, y, z};
        return null;
    }

    private int zone(int bx, int bz) {
        double in = inland((bx + 0.5) / scale, (bz + 0.5) / scale);
        return in < 0.01
                ? 0
                : in
                                < shore((bx + 0.5) / scale, (bz + 0.5) / scale)
                                        * (0.8 + 0.5 * noise.fbm(bx * 0.045, 1.5, bz * 0.045, 2))
                        ? 1
                        : 2;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        if (!q.name.startsWith("back") && !q.name.equals("head")) return false;
        double k = 1 / scale, px = x * k, pz = z * k;
        if (Math.hypot(px - ruin.x(), pz - ruin.z()) < 20
                || Math.hypot(px - vent.x(), pz - vent.z()) < 9
                || Math.hypot(px - pond.x(), (pz - pond.z()) * 0.7) < pondR * 1.2) return false;
        if (pz > cuts[0] + 18) return noise.u(x, 5, z) < 0.03;
        int what = zone(x, z);
        if (what == 0 || (y - yShift) / scale < WATER + 0.5) return false;
        double wood = noise.fbm(x * 0.04 * k + 60, 9.5, z * 0.04 * k, 2), u = noise.u(x, 3, z);
        return what == 2 ? wood > -0.05 || u < 0.08 : u < (wood > 0.1 ? 0.2 : 0.04);
    }

    @Override
    String grows(Part q, int x, int y, int z, String plant) {
        double u = noise.u(x + 77, y, z);
        if ((y - yShift + 1) / scale < WATER - 1.1)
            return skin.reef.isEmpty() || u > 0.5 ? null : skin.reef.pick(u * 2);
        if (!q.name.startsWith("back") && !q.name.equals("head")) return null;
        return switch (zone(x, z)) {
            case 0 -> null;
            case 1 -> skin.drift.isEmpty() || u > 0.1 ? null : skin.drift.pick(u * 10);
            default -> plant;
        };
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (layer == CORE) return null;
        boolean body = !q.name.startsWith("flipper") && !q.name.equals("fluke");
        if (body && stack(x, y, z) < 0.6)
            return y > WATER - 2
                    ? (layer == TOP && noise.u(bx, 4, bz) < 0.3
                            ? skin.sub.pick(u)
                            : skin.scute.pick(u))
                    : skin.accent.isEmpty() ? skin.scute.pick(u) : skin.accent.pick(u);
        if (body) {
            double t = top(x, z), under = t - y, v = Math.hypot(x - vent.x(), z - vent.z());
            if (v < 4.5 && y > t - 10) return v < 3.6 ? skin.beak.pick(u) : skin.scute.pick(u);
            if (under < 3.2 && under > -1.5 && y > WATER - 5 && across(x, z) < 0.99) {
                int what = zone(bx, bz);
                if (z > cuts[0] + 20 && what == 2)
                    return layer == TOP
                            ? (noise.u(bx, 9, bz) < 0.3 ? skin.beach.pick(u) : skin.scute.pick(u))
                            : skin.scute.pick(u);
                if (layer == TOP) return what < 2 ? skin.beach.pick(u) : null;
                if (what < 2) return under < 2.2 ? skin.beach.pick(u) : null;
                return layer == SIDE
                        ? (cliff(x, z) > 0.4 || q.vox.containsKey(key(bx, by + 2, bz))
                                ? null
                                : skin.sub.pick(u))
                        : null;
            }
            if (layer == NECK) return null;
        }
        if (body && q.name.equals("head") || q.name.equals("jaw")) {
            double ex = Math.abs(x) - halfWide(eyeZ) + 1.2,
                    ey = y - eyeY,
                    ez = z - eyeZ,
                    e = Math.sqrt(ex * ex * 0.5 + ey * ey + ez * ez * 0.7);
            if (e < 2.4)
                return e < 1.4
                        ? skin.eye.pick(0)
                        : skin.iris.isEmpty() ? skin.belly.pick(0) : skin.iris.pick(0);
            if (q.name.equals("jaw") && Math.abs(y - (eyeY - 2.5)) < 1.6 && layer == SIDE)
                return skin.beak.pick(u);
        }
        double lo = belly(z), mid = (lo + back(z)) / 2;
        boolean low = y < KinematicRig.lerp(lo, mid, 0.55) && (body || q.name.equals("jaw"));
        if (low && z > -60)
            return Math.floorMod((int) Math.floor(x * 1.0 / 2.2), 2) == 0
                    ? skin.band.pick(u)
                    : skin.belly.pick(u);
        if (low) return skin.belly.pick(u);
        if (q.name.startsWith("flipper") || q.name.equals("fluke")) {
            if (!q.vox.containsKey(key(bx, by - 1, bz)) && noise.u(bx, by, bz) < 0.7)
                return skin.belly.pick(u);
        }
        double f = 0.11 / Math.max(1, s * 0.7), bar = noise.fbm(bx * f + 50, by * f, bz * f - 9, 2);
        if (!skin.accent.isEmpty() && bar > (body ? 0.3 : 0.5)) return skin.accent.pick(u);
        if (bar < -0.42) return skin.band.pick(u);
        return skin.leg.pick(u);
    }
}
