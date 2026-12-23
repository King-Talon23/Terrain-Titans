package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class RexShape extends TitanShape {
    public static final String[] TAIL = {"tail1", "tail2", "tail3", "tail4"};
    public static final double MIN = 1.2, MAX = 1.4;
    final double skullL, legL, tailL, chest, dirt;
    final boolean blocky, crest;
    final int ribs;
    private final V heart;
    static double KMIN = Double.parseDouble(System.getProperty("rex.kmin", "0.72")),
            DEEP = Double.parseDouble(System.getProperty("rex.deep", "16.5")),
            LACE = Double.parseDouble(System.getProperty("rex.lace", "8")),
            LR = Double.parseDouble(System.getProperty("rex.lr", "0.45")),
            RR = Double.parseDouble(System.getProperty("rex.rr", "0.8")),
            SLANT = Double.parseDouble(System.getProperty("rex.slant", "0.12")),
            ZS = Double.parseDouble(System.getProperty("rex.zs", "0.6"));
    private final List<V> spine = new ArrayList<>();
    final List<V> eyes = new ArrayList<>();

    public RexShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.of("rex"),
                skin,
                seed,
                scale = Math.max(MIN, Math.min(MAX, scale)),
                cls == null ? TitanHealthConfig.classFor(30 * scale) : cls);
        Random r = new Random(seed * 0x5DEECE66DL + 307);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4909);
        double sail = lerp(rv, 0.7, 1.9),
                dirtMore = lerp(rv, 0.5, 1.8),
                skullMore = lerp(rv, 0.95, 1.08);
        blocky = rv.nextBoolean();
        crest = rv.nextBoolean();
        skullMore *= blocky ? 0.84 : 1.28;
        skullL = lerp(r, 0.92, 1.1) * skullMore;
        legL = lerp(r, 0.95, 1.08);
        tailL = lerp(r, 0.9, 1.12);
        chest = lerp(r, 0.92, 1.1);
        dirt = lerp(r, 0.12, 0.26) * dirtMore;
        ribs = 7;
        variety =
                String.format(
                        (blocky ? "short heavy skull" : "long skull")
                                + (crest ? " with a crest" : "")
                                + ", spine ridge %.2f high, earth on its bones %.2f, skull %.2f",
                        sail,
                        dirt,
                        skullL);
        double H = 17 * legL;

        double[][] sp = {
            {-6, H + 1.6},
            {-2, H + 2.4},
            {2, H + 2.9},
            {6, H + 3.1},
            {10, H + 3.4},
            {13.5, H + 4.4},
            {16, H + 5.8}
        };
        for (double[] q : sp) spine.add(new V(0, q[1], q[0]));
        Part torso = part("torso", null, new V(0, H + 2, 4), null, 0, 0, 0, 0.05, false);
        for (int i = 0; i + 1 < spine.size(); i++)
            torso.cap(spine.get(i), spine.get(i + 1), 1.35, 1.3);
        for (double z = -5.5; z <= 15; z += 1.7) {
            V c = along(z);
            torso.ell(c, 1.55, 1.45, 0.75);
            double tall = (3.2 - 0.06 * Math.abs(z - 4)) * sail;
            torso.cap(c.add(new V(0, 0.8, 0)), c.add(new V(0, tall, -0.9)), 0.55, 0.35);
        }
        for (int d = -1; d <= 1; d += 2) torso.ell(new V(d * 2.3, H + 1.2, -1.5), 1.0, 3.0, 5.2);
        torso.cap(new V(0, H - 2.6, 0.5), new V(0, H - 8.6, 5.0), 0.95, 0.8);
        torso.ell(new V(0, H - 9.0, 4.6), 1.3, 1.0, 2.8);
        torso.cap(new V(0, H - 2.4, -3.8), new V(0, H - 7.0, -7.2), 0.75, 0.5);
        double z0 = 0.8 + ZS,
                z1 = 14.2 + ZS * 0.4,
                step = (z1 - z0) / (ribs - 1),
                deepest = DEEP * chest,
                low = 0;
        double rr = Math.max(0.55, RR / scale);
        V[][][] hoop = new V[ribs][2][];
        for (int i = 0; i < ribs; i++) {
            double z = z0 + i * step,
                    k = 1 - Math.pow((z - 6.5) / 8.5, 2),
                    dd = deepest * Math.max(KMIN, k),
                    w = 6.8 * chest * Math.max(0.6, k);
            V top = along(z);
            for (int d = -1; d <= 1; d += 2) {
                double sl = SLANT;
                V a = top.add(new V(d * 1.2, -0.6, 0)),
                        b = top.add(new V(d * w * 0.85, -2.2, -0.3 - 0.6 * sl)),
                        c = top.add(new V(d * w, -2.2 - dd * 0.55, -0.8 - dd * 0.55 * sl)),
                        e = top.add(new V(d * w * 0.55, -2.2 - dd, -1.3 - dd * sl));
                torso.cap(a, b, rr, rr * 0.95);
                torso.cap(b, c, rr * 0.95, rr * 0.9);
                torso.cap(c, e, rr * 0.9, rr * 0.8);
                hoop[i][d < 0 ? 0 : 1] = new V[] {a, b, c, e};
                low = Math.min(low, e.y());
            }
            V e0 = top.add(new V(0, -2.2 - dd, -1.3 - dd * SLANT));
            torso.cap(e0.add(new V(-w * 0.55, 0, 0)), e0.add(new V(w * 0.55, 0, 0)), 0.36, 0.36);
        }
        double lr = Math.max(0.25, LR / scale);
        int rows = (int) Math.ceil(hoopLength(hoop[ribs / 2][0]) * scale / LACE);
        for (int j = 0; j <= rows; j++) {
            double u = (j + 0.5) / (rows + 1);
            for (int sd = 0; sd < 2; sd++)
                for (int i = 0; i + 1 < ribs; i++)
                    lace(torso, at(hoop[i][sd], u), at(hoop[i + 1][sd], u), lr);
            for (int i : new int[] {0, ribs - 1})
                lace(torso, at(hoop[i][0], u), at(hoop[i][1], u), lr);
        }
        for (int i = 0; i + 1 < ribs; i++)
            lace(
                    torso,
                    at(hoop[i][0], 1).add(at(hoop[i][1], 1)).mul(0.5),
                    at(hoop[i + 1][0], 1).add(at(hoop[i + 1][1], 1)).mul(0.5),
                    lr);
        double hr = Math.max(1, 2.9 / (2.0 * scale));
        heart = new V(0, along(7.5).y() - 1.35 - 1.5 * hr, 7.5);
        torso.ell(heart, 2.0 * hr, 1.9 * hr, 2.6 * hr);
        torso.cap(heart.add(new V(0, 2.0, 0)), along(7.5).add(new V(0, -1, 0)), 0.7, 0.6);

        V nb = along(15.5), sk = new V(0, H + 9.5, 20.5);
        double L = 15 * skullL;
        Part head = part("head", torso, nb, sk.sub(nb).norm(), 1.6, 1.2, 2.2, 0.05, false);
        head.rootLen = 1.0;
        head.rootR = 0.5;
        head.seat = 0.8;
        V n1 = nb.add(new V(0, 2.6, 1.6)), n2 = sk.add(new V(0, -1.2, -1.2));
        head.cap(nb.add(sk.sub(nb).norm().mul(1.3)), n1, 1.25, 1.2);
        head.cap(n1, n2, 1.2, 1.15);
        head.cap(n1, n1.add(new V(0, 2.4, -1.2)), 0.5, 0.35);
        V back = sk, snout = sk.add(new V(0, -2.2, L));
        head.ell(back.add(new V(0, 0, 0.6)), 3.5, 3.6, 1.9);
        if (blocky) {
            head.ell(back.add(new V(0, 0.4, 1.4)), 4.4, 4.2, 2.6);
            for (int d = -1; d <= 1; d += 2)
                head.ell(back.add(new V(d * 2.6, 3.4, 3.4)), 1.3, 1.0, 1.6);
        }
        if (crest)
            for (double t = 0; t <= 1.001; t += 0.2) {
                V at =
                        back.add(new V(0, 3.0, 1.0))
                                .add(
                                        snout.add(new V(0, 2.4, -0.6))
                                                .sub(back.add(new V(0, 3.0, 1.0)))
                                                .mul(t));
                head.cap(at, at.add(new V(0, 2.6 - 1.6 * t, -0.8)), 0.6, 0.35);
            }
        head.cap(back.add(new V(0, 3.0, 1.0)), snout.add(new V(0, 2.4, -0.6)), 1.25, 0.95);
        for (int d = -1; d <= 1; d += 2) {
            V jawLine0 = back.add(new V(d * 3.0, -3.6, 0.8)),
                    jawLine1 = snout.add(new V(d * 1.7, -2.6, -0.4));
            head.cap(jawLine0, jawLine1, 0.85, 0.75);
            V orb = back.add(new V(d * 3.0, 0.6, 3.5));
            eyes.add(orb);
            head.cap(back.add(new V(d * 3.0, 3.1, 1.6)), orb.add(new V(0, -2.6, -1.4)), 0.6, 0.6);
            head.cap(back.add(new V(d * 2.6, 3.0, 6.6)), orb.add(new V(0, -2.7, 3.3)), 0.6, 0.6);
            head.cap(orb.add(new V(0, -2.7, -1.4)), jawLine0.add(new V(0, 0.4, 7.0)), 0.7, 0.62);
            head.cap(
                    back.add(new V(d * 2.2, 3.0, 6.8)),
                    snout.add(new V(d * 1.2, 2.0, -1.2)),
                    0.7,
                    0.62);
            head.cap(orb.add(new V(0, -2.7, 3.3)), jawLine1.add(new V(0, 0.4, -3.4)), 0.55, 0.5);
            head.ell(orb.add(new V(-d * 0.6, 0, -0.2)), 0.6, 0.6, 0.6);
            for (double t = 0.1; t < 0.97; t += 0.14) {
                V at = jawLine0.add(jawLine1.sub(jawLine0).mul(t));
                double len = 1.6 + 1.3 * Math.sin(Math.PI * Math.min(1, t * 1.3));
                V t0 = at.add(new V(-d * 0.2, -0.4, 0)),
                        t1 = at.add(new V(-d * 0.35, -0.4 - len, 0.3));
                head.cap(t0, t1, 0.5, 0.3);
                teeth.add(new V[] {t0, t1, jawLine0, jawLine1});
            }
        }
        head.ell(snout.add(new V(0, -0.4, -0.4)), 1.9, 2.6, 1.4);
        V hinge = back.add(new V(0, -3.9, 0.9));
        V jd = new V(0, -0.2, 1).norm();
        Part jaw = part("jaw", head, hinge, jd, 1.2, 0.8, 1.4, 0.03, false);
        jaw.rootLen = 0.6;
        jaw.rootR = 0.3;
        jaw.seat = 0.5;
        V chin = snout.add(new V(0, -7.4, -0.6));
        for (int d = -1; d <= 1; d += 2) {
            V a = hinge.add(new V(d * 3.0, -0.6, 0.6)), b = chin.add(new V(d * 1.5, 0, -0.6));
            jaw.cap(a, b, 0.8, 0.7);
            jaw.ell(a.add(b.sub(a).mul(0.35)).add(new V(0, -0.8, 0)), 0.7, 1.4, 3.0);
            for (double t = 0.22; t < 0.97; t += 0.16) {
                V at = a.add(b.sub(a).mul(t));
                V t0 = at.add(new V(-d * 0.2, 0.5, 0)), t1 = at.add(new V(-d * 0.3, 2.0, 0.25));
                jaw.cap(t0, t1, 0.48, 0.28);
                teeth.add(new V[] {t0, t1, a, b});
            }
        }
        jaw.ell(chin, 1.6, 0.9, 1.1);

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V sh = new V(d * 3.4, H - 1.5, 13.2),
                    el = sh.add(new V(d * 0.5, -3.0, 2.0)),
                    wr = el.add(new V(-d * 0.3, -0.9, 2.6));
            Part ua =
                    part(
                            "arm_" + sd + "_upper",
                            torso,
                            sh,
                            el.sub(sh).norm(),
                            1.0,
                            0.6,
                            0.9,
                            0.02,
                            false);
            ua.rootLen = 0.4;
            ua.rootR = 0.2;
            ua.seat = 0.4;
            ua.cap(sh.add(el.sub(sh).norm().mul(0.7)), el, 0.55, 0.45);
            Part fa =
                    part(
                            "arm_" + sd + "_lower",
                            ua,
                            el,
                            wr.sub(el).norm(),
                            0.8,
                            0.5,
                            0.7,
                            0.02,
                            false);
            fa.rootLen = 0.3;
            fa.rootR = 0.15;
            fa.seat = 0.3;
            fa.cap(el.add(wr.sub(el).norm().mul(0.5)), wr, 0.42, 0.36);
            for (int c = -1; c <= 1; c += 2)
                fa.cap(wr, wr.add(new V(c * 0.4, -1.3, 0.6)), 0.3, 0.18);
        }

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V hip = new V(d * 4.0, H, -1.0),
                    knee = new V(d * 5.0, 9.3 * legL, 2.6),
                    ank = new V(d * 5.0, 3.6, -2.2);
            Part th =
                    part(
                            "leg_" + sd + "_upper",
                            torso,
                            hip,
                            knee.sub(hip).norm(),
                            1.8,
                            1.0,
                            2.0,
                            0.03,
                            false);
            th.rootLen = 1.0;
            th.rootR = 0.5;
            th.seat = 0.8;
            th.ell(hip.add(knee.sub(hip).norm().mul(1.6)), 1.6, 1.8, 1.6);
            th.cap(hip.add(knee.sub(hip).norm().mul(2.4)), knee, 1.35, 1.15);
            th.ell(knee.add(new V(0, 0.4, 0)), 1.5, 1.3, 1.5);
            Part sh =
                    part(
                            "leg_" + sd + "_lower",
                            th,
                            knee,
                            ank.sub(knee).norm(),
                            1.4,
                            0.8,
                            1.6,
                            0.03,
                            false);
            sh.rootLen = 0.8;
            sh.rootR = 0.4;
            sh.seat = 0.6;
            sh.cap(knee.add(ank.sub(knee).norm().mul(1.2)), ank, 1.1, 0.85);
            sh.cap(
                    knee.add(new V(d * 0.9, -1.0, -0.3)),
                    ank.add(new V(d * 0.7, 0.9, 0.2)),
                    0.55,
                    0.45);
            Part ft =
                    part(
                            "leg_" + sd + "_foot",
                            sh,
                            ank,
                            new V(0, -1, 0.6).norm(),
                            1.2,
                            0.8,
                            1.4,
                            0.03,
                            false);
            ft.rootLen = 0.3;
            ft.rootR = 0.3;
            ft.seat = 0.5;
            ft.sole = true;
            V ball = new V(d * 5.0, 1.0, 1.6);
            ft.cap(ank.add(new V(0, -0.8, 0.5)), ball, 0.85, 0.75);
            for (int t = -1; t <= 1; t++) {
                V tip = ball.add(new V(t * 1.6 + d * 0.2 * t, -0.4, 4.0 - Math.abs(t) * 1.2));
                ft.cap(ball, tip, 0.62, 0.45);
                ft.cap(tip, tip.add(new V(t * 0.2, -0.5, 1.1)), 0.42, 0.22);
            }
            ft.cap(ball, ball.add(new V(-d * 0.6, 0.3, -2.4)), 0.4, 0.3);
        }

        double[][] tp = {
            {-5.5, H + 1.4},
            {-13.5 * tailL, H + 1.0},
            {-21.5 * tailL, H - 0.6},
            {-29.5 * tailL, H - 2.8},
            {-37.5 * tailL, H - 5.6}
        };
        double[] tr = {1.4, 1.2, 0.98, 0.76, 0.5};
        Part prev = torso;
        for (int i = 0; i < 4; i++) {
            V a = new V(0, tp[i][1], tp[i][0]),
                    b = new V(0, tp[i + 1][1], tp[i + 1][0]),
                    ax = b.sub(a).norm();
            Part t = part(TAIL[i], prev, a, ax, tr[i] * 1.05, 0.7, tr[i] * 1.2, 0.03, false);
            t.rootLen = 0.6;
            t.rootR = 0.3;
            t.seat = 0.5;
            t.cap(a.add(ax.mul(0.8)), b, tr[i], tr[i + 1]);
            for (double u = 0.15; u < 0.95; u += 0.22) {
                V c = a.add(b.sub(a).mul(u));
                double k = tr[i] + (tr[i + 1] - tr[i]) * u;
                t.ell(c, k * 1.15, k * 1.1, 0.55);
                t.cap(
                        c.add(new V(0, k * 0.7, 0)),
                        c.add(new V(0, k * 0.7 + 2.0 * k, -0.9 * k)),
                        0.4 * k + 0.12,
                        0.25 * k + 0.1);
                t.cap(
                        c.add(new V(0, -k * 0.7, 0)),
                        c.add(new V(0, -k * 0.7 - 1.7 * k, -0.8 * k)),
                        0.36 * k + 0.1,
                        0.22 * k + 0.1);
            }
            prev = t;
        }

        proportions =
                String.format(
                        "skull %.2f, legs %.2f, tail %.2f, chest %.2f, %d ribs a side, dirt %.2f",
                        skullL, legL, tailL, chest, ribs, dirt);
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("head") || q.name.equals("jaw")
                                            ? "head"
                                            : "arms";
        grow(
                torso,
                (int) Math.ceil((heart.y() + 1.6) * scale),
                (int) Math.floor((heart.y() - 1.6) * scale));
        if (heartSize < TitanHealthConfig.size(cls).core()) {
            for (var e : new ArrayList<>(torso.vox.entrySet()))
                if (e.getValue() == HEART) {
                    torso.vox.put(e.getKey(), CORE);
                    torso.blocks.put(e.getKey(), skin.core.pick(0));
                }
            V hc = heart();
            int n = TitanHealthConfig.size(cls).core(),
                    half = n / 2,
                    cx = (int) Math.floor(hc.x()),
                    cy = (int) Math.floor(hc.y()),
                    cz = (int) Math.floor(hc.z());
            for (int i = 0; i < n * n * n; i++) {
                long k = key(cx + i % n - half, cy + i / n % n - half, cz + i / n / n - half);
                torso.vox.put(k, HEART);
                torso.blocks.put(k, core);
            }
            heartSize = n;
            treasure =
                    "its heart: "
                            + n
                            + "x"
                            + n
                            + "x"
                            + n
                            + " "
                            + core
                            + " in the glowing lump in its ribcage | "
                            + treasure.replaceAll("^.*\\| ", "");
        }
    }

    private V along(double z) {
        for (int i = 0; i + 1 < spine.size(); i++) {
            V a = spine.get(i), b = spine.get(i + 1);
            if (z <= b.z() || i + 2 == spine.size()) {
                double t = KinematicRig.clamp((z - a.z()) / (b.z() - a.z()), 0, 1);
                return a.add(b.sub(a).mul(t));
            }
        }
        return spine.get(0);
    }

    private final List<V[]> laces = new ArrayList<>();

    private void lace(Part torso, V a, V b, double r) {
        torso.cap(a, b, r, r);
        laces.add(new V[] {a, b, new V(r, 0, 0)});
    }

    private double lace(double x, double y, double z) {
        V p = new V(x, y, z);
        double best = 9;
        for (V[] l : laces) best = Math.min(best, seg(p, l[0], l[1]) - l[2].x());
        return best;
    }

    private static V at(V[] h, double u) {
        double want = u * hoopLength(h);
        for (int i = 0; i + 1 < h.length; i++) {
            double l = h[i + 1].sub(h[i]).len();
            if (want <= l || i + 2 == h.length)
                return h[i].add(h[i + 1].sub(h[i]).mul(KinematicRig.clamp(want / l, 0, 1)));
            want -= l;
        }
        return h[h.length - 1];
    }

    private static double hoopLength(V[] h) {
        double s = 0;
        for (int i = 0; i + 1 < h.length; i++) s += h[i + 1].sub(h[i]).len();
        return s;
    }

    V blocks(V u) {
        return new V(u.x() * scale, u.y() * scale + yShift, u.z() * scale);
    }

    public double fleshDepth() {
        return 1.9 * Math.max(1, 2.9 / (2.0 * scale)) * Math.sqrt(1.3) * scale;
    }

    public V snout() {
        double H = 17 * legL;
        return blocks(new V(0, H + 9.5 - 2.2 - 2.0, 20.5 + 15 * skullL + 1.2));
    }

    public V chin() {
        double H = 17 * legL;
        return blocks(new V(0, H + 9.5 - 2.2 - 7.4, 20.5 + 15 * skullL - 0.6));
    }

    public V tailTip() {
        double H = 17 * legL;
        return blocks(new V(0, H - 5.6, -37.5 * tailL));
    }

    public V heart() {
        return new V(heart.x() * scale, heart.y() * scale + yShift, heart.z() * scale);
    }

    @Override
    public int reach() {
        return (int) (44 * scale) + 6;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return false;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return true;
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (layer == HEART || layer == HINT) return null;
        if (q.parent == null) {
            V h = new V(x, y, z).sub(heart);
            double hr = Math.max(1, 2.9 / (2.0 * scale));
            if (h.x() * h.x() / (4 * hr * hr)
                            + h.y() * h.y() / (3.6 * hr * hr)
                            + h.z() * h.z() / (6.8 * hr * hr)
                    < 1.3) return skin.iris.pick(u);
            if (lace(x, y, z) < 0.15) return skin.accent.pick(u);
        }
        if (q.name.equals("head"))
            for (V e : eyes)
                if (new V(x, y, z).sub(e).len() < 1.3 && Math.abs(x) < Math.abs(e.x()) + 0.2)
                    return skin.eye.pick(0);
        if (q.name.equals("jaw") || q.name.equals("head")) {
            if (layer != CORE && isTooth(q, x, y, z)) return skin.tip.pick(u);
        }
        double n =
                0.5
                        + 0.5
                                * noise.value(
                                        bx * 0.11 / scale + 5,
                                        by * 0.11 / scale,
                                        bz * 0.11 / scale);
        boolean up = layer == TOP || !q.vox.containsKey(key(bx, by + 1, bz));
        if (up && n < dirt) return skin.top.pick(u);
        if (n > 0.9) return skin.band.pick(u);
        return skin.side.pick(u);
    }

    private final List<V[]> teeth = new ArrayList<>();

    private boolean isTooth(Part q, double x, double y, double z) {
        V p = new V(x, y, z);
        for (V[] t : teeth) if (seg(p, t[0], t[1]) < 0.75 && seg(p, t[2], t[3]) > 1.0) return true;
        return false;
    }

    private static double seg(V p, V a, V b) {
        V ab = b.sub(a);
        double t = KinematicRig.clamp(p.sub(a).dot(ab) / ab.dot(ab), 0, 1);
        return p.sub(a.add(ab.mul(t))).len();
    }
}
