package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class MothShape extends TitanShape {
    public static final double MIN = 0.8, MAX = 1.3;
    static final double B = 13;
    public static final String SLATE = "Rock_Slate",
            ASH = "Soil_Ash",
            PALE = "Soil_Sand_Ashen",
            WARM = "Rock_Volcanic",
            BLACK = "Rock_Magma_Cooled",
            BRANCH = "Wood_Burnt_Trunk_Full",
            EYE = "Rock_Volcanic_Cracked_Incandescent";
    static final String[][] SPOT = {
        {"Rock_Crystal_Yellow_Block", "Rock_Crystal_Red_Block"},
        {"Rock_Volcanic_Cracked_Lava", "Rock_Crystal_Red_Block"},
        {PALE, "Rock_Crystal_Yellow_Block"}
    };
    static final String[] SPOT_NAME = {"orange", "red", "yellow"},
            PATTERN = {"banded", "mottled", "veined", "dark apex"},
            ANTENNA = {"fern", "comb", "forked branch"};
    final double S, span, depth, Fx, za, Tx, Tz, Hx, FY, HY;
    final int spot, pattern, antenna;
    final double[] cutF;
    final double spotX, spotZ, spotR;
    private final double[][] fore, hind;
    private final List<double[]> twigs = new ArrayList<>();
    private final V headAt;
    private final List<double[]> lumps = new ArrayList<>();

    public MothShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.of("moth"), skin, seed, scale, cls);
    }

    public static MothShape geodedrifter(TitanSkin skin, long seed, double scale, String cls) {
        return new MothShape(TitanSpecies.of("geodedrifter"), skin, seed, scale, cls);
    }

    private MothShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale * sized(seed))),
                cls == null ? "titan" : cls);
        S = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 2203);
        spot = r.nextInt(SPOT.length);
        pattern = r.nextInt(PATTERN.length);
        antenna = r.nextInt(ANTENNA.length);
        span = lerp(r, 0.92, 1.08);
        depth = lerp(r, 0.9, 1.1);
        double antL = lerp(r, 15, 19), hook = lerp(r, 0.85, 1.15);

        FY = B + 5.0;
        HY = B + 1.4;
        Fx = 50 * span;
        za = lerp(r, -2.5, 2.0) * hook;
        Tx = 0.68 * Fx;
        Tz = -27 * depth;
        Hx = 33 * span;
        cutF = new double[] {5.6, 19, 34, Fx + 4};
        fore =
                smooth(
                        new double[][] {
                            {5.6, 6.6},
                            {18, 6.6},
                            {32, 5.2},
                            {Fx - 5, za + 2.6},
                            {Fx, za},
                            {Fx - 2.5, za - 8 * depth},
                            {Tx + 7, Tz + 8 * depth},
                            {Tx, Tz},
                            {Tx * 0.62, Tz * 0.78},
                            {13, -10 * depth},
                            {5.6, -5.2}
                        },
                        10);
        hind =
                smooth(
                        new double[][] {
                            {5.6, 0.8},
                            {Hx * 0.55, -0.6},
                            {Hx, -7 * depth},
                            {Hx * 0.97, -19 * depth},
                            {Hx * 0.74, -29 * depth},
                            {Hx * 0.44, -33.5 * depth},
                            {Hx * 0.2, -25 * depth},
                            {5.6, -10}
                        },
                        10);
        spotX = Hx * 0.56;
        spotZ = -21 * depth;
        spotR = lerp(r, 6.4, 7.6);
        Random lr = new Random(seed * 7177 + 5);
        for (int d = -1; d <= 1; d += 2)
            for (int i = 0, n = 3 + lr.nextInt(3), tries = 0; i < n && tries < 200; tries++) {
                double x = lerp(lr, 9, Fx - 9), z = lerp(lr, Tz + 4, 4), rr = lerp(lr, 1.8, 3.2);
                if (sd(fore, x, z) > -rr - 3) continue;
                lumps.add(new double[] {d * x, z, rr, lerp(lr, 1.2, 2.4)});
                i++;
            }

        Part body = part("body", null, new V(0, B, 0), null, 0, 0, 0, 0.5, true);
        body.ell(p(0, B, 0), 6.2, 6.4, 8.6);
        body.ell(p(0, B + 2.4, -1.5), 5.0, 4.6, 7.0);
        for (int d = -1; d <= 1; d += 2) body.ell(p(d * 4.4, FY - 1.6, 0.5), 2.8, 2.8, 6.6);
        Part collar =
                part(
                        "neck_1",
                        body,
                        new V(0, B + 0.6, 7.4),
                        new V(0, 0, 1),
                        3.6,
                        1.0,
                        3.8,
                        0.5,
                        false);
        collar.rootLen = 1.0;
        collar.rootR = 0.6;
        collar.seat = 0.6;
        collar.cap(p(0, B + 0.9, 8.0), p(0, B + 0.5, 10.6), 5.4, 4.8);

        headAt = new V(0, B - 0.4, 14.6);
        Part head =
                part(
                        "head",
                        collar,
                        new V(0, B + 0.2, 11.0),
                        new V(0, -0.15, 1).norm(),
                        3.4,
                        0.8,
                        3.6,
                        0.3,
                        false);
        head.rootLen = 0.8;
        head.rootR = 0.5;
        head.seat = 0.5;
        head.ell(p(headAt), 4.6, 4.4, 4.0);
        head.ell(p(headAt.add(new V(0, -2.2, 2.4))), 2.6, 2.0, 2.2);
        for (int d = -1; d <= 1; d += 2)
            head.ell(p(headAt.add(new V(d * 3.6, 0.2, 0.8))), 2.5, 2.8, 2.6);
        for (int d = -1; d <= 1; d += 2) {
            V j = headAt.add(new V(d * 1.8, 3.4, 1.6)), a = new V(d * 0.42, 0.62, 0.66).norm();
            Part an = part("antenna_" + (d > 0 ? "l" : "r"), head, j, a, 1.5, 0.8, 1.2, 0.0, false);
            an.rootLen = 0.6;
            an.rootR = 0.3;
            an.seat = 0.3;
            antenna(an, j, a, d, antL, new Random(seed * 977 + d));
        }

        for (int d = -1; d <= 1; d += 2) {
            final int to = d;
            Part in = body;
            Part first = null;
            for (int i = 0; i < 3; i++) {
                double x0 = cutF[i], x1 = cutF[i + 1], zm = mid(fore, x0 + 0.5);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                new V(d * x0, FY, zm),
                                new V(d, 0, 0),
                                i == 0 ? 1.8 : 1.5,
                                1.0,
                                i == 0 ? 2.4 : 2.0,
                                0.0,
                                i == 0);
                final int me = i;
                q.prims.add(
                        Prim.form(
                                new V(d * (x0 + x1) / 2 * S, FY * S, -10 * S),
                                new V(((x1 - x0) / 2 + 3) * S, 6 * S, 26 * S),
                                (bx, by, bz) -> foreWing(bx / S, by / S, bz / S) * S));
                q.only = (x, y, z) -> x * to > 0 && plate(Math.abs(x / S)) == me;
                q.neckWide = (i == 0 ? 6.0 : 5.0) * S;
                q.rootLen = 1.0;
                q.rootR = 0.2;
                q.seat = i == 0 ? 0.8 : 0.1;
                q.tallest = (int) Math.round(2 * Math.sqrt(S)) + 1;
                if (i == 0) first = q;
                in = q;
            }
            double hz = mid(hind, 6.0);
            Part h =
                    part(
                            "hindwing_" + (d > 0 ? "l" : "r"),
                            first,
                            new V(d * 5.6, HY, hz),
                            new V(d, 0, 0),
                            1.5,
                            1.0,
                            1.1,
                            0.0,
                            false);
            h.prims.add(
                    Prim.form(
                            new V(d * (Hx / 2 + 3) * S, HY * S, -16 * S),
                            new V((Hx / 2 + 4) * S, 5 * S, 21 * S),
                            (bx, by, bz) -> hindWing(bx / S, by / S, bz / S) * S));
            h.only = (x, y, z) -> x * to > 0 && Math.abs(x / S) > 5.8;
            h.neckWide = 4.0 * S;
            h.rootLen = 0.8;
            h.rootR = 0.2;
            h.seat = 0.2;
            h.tallest = 1;
        }

        V tj = new V(0, B - 1.4, -7.4), back = new V(0, -0.1, -1).norm();
        Part tail = part("tail", body, tj, back, 3.0, 1.0, 3.4, 0.3, false);
        tail.rootLen = 1.0;
        tail.rootR = 0.4;
        tail.seat = 0.4;
        for (int i = 0; i < 4; i++) {
            double z = -9.2 - 3.3 * i;
            tail.ell(p(0, B - 1.8 - 0.25 * i, z), 5.0 - 0.15 * i, 3.4, 2.4);
        }
        tail.cap(p(0, B - 1.6, -8), p(0, B - 2.6, -20.5), 4.4, 4.0);
        V tj2 = new V(0, B - 2.8, -21.0);
        Part tail2 = part("tail_2", tail, tj2, back, 2.6, 1.0, 2.8, 0.3, false);
        tail2.rootLen = 0.8;
        tail2.rootR = 0.3;
        tail2.seat = 0.3;
        for (int i = 0; i < 3; i++) {
            double z = -22.6 - 3.2 * i;
            tail2.ell(p(0, B - 3.1 - 0.3 * i, z), 4.0 - 0.6 * i, 2.9 - 0.3 * i, 2.2);
        }
        tail2.cap(p(0, B - 3.0, -22), p(0, B - 4.0, -31.5), 3.6, 1.4);

        String[][] names = {{"leg_l", "leg_r"}, {"leg_l1", "leg_r1"}, {"leg_l2", "leg_r2"}};
        double[][][] at = {
            {{4.4, B - 4.4, -3.2}, {13.0, B - 2.2, -6.2}, {17.0, 2.0, -9.4}, {18.6, 0, -12.6}},
            {{4.0, B - 4.0, 5.8}, {11.0, B - 3.2, 9.8}, {13.6, 2.0, 14.4}, {14.6, 0, 17.2}},
            {{4.8, B - 4.8, 1.2}, {13.6, B - 2.6, 2.6}, {18.4, 2.0, 3.8}, {20.2, 0, 4.8}}
        };
        for (int i = 0; i < 3; i++)
            for (int k = 0; k < 2; k++) {
                int d = k == 0 ? 1 : -1;
                V hip = mx(at[i][0], d),
                        knee = mx(at[i][1], d),
                        ank = mx(at[i][2], d),
                        toe = mx(at[i][3], d);
                V ua = knee.sub(hip).norm(), la = ank.sub(knee).norm();
                Part up = part(names[i][k] + "_upper", body, hip, ua, 1.6, 0.8, 1.8, 0.0, false);
                up.rootLen = 0.8;
                up.rootR = 0.4;
                up.seat = 0.4;
                up.cap(p(hip.add(ua.mul(0.8))), p(knee), 1.9, 1.4);
                Part lo = part(names[i][k] + "_lower", up, knee, la, 1.5, 0.6, 1.5, 0.0, false);
                lo.rootLen = 0.6;
                lo.rootR = 0.2;
                lo.seat = 0.3;
                lo.cap(p(knee.add(la.mul(0.6))), p(ank), 1.3, 1.0);
                for (int sp = 1; sp <= 2; sp++) {
                    V c = knee.add(ank.sub(knee).mul(0.35 * sp));
                    lo.cap(p(c), p(c.add(new V(d * 1.2, 0.6, -0.4))), 0.6, 0.5);
                }
                if (i == 0) {
                    Part ft =
                            part(
                                    names[i][k] + "_foot",
                                    lo,
                                    ank,
                                    toe.sub(ank).norm(),
                                    1.5,
                                    0.5,
                                    1.3,
                                    0.0,
                                    false);
                    ft.rootLen = 0.4;
                    ft.rootR = 0.2;
                    ft.seat = 0.2;
                    ft.sole = true;
                    ft.cap(p(ank), p(toe.add(new V(0, 0.7, 0))), 1.1, 0.8);
                    ft.cap(
                            p(toe.add(new V(0, 0.7, 0))),
                            p(toe.add(new V(d * 0.6, 0.4, -1.4))),
                            0.8,
                            0.6);
                } else {
                    lo.cap(p(ank), p(toe.add(new V(0, 0.7, 0))), 1.0, 0.8);
                    lo.sole = true;
                }
            }

        variety =
                String.format(
                        "%s eye-spots, %s forewings, %s antennae, span %.2f, depth %.2f",
                        SPOT_NAME[spot], PATTERN[pattern], ANTENNA[antenna], span, depth);
        proportions =
                String.format(
                        "size %.2f, %.0f across its wings, %.0f long, forewing %.0f x %.0f,"
                                + " hindwing %.0f, eye-spot %.1f wide, antennae %.0f",
                        sized(seed), 2 * Fx, 14.6 + 4 + 31.5, Fx, -Tz, Hx, 2 * spotR, antL);
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_") || q.name.startsWith("tail")
                                    ? "legs"
                                    : q.name.contains("wing_") ? "arms" : "head";
        grow(body, (int) Math.ceil((B + 4) * scale), (int) Math.floor((B - 4) * scale));
    }

    private void antenna(Part an, V j, V a, int d, double len, Random r) {
        V side = new V(d * 0.92, 0, -0.38).norm();
        V upv = new V(-a.x() * a.y(), 1 - a.y() * a.y(), -a.z() * a.y()).norm();
        int n = 12;
        V prev = j;
        for (int i = 1; i <= n; i++) {
            double t = (double) i / n, bend = antenna == 1 ? 3.2 * t * t : 1.4 * t * t;
            V at =
                    j.add(a.mul(len * t))
                            .sub(upv.mul(bend))
                            .add(side.mul(antenna == 1 ? 1.6 * t * t : 0));
            double rr = KinematicRig.lerp(0.95, 0.6, t);
            if (antenna == 2 && t > 0.56) {
                if (prev != null)
                    for (int f = -1; f <= 1; f += 2) {
                        V fork = side.mul(f * 0.55).add(a).norm();
                        V b0 = j.add(a.mul(len * 0.56)),
                                b1 = b0.add(fork.mul(len * 0.5)).sub(upv.mul(1.2));
                        an.cap(p(b0), p(b1), 0.8, 0.55);
                        twigs.add(new double[] {b0.x(), b0.y(), b0.z(), b1.x(), b1.y(), b1.z()});
                        for (int k = 1; k <= 2; k++) {
                            V c = b0.add(b1.sub(b0).mul(0.4 * k)),
                                    e = c.add(side.mul(-f * 2.2)).add(fork.mul(1.0));
                            an.cap(p(c), p(e), 0.6, 0.5);
                            twigs.add(new double[] {c.x(), c.y(), c.z(), e.x(), e.y(), e.z()});
                        }
                    }
                prev = null;
                break;
            }
            an.cap(p(prev), p(at), rr + 0.1, rr);
            twigs.add(new double[] {prev.x(), prev.y(), prev.z(), at.x(), at.y(), at.z()});
            if (i >= 2 && i < n && antenna != 2) {
                double l =
                        antenna == 0
                                ? 4.6 * Math.sin(Math.PI * Math.min(1, 0.15 + t))
                                : 1.9 - 0.8 * t;
                for (int f = -1; f <= 1; f += 2) {
                    V b = side.mul(f).mul(0.8).add(a.mul(0.5)).norm(), e = at.add(b.mul(l));
                    an.cap(p(at), p(e), 0.6, 0.5);
                    twigs.add(new double[] {at.x(), at.y(), at.z(), e.x(), e.y(), e.z()});
                }
            } else if (antenna == 2 && i % 3 == 0) {
                V e = at.add(side.mul(i % 2 == 0 ? 1.8 : -1.8)).add(a.mul(0.6));
                an.cap(p(at), p(e), 0.6, 0.5);
            }
            prev = at;
        }
    }

    private static V mx(double[] v, int d) {
        return new V(d * v[0], v[1], v[2]);
    }

    private static double[][] smooth(double[][] c, int k) {
        int n = c.length;
        double[][] o = new double[n * k][];
        for (int i = 0; i < n; i++) {
            double[] p0 = c[(i - 1 + n) % n], p1 = c[i], p2 = c[(i + 1) % n], p3 = c[(i + 2) % n];
            for (int s = 0; s < k; s++) {
                double t = (double) s / k, t2 = t * t, t3 = t2 * t;
                double[] q = new double[2];
                for (int a = 0; a < 2; a++)
                    q[a] =
                            0.5
                                    * (2 * p1[a]
                                            + (-p0[a] + p2[a]) * t
                                            + (2 * p0[a] - 5 * p1[a] + 4 * p2[a] - p3[a]) * t2
                                            + (-p0[a] + 3 * p1[a] - 3 * p2[a] + p3[a]) * t3);
                o[i * k + s] = q;
            }
        }
        return o;
    }

    static double sd(double[][] poly, double x, double z) {
        double d = 1e18;
        boolean in = false;
        for (int i = 0, j = poly.length - 1; i < poly.length; j = i++) {
            double ax = poly[j][0],
                    az = poly[j][1],
                    bx = poly[i][0],
                    bz = poly[i][1],
                    ex = bx - ax,
                    ez = bz - az;
            double t =
                    Math.max(0, Math.min(1, ((x - ax) * ex + (z - az) * ez) / (ex * ex + ez * ez)));
            double dx = x - ax - t * ex, dz = z - az - t * ez;
            d = Math.min(d, dx * dx + dz * dz);
            if ((az > z) != (bz > z) && x < ax + (z - az) * ex / (bz - az)) in = !in;
        }
        return (in ? -1 : 1) * Math.sqrt(d);
    }

    private static double mid(double[][] poly, double x) {
        double lo = 1e9, hi = -1e9;
        for (double z = 12; z > -45; z -= 0.25)
            if (sd(poly, x, z) < 0) {
                lo = Math.min(lo, z);
                hi = Math.max(hi, z);
            }
        return lo > hi ? 0 : (lo + hi) / 2;
    }

    int plate(double x) {
        return x < cutF[1] ? 0 : x < cutF[2] ? 1 : 2;
    }

    private double foreWing(double bx, double y, double z) {
        double x = Math.abs(bx), e = sd(fore, x, z) + ragged(x, z);
        if (x < 5.0) return 9;
        double t = KinematicRig.lerp(3.0, 1.8, KinematicRig.clamp((x - 5) / (Fx - 5), 0, 1)),
                up = y - FY;
        double half =
                t / 2
                        + (up > 0 && e < -2.5
                                ? column(x, z) * KinematicRig.clamp((-e - 2.5) / 2, 0, 1)
                                        + lump(bx, z)
                                : 0);
        return Math.max(e, Math.abs(up) - half);
    }

    private double hindWing(double bx, double y, double z) {
        double x = Math.abs(bx),
                e = sd(hind, x, z) + 0.66 * noise.fbm(x * 0.28 + 5, 2, z * 0.28, 2);
        double t = KinematicRig.lerp(2.4, 1.6, KinematicRig.clamp((x - 5) / (Hx - 5), 0, 1));
        return Math.max(e, Math.abs(y - HY) - t / 2);
    }

    double column(double x, double z) {
        double c = 4.2, qx = x / (c * 0.866), qz = z / c - 0.5 * Math.floor(qx);
        int ix = (int) Math.floor(qx), iz = (int) Math.floor(qz);
        double h = noise.u(ix, 91, iz);
        return h < 0.22 ? 2.0 : h < 0.55 ? 1.0 : 0;
    }

    double ragged(double x, double z) {
        double e =
                1.7 * noise.fbm(x * 0.17 + 5, 2, z * 0.17, 3)
                        + 0.7 * noise.fbm(x * 0.6 + 1, 4, z * 0.6, 1);
        int ix = (int) Math.floor(x / 5.5), iz = (int) Math.floor(z / 5.5);
        for (int a = ix - 1; a <= ix + 1; a++)
            for (int b = iz - 1; b <= iz + 1; b++) {
                if (noise.u(a, 33, b) > 0.3) continue;
                double cx = (a + noise.u(a, 34, b)) * 5.5,
                        cz = (b + noise.u(a, 35, b)) * 5.5,
                        r = 2 + 2.2 * noise.u(a, 36, b);
                e = Math.max(e, r - Math.hypot(x - cx, z - cz));
            }
        return e;
    }

    double lump(double bx, double z) {
        double h = 0;
        for (double[] l : lumps) {
            if (l[0] * bx <= 0) continue;
            double d = Math.hypot(bx - l[0], z - l[1]) / l[2];
            if (d < 1) h = Math.max(h, l[3] * Math.sqrt(1 - d * d) + 0.3 * noise.fbm(bx, 6, z, 1));
        }
        return h;
    }

    @Override
    String grows(Part q, int x, int y, int z, String plant) {
        if (!q.name.startsWith("wing_") && !q.name.equals("body")) return null;
        double bx = (x + 0.5) / scale, bz = (z + 0.5) / scale;
        return q.name.startsWith("wing_") && lump(bx, bz) > 0.4 ? "Rubble_Slate" : plant;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("back", 0, 1, 0),
                new UndergroundChamber.Way("belly", 0, -1, 0.1));
    }

    @Override
    public int reach() {
        return (int) ((Fx + 6) * scale) + 8;
    }

    @Override
    void planned() {
        for (Part q : parts)
            if (!q.name.equals("body") && !q.name.startsWith("wing_"))
                for (long k : q.vox.keySet()) clear.add(key(kx(k), ky(k) + 1, kz(k)));
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale,
                x = (bx + 0.5) / s,
                y = (by - yShift + 0.5) / s,
                z = (bz + 0.5) / s,
                ax = Math.abs(x);
        boolean upOpen = !q.vox.containsKey(key(bx, by + 1, bz)),
                downOpen = !q.vox.containsKey(key(bx, by - 1, bz));
        String n = q.name;
        if (n.startsWith("wing_")) {
            if (layer == CORE || layer == SUB) return SLATE;
            if (upOpen && y > FY)
                return lump(x, z) > 0.5 ? (u > 0.45 ? SLATE : WARM) : fore(ax, z, u);
            if (downOpen && y < FY) return noise.fbm(ax * 0.2, 3, z * 0.2, 2) > 0.3 ? BLACK : SLATE;
            return SLATE;
        }
        if (n.startsWith("hindwing_")) {
            if (layer == CORE || layer == SUB) return WARM;
            if (upOpen && y > HY) return hind(ax, z, u);
            return downOpen ? BLACK : SLATE;
        }
        if (n.startsWith("antenna_")) return BRANCH;
        if (n.startsWith("leg_")) return n.endsWith("_upper") && upOpen ? ASH : BLACK;
        if (n.equals("head")) {
            V h = headAt;
            for (int d = -1; d <= 1; d += 2) {
                double e =
                        Math.hypot(
                                Math.hypot(x - h.x() - d * 3.6, y - h.y() - 0.2), z - h.z() - 0.8);
                if (e < 2.9 && d * x > 2.2) return EYE;
            }
            return upOpen ? ASH : SLATE;
        }
        if (n.startsWith("tail")) {
            double ring = (-z - 9.2 + 1.65) / 3.3, f = ring - Math.floor(ring);
            if (downOpen && !upOpen) return BLACK;
            return f < 0.28 ? ASH : SLATE;
        }
        if (layer == CORE || layer == SUB) return SLATE;
        if (upOpen && (layer == TOP || y > B + 2)) return ASH;
        double t = noise.fbm(x * 0.35, y * 0.5, z * 0.35, 2);
        return t > 0.35 ? PALE : t > -0.2 ? ASH : SLATE;
    }

    private String fore(double x, double z, double u) {
        double w = (x - 5.6) / (Fx - 5.6) - 0.16 * (z - 2) / -Tz;
        double wave = 0.022 * Math.sin(z * 0.75 + x * 0.1);
        double margin = -sd(fore, x, z);
        if (margin < 2.0) return SLATE;
        switch (pattern) {
            case 0 -> {
                if (Math.abs(w - 0.30 + wave) < 0.035 || Math.abs(w - 0.62 - wave) < 0.035)
                    return SLATE;
                if (w > 0.66 && w < 0.78) return u > 0.45 ? SLATE : BLACK;
                double rs = Math.hypot(x - Fx * 0.48, z + 6);
                if (rs > 2.0 && rs < 3.6) return SLATE;
                return u > 0.62 ? SLATE : ASH;
            }
            case 1 -> {
                double m = noise.fbm(x * 0.16, 17, z * 0.16, 3);
                return m > 0.4 ? BLACK : m < -0.25 ? SLATE : ASH;
            }
            case 2 -> {
                double a = Math.atan2(z - 0.5, x - 5.6),
                        k = a / Math.toRadians(11) + 0.3 * Math.sin(Math.hypot(x, z) * 0.12);
                return Math.abs(k - Math.round(k)) < 0.16 && Math.hypot(x - 5.6, z) > 9
                        ? SLATE
                        : ASH;
            }
            default -> {
                double ap = Math.hypot(x - Fx, z - za);
                if (ap < Fx * 0.3 && w > 0.62) return BLACK;
                return u > 0.55 ? SLATE : ASH;
            }
        }
    }

    private String hind(double x, double z, double u) {
        double e = Math.hypot(x - spotX, (z - spotZ) * 0.95), R = spotR;
        if (e < R) {
            if (e < 0.24 * R)
                return Math.hypot(x - spotX - 0.8, z - spotZ - 0.8) < 1.0 ? PALE : BLACK;
            if (e < 0.42 * R) return SPOT[spot][0];
            if (e < 0.78 * R) return SPOT[spot][1];
            return BLACK;
        }
        double margin = -sd(hind, x, z);
        if (margin < 2.2) return SLATE;
        if (x < 10) return ASH;
        return u > 0.7 ? SLATE : WARM;
    }

    static double sized(long seed) {
        return 0.88 + 0.24 * new Random(seed * 6151 + 41).nextDouble();
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    public boolean marksThin() {
        return false;
    }
}
