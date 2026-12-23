package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.List;
import java.util.Random;

public final class DragonShape extends TitanShape {
    static final double BODY = 24;
    private final double long0, deep, broad, coneR, coneH, coneTop, craterR;
    final double root, cut1, cut2, tipX;
    private final double wingY = BODY + 5.5, thin;
    private final V wrist;
    private final double[][] tips;
    private final V headAt, jawAt, eyeAt;
    private final double mouthY;
    private final V[] seams;
    final boolean volcano;
    private final int tier;

    public DragonShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.VOLCANO, skin, seed, scale, cls, true);
    }

    public static DragonShape wyvern(TitanSkin skin, long seed, double scale, String cls) {
        return new DragonShape(
                TitanSpecies.DRAGON, skin, seed, Math.max(1.85, scale), "primordial", false);
    }

    private DragonShape(
            TitanSpecies kind,
            TitanSkin skin,
            long seed,
            double scale,
            String cls,
            boolean volcano) {
        super(kind, skin, seed, scale, cls);
        this.volcano = volcano;
        String cl =
                cls == null
                        ? (scale >= 1.85
                                ? "primordial"
                                : scale >= 1.35 ? "colossus" : scale >= 0.88 ? "titan" : "brute")
                        : cls.toLowerCase(java.util.Locale.ROOT);
        this.tier =
                cl.equals("primordial")
                        ? 3
                        : cl.equals("colossus") ? 2 : cl.equals("titan") ? 1 : 0;
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 77);
        long0 = volcano ? lerp(r, 17, 19) : lerp(r, 22.5, 24.5);
        deep = volcano ? lerp(r, 7.6, 8.4) : (4.6 + tier * 0.20);
        broad = volcano ? lerp(r, 9.0, 10.0) : (5.4 + tier * 0.25);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 5111);
        double coneMore = lerp(rv, 0.88, 1.2), craterMore = lerp(rv, 0.85, 1.2);
        coneR = broad + lerp(r, 3.5, 4.5);
        coneH = lerp(r, 17, 19) * coneMore;
        craterR = lerp(r, 4.4, 5.0) * craterMore;
        variety =
                volcano
                        ? String.format("cone %.2f high, crater %.2f wide", coneMore, craterMore)
                        : String.format("GoT wyvern tier %d (%s)", tier, cl);
        coneTop = BODY + deep - 2.2;
        root = broad + 0.6;
        cut1 = root + (volcano ? lerp(r, 16, 18) : lerp(r, 20, 22));
        cut2 = cut1 + (volcano ? lerp(r, 17, 20) : lerp(r, 21, 24));
        thin = lerp(r, 0.9, 1.1);
        wrist = new V(cut2, wingY, volcano ? 9.5 : 20.5);
        double hand = volcano ? lerp(r, 27, 31) : lerp(r, 34, 38) + tier * 2.0;
        tips =
                volcano
                        ? new double[][] {
                            {cut2 + hand, -4},
                            {cut2 + hand * 0.82, -22},
                            {cut2 + hand * 0.45, -33},
                            {cut2 - hand * 0.1, -35}
                        }
                        : new double[][] {
                            {cut2 + hand, -2},
                            {cut2 + hand * 0.84, -22},
                            {cut2 + hand * 0.50, -34},
                            {cut2 - hand * 0.04, -36}
                        };
        tipX = tips[0][0];
        double neckL = volcano ? 2 * long0 : lerp(r, 31, 35);
        double leg = lerp(r, 0.95, 1.05);
        double hd = volcano ? lerp(r, 1.3, 1.42) : (0.96 + tier * 0.04);
        double tl = (volcano ? lerp(r, 1.0, 1.12) : 1.35) * (2 * long0 + neckL);
        proportions =
                String.format(
                        "%.0f across its wings, body %.0f long, %.0f wide, neck %.0f, head %.2f"
                                + " (%s)",
                        2 * tipX, 2 * long0, 2 * broad, neckL, hd, volcano ? "volcano" : cl);

        Part body =
                part("body", null, new V(0, BODY, 0), null, 0, 0, 0, volcano ? 1.0 : 0.25, volcano);
        if (volcano) {
            body.ell(p(0, BODY, 0), broad, deep, long0);
            body.ell(p(0, BODY - 1.2, long0 * 0.45), broad * 0.95, deep * 0.98, long0 * 0.55);
            body.ell(p(0, BODY + 0.4, -long0 * 0.6), broad * 0.78, deep * 0.72, long0 * 0.55);
            for (int d = -1; d <= 1; d += 2) {
                body.ell(p(d * (broad - 0.8), wingY - 0.6, 3.5), 5.2, 5.0, 9.0);
                body.ell(p(d * (broad + 1.4), wingY + 0.4, 4.5), 3.6, 3.4, 5.0);
            }
        } else {
            body.ell(p(0, BODY - 0.8, long0 * 0.42), broad * 1.15, deep * 1.25, long0 * 0.44);
            body.cap(
                    p(0, BODY - 0.2, long0 * 0.45),
                    p(0, BODY + 0.2, -long0 * 0.72),
                    broad * 0.92,
                    broad * 0.58);
            body.ell(p(0, BODY + 0.1, -long0 * 0.58), broad * 0.68, deep * 0.72, long0 * 0.36);
            for (int d = -1; d <= 1; d += 2) {
                body.ell(p(d * (broad - 0.2), wingY - 1.2, 5.5), 3.8, 3.6, 7.2);
            }
        }
        if (volcano) {
            body.prims.add(
                    Prim.form(
                            new V(0, (coneTop + coneH / 2) * s, -2 * s),
                            new V((coneR + 4) * s, (coneH / 2 + 4) * s, (coneR + 4) * s),
                            (bx, by, bz) -> cone(bx / s, by / s, bz / s) * s));
        } else {
            int backSpines = 9 + tier;
            for (int k = 0; k < backSpines; k++) {
                double u = k / (double) Math.max(1, backSpines - 1);
                double bz = long0 * 0.74 - u * long0 * 1.48;
                double arch = Math.sin(Math.PI * u);
                double by = BODY + deep * (0.72 + 0.18 * arch);
                double sh = (2.8 + 1.4 * arch) * (0.85 + tier * 0.12);
                body.cap(p(0, by - 0.4, bz), p(0, by + sh, bz - 2.6), 0.95, 0.32);
            }
        }

        V[] sm = new V[48];
        int ns = 0;
        V c0 =
                volcano
                        ? new V(0, BODY + 2.0, long0 * 0.62 + 4.5)
                        : new V(0, BODY + 1.0, long0 * 0.72);
        double half = neckL / 2;
        V[][] bez =
                volcano
                        ? new V[][] {
                            {
                                c0,
                                c0.add(new V(0, 2, 0.62 * half)),
                                c0.add(new V(0, 0.66 * half, 0.72 * half))
                            },
                            {null, null, null}
                        }
                        : new V[][] {
                            {
                                c0,
                                c0.add(new V(0, -1.2, 0.56 * half)),
                                c0.add(new V(0, 0.24 * half, 0.92 * half))
                            },
                            {null, null, null}
                        };
        bez[1][0] = bez[0][2];
        if (volcano) {
            bez[1][1] = bez[1][0].add(new V(0, 0.48 * half, 0.12 * half));
            bez[1][2] = bez[1][0].add(new V(0, 0.42 * half, 0.86 * half));
        } else {
            bez[1][1] = bez[1][0].add(new V(0, 0.38 * half, 0.46 * half));
            bez[1][2] = bez[1][0].add(new V(0, 0.22 * half, 0.96 * half));
        }
        Part up = body;
        for (int i = 0; i < 2; i++) {
            V a0 = bez[i][0], a1 = bez[i][1], a2 = bez[i][2], ax = a1.sub(a0).norm();
            double r0 = volcano ? (i == 0 ? broad * 0.85 : broad * 0.6) : (i == 0 ? 4.6 : 3.3);
            double r1 = volcano ? (i == 0 ? broad * 0.6 : 3.8) : (i == 0 ? 3.3 : 2.4);
            Part q = part("neck_" + (i + 1), up, a0, ax, r0 - 1.2, 1.3, r0 + 1.4, 0.35, false);
            q.rootLen = 1.2;
            q.rootR = 0.3;
            q.seat = 0.4;
            sm[ns++] = a0;
            sm[ns++] = ax;
            int n = 8;
            V prev = a0;
            for (int k = 1; k <= n; k++) {
                double u = k / (double) n;
                V pt = bez(a0, a1, a2, u);
                double rr = r0 + (r1 - r0) * u;
                q.cap(prev, pt, r0 + (r1 - r0) * (k - 1.0) / n, rr);
                V tg = pt.sub(prev).norm(), upv = new V(0, 1, 0).sub(tg.mul(tg.y())).norm();
                q.cap(
                        pt.add(upv.mul(rr - 0.6)),
                        pt.add(upv.mul(rr + (volcano ? 2.6 : 2.2) - 0.5 * i)).sub(tg.mul(1.6)),
                        volcano ? 1.1 : 0.85,
                        0.3);
                if (volcano)
                    for (int sd = -1; sd <= 1; sd += 2)
                        q.cap(
                                pt.add(upv.mul(rr * 0.45)).add(new V(sd * rr * 0.8, 0, 0)),
                                pt.add(upv.mul(rr * 0.2))
                                        .add(new V(sd * (rr + 0.5), 0, 0))
                                        .sub(tg.mul(1.2)),
                                0.7,
                                0.3);
                prev = pt;
            }
            up = q;
        }
        V hj = bez[1][2], hax = new V(0, -0.10, 1).norm();
        Part head = part("head", up, hj, hax, 2.4, 1.0, 3.8, 0.25, false);
        head.rootLen = 1.0;
        head.rootR = 0.25;
        head.seat = 0.35;
        sm[ns++] = hj;
        sm[ns++] = hax;
        headAt = hj.add(new V(0, (volcano ? 1.0 : 0.6) * hd, (volcano ? 3.6 : 3.2) * hd));
        if (volcano) {
            head.ell(p(headAt), 3.9 * hd, 3.3 * hd, 4.6 * hd);
            for (int d = -1; d <= 1; d += 2)
                head.ell(
                        p(headAt.add(new V(d * 2.2 * hd, 2.2 * hd, 1.4 * hd))),
                        1.9 * hd,
                        1.0 * hd,
                        2.8 * hd);
            V snout = headAt.add(new V(0, 0.4 * hd, 3.2 * hd));
            head.cap(p(snout), p(snout.add(new V(0, -1.0 * hd, 9.5 * hd))), 2.9 * hd, 1.9 * hd);
            for (int d = -1; d <= 1; d += 2)
                head.cap(
                        p(snout.add(new V(d * 1.1 * hd, 1.6 * hd, 7.5 * hd))),
                        p(snout.add(new V(d * 1.0 * hd, 1.9 * hd, 9.0 * hd))),
                        0.8,
                        0.5);
        } else {
            head.ell(p(headAt), 3.7 * hd, 3.0 * hd, 4.8 * hd);
            for (int d = -1; d <= 1; d += 2) {
                head.ell(
                        p(headAt.add(new V(d * 2.2 * hd, 1.8 * hd, 1.4 * hd))),
                        1.5 * hd,
                        0.95 * hd,
                        3.0 * hd);
                head.cap(
                        p(headAt.add(new V(d * 2.6 * hd, 0.2 * hd, -1.0 * hd))),
                        p(headAt.add(new V(d * 4.4 * hd, -0.4 * hd, -5.8 * hd))),
                        1.15 * hd,
                        0.65 * hd);
            }
            V snout = headAt.add(new V(0, 0.2 * hd, 2.8 * hd));
            head.cap(p(snout), p(snout.add(new V(0, -0.6 * hd, 9.6 * hd))), 2.55 * hd, 1.55 * hd);
            head.cap(
                    p(snout.add(new V(0, 0.8 * hd, 0.8 * hd))),
                    p(snout.add(new V(0, 0.5 * hd, 8.8 * hd))),
                    1.5 * hd,
                    0.95 * hd);
            for (int d = -1; d <= 1; d += 2) {
                head.ell(
                        p(snout.add(new V(d * 1.15 * hd, 0.6 * hd, 7.8 * hd))),
                        0.95 * hd,
                        0.9 * hd,
                        1.1 * hd);
            }
        }
        for (int d = -1; d <= 1; d += 2) {
            double hScale = volcano ? 1.0 : (1.10 + tier * 0.16);
            V h0 =
                    headAt.add(
                            new V(
                                    d * (volcano ? 2.3 : 2.1) * hd,
                                    (volcano ? 2.4 : 2.0) * hd,
                                    -1.2 * hd));
            V h1 = h0.add(new V(d * 1.6, 1.9, -7.2).mul(hd * hScale));
            V h2 = h1.add(new V(d * 1.8, 1.1, -6.8).mul(hd * hScale));
            head.cap(p(h0), p(h1), (volcano ? 1.45 : 1.35) * hd, 0.95 * hd);
            head.cap(p(h1), p(h2), 0.95 * hd, 0.55 * hd);
            if (!volcano) {
                V s0 = headAt.add(new V(d * 2.8 * hd, 0.9 * hd, -1.6 * hd)),
                        s1 = s0.add(new V(d * 2.5, 0.5, -6.4).mul(hd * hScale));
                head.cap(p(s0), p(s1), 1.05 * hd, 0.55 * hd);
            }
        }
        eyeAt = headAt.add(new V((volcano ? 3.2 : 2.9) * hd, (volcano ? 1.2 : 0.9) * hd, 1.8 * hd));
        V jj = headAt.add(new V(0, (volcano ? -2.4 : -1.85) * hd, -0.8 * hd)),
                jax = new V(0, -0.1, 1).norm();
        Part jaw = part("jaw", head, jj, jax, 1.8, 0.8, 2.5, 0.2, false);
        jaw.rootLen = 0.6;
        jaw.rootR = 0.2;
        jaw.seat = 0.2;
        jawAt = jj;
        jaw.cap(
                p(jj.add(new V(0, 0, 1.0))),
                p(jj.add(new V(0, (volcano ? -1.2 : -0.5) * hd, (volcano ? 12.6 : 10.8) * hd))),
                (volcano ? 2.4 : 2.05) * hd,
                (volcano ? 1.4 : 1.25) * hd);
        for (int d = -1; d <= 1; d += 2)
            jaw.cap(
                    p(jj.add(new V(d * 1.7 * hd, 0.0, 0))),
                    p(jj.add(new V(d * 2.4 * hd, -0.9 * hd, -3.2 * hd))),
                    0.85 * hd,
                    0.5 * hd);
        mouthY = jj.y() + 1.45 * hd;

        for (int d = -1; d <= 1; d += 2) {
            Part in = body;
            for (int i = 0; i < 3; i++) {
                double x0 = i == 0 ? root : i == 1 ? cut1 : cut2 - 1;
                V j =
                        i == 0
                                ? new V(d * root, wingY, 3)
                                : i == 1
                                        ? new V(d * cut1, wingY, lead(cut1) - 3)
                                        : new V(d * cut2, wingY, wrist.z() - 2.5);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                j,
                                new V(d, 0, 0),
                                i == 0 ? 2.4 : 1.9,
                                1.1,
                                i == 0 ? 3.0 : 2.4,
                                0.25,
                                false);
                sm[ns++] = j.mul(1);
                sm[ns++] = new V(d, 0, 0);
                final int me = i, to = d;
                double far = i == 2 ? tipX + 3 : (i == 0 ? cut1 : cut2) + 2,
                        fromX = i == 2 ? cut2 - 16 : x0;
                q.prims.add(
                        Prim.form(
                                new V(
                                        d * (fromX + far) / 2 * s,
                                        wingY * s,
                                        (volcano ? -12 : -8) * s),
                                new V((far - fromX) / 2 * s + 3, 5 * s, (volcano ? 25 : 40) * s),
                                this::wing));
                if (i == 2 && !volcano) {
                    V wt = new V(d * wrist.x(), wingY + 0.6, wrist.z() + 0.4);
                    q.cap(p(wt), p(wt.add(new V(d * 1.2, 2.2, 4.4))), 1.35, 0.45);
                }
                q.only = (x, y, z) -> x * to > 0 && plate(x / s, z / s) == me;
                q.neckWide = (i == 0 ? 6.0 : 4.6) * s;
                q.rootLen = 1.0;
                q.rootR = 0.2;
                q.seat = i == 0 ? 1.0 : 0.1;
                q.tallest = 1;
                in = q;
            }
        }

        V tj = new V(0, BODY + 0.6, -long0 * 0.6 - 7), back = new V(0, -0.06, -1).norm();
        Part tail = part("tail", body, tj, back, 3.0, 1.4, 5.0, 0.3, false);
        tail.rootLen = 1.5;
        tail.rootR = 0.4;
        tail.seat = 0.5;
        sm[ns++] = tj;
        sm[ns++] = back;
        V te = tj.add(back.mul(tl)), tm = tj.add(back.mul(tl * 0.5));
        tail.cap(tj.add(back.mul(1.5)), tj.add(back.mul(tl * 0.3)), 5.2, 3.8);
        tail.cap(tj.add(back.mul(tl * 0.3)), tm, 3.8, 2.9);
        Part tip = part("tail_2", tail, tm, back, 2.2, 0.8, 3.4, 0.2, false);
        tip.rootLen = 0.8;
        tip.rootR = 0.2;
        tip.seat = 0.2;
        sm[ns++] = tm;
        sm[ns++] = back;
        tip.cap(tm.add(back.mul(0.6)), tj.add(back.mul(tl * 0.7)), 2.9, 2.2);
        tip.cap(tj.add(back.mul(tl * 0.7)), te, 2.2, 1.0);
        int spines = (int) (tl / 3.2);
        for (int k = 0; k < spines; k++) {
            double u = k / (double) spines;
            V b = tj.add(back.mul(3 + u * (tl - 6)));
            double rr =
                    u < 0.3 ? 5.0 - 4.0 * u : u < 0.7 ? 3.8 - 4 * (u - 0.3) : 2.2 - 3 * (u - 0.7);
            (3 + u * (tl - 6) < tl * 0.5 - 1 ? tail : tip)
                    .cap(
                            b.add(new V(0, rr - 0.7, 0)),
                            b.add(new V(0, rr + 2.0 - 1.2 * u, -1.6)),
                            1.0 - 0.5 * u,
                            0.3);
        }
        tip.prims.add(
                Prim.form(
                        new V(0, te.y() * s, (te.z() - 3) * s),
                        new V(7 * s, 2 * s, 7 * s),
                        (bx, by, bz) -> spade(bx / s, by / s, bz / s, te) * s));
        tailEnd = te;

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            double ankle = volcano ? 3.8 : 4.8;
            V hip = volcano ? new V(d * 7.0, BODY - 4.0, -6.0) : new V(d * 5.0, BODY - 2.6, -9.5);
            V knee =
                    volcano
                            ? new V(d * 8.6, BODY - 12.5 * leg, 1.5)
                            : new V(d * 6.4, BODY - 11.5 * leg, -2.5);
            V ank = volcano ? new V(d * 8.4, ankle, -3.5) : new V(d * 6.2, ankle, -8.5);
            V ta = knee.sub(hip).norm(), sa = ank.sub(knee).norm();
            double hr = volcano ? 1.0 : 0.72;
            Part th =
                    part(
                            "leg_" + sd + "_upper",
                            body,
                            hip,
                            ta,
                            3.6 * hr,
                            1.2,
                            5.8 * hr,
                            0.5,
                            false);
            th.rootLen = 1.4;
            th.rootR = 0.8;
            sm[ns++] = hip;
            sm[ns++] = ta;
            th.ell(p(hip.add(ta.mul(3.0))), 5.4 * hr, 5.6 * hr, 6.0 * hr);
            th.cap(p(hip.add(ta.mul(2.6))), p(knee), 4.6 * hr, 3.4 * hr);
            Part sh =
                    part("leg_" + sd + "_lower", th, knee, sa, 2.8 * hr, 1.0, 3.8 * hr, 0.2, false);
            sh.rootLen = 0.6;
            sh.rootR = 0.1;
            sh.seat = 0.2;
            sm[ns++] = knee;
            sm[ns++] = sa;
            sh.ell(p(knee), 3.6 * hr, 3.6 * hr, 3.6 * hr);
            sh.cap(p(knee.add(sa.mul(1.6))), p(ank.sub(sa.mul(0.2))), 3.2 * hr, 2.5 * hr);
            Part ft =
                    part("leg_" + sd + "_foot", sh, ank, down, 2.6 * hr, 0.9, 3.6 * hr, 0.2, false);
            ft.rootLen = 0.2;
            ft.rootR = 0.3;
            ft.seat = 0.1;
            ft.sole = true;
            ft.ell(p(ank.x(), 1.8, ank.z() + 1.0), 3.8 * hr, 2.4 * hr, 4.4 * hr);
            for (int i = -1; i <= 1; i++) {
                double a = Math.toRadians(i * 24 + d * 4),
                        l = i == 0 ? 7.8 : 6.6,
                        x = ank.x() + Math.sin(a) * l,
                        z = ank.z() + 1.0 + Math.cos(a) * l;
                ft.cap(
                        p(ank.x() + Math.sin(a) * 2.0, 1.6, ank.z() + 2.0),
                        p(x, 1.4, z),
                        1.8 * hr,
                        1.3 * hr);
                ft.cap(
                        p(x, 1.6, z),
                        p(x + Math.sin(a) * 3.0, 0.4, z + Math.cos(a) * 3.0),
                        1.1 * hr,
                        0.45);
            }
            ft.cap(
                    p(ank.x(), 1.4, ank.z() - 1),
                    p(ank.x() + d * 0.6, 0.6, ank.z() - 5.0),
                    1.4 * hr,
                    0.6);
        }
        seams = java.util.Arrays.copyOf(sm, ns);
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("wing_")
                                            ? "arms"
                                            : q.name.startsWith("tail") ? "legs" : "head";
        grow(body, (int) Math.ceil((BODY + deep) * s), (int) Math.floor((BODY - deep * 0.6) * s));
        coneNeck();
        double from = (craterY() - 9) * scale + yShift;
        crustBody =
                body.vox.keySet().stream()
                        .filter(k -> ky(k) + 0.5 > from)
                        .mapToLong(Long::longValue)
                        .toArray();
        for (Part q : parts)
            if (q.parent != null && !q.name.startsWith("leg")) lows.put(q.name, lows(q));
    }

    public final java.util.Map<String, double[]> lows = new java.util.HashMap<>();

    private double[] lows(Part q) {
        V j = joint(q);
        java.util.List<double[]> skin = new java.util.ArrayList<>();
        for (long k : q.vox.keySet()) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (!q.vox.containsKey(key(x + 1, y, z))
                    || !q.vox.containsKey(key(x - 1, y, z))
                    || !q.vox.containsKey(key(x, y + 1, z))
                    || !q.vox.containsKey(key(x, y - 1, z))
                    || !q.vox.containsKey(key(x, y, z + 1))
                    || !q.vox.containsKey(key(x, y, z - 1)))
                skin.add(new double[] {x + 0.5 - j.x(), y + 0.5 - j.y(), z + 0.5 - j.z()});
        }
        java.util.Set<Integer> got = new java.util.LinkedHashSet<>();
        int n = 420;
        double g = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < n; i++) {
            double y = 1 - 2 * (i + 0.5) / n,
                    r = Math.sqrt(1 - y * y),
                    x = Math.cos(g * i) * r,
                    z = Math.sin(g * i) * r;
            int best = -1;
            double most = -1e18;
            for (int m = 0; m < skin.size(); m++) {
                double[] c = skin.get(m);
                double d = c[0] * x + c[1] * y + c[2] * z;
                if (d > most) {
                    most = d;
                    best = m;
                }
            }
            if (best >= 0) got.add(best);
        }
        double[] out = new double[got.size() * 3];
        int i = 0;
        for (int m : got) {
            double[] c = skin.get(m);
            out[i++] = c[0];
            out[i++] = c[1];
            out[i++] = c[2];
        }
        return out;
    }

    public long[] crustBody;
    private final V tailEnd;

    private static V bez(V a, V b, V c, double u) {
        return a.mul((1 - u) * (1 - u)).add(b.mul(2 * u * (1 - u))).add(c.mul(u * u));
    }

    boolean isEye(Part q, long k) {
        if (!q.name.equals("head")) return false;
        double s = scale,
                x = Math.abs((kx(k) + 0.5) / s),
                y = (ky(k) - yShift + 0.5) / s,
                z = (kz(k) + 0.5) / s;
        return x > eyeAt.x() - 1.6 && Math.hypot(y - eyeAt.y(), z - eyeAt.z()) < 1.3;
    }

    double craterY() {
        return coneTop + coneH - 3;
    }

    public V crater() {
        return new V(0, (coneTop + coneH) * scale + yShift, -2 * scale);
    }

    public double craterRadius() {
        return craterR;
    }

    static final double SINK = 5.5;

    public double coneDrop() {
        return (BODY - 8.2) * scale;
    }

    private double[] coneNeck;

    public synchronized double[] coneNeck() {
        if (coneNeck != null) return coneNeck;
        Part n1 = byName("neck_1"), n2 = byName("neck_2"), hd = byName("head");
        V j1 = joint(n1), j2 = joint(n2), jh = joint(hd);
        double cx = 0, cy = 0, cz = 0;
        for (long k : hd.vox.keySet()) {
            cx += kx(k) + 0.5;
            cy += ky(k) + 0.5;
            cz += kz(k) + 0.5;
        }
        int n = Math.max(1, hd.vox.size());
        V hc = new V(cx / n, cy / n, cz / n);
        V want = new V(0, (craterY() - SINK) * scale + yShift, -2 * scale);
        double low = coneBase() * scale + yShift + 2 * scale;
        double[] best = {1e18, 0, 0, 0};
        java.util.function.BiConsumer<double[], double[]> at =
                (a, out) -> {
                    V p = turnX(turnX(turnX(hc, jh, a[2]), j2, a[1]), j1, a[0]),
                            m = turnX(j2, j1, a[0]);
                    double clear = Math.max(0, low - m.y());
                    out[0] =
                            6
                                            * ((p.x() - want.x()) * (p.x() - want.x())
                                                    + (p.z() - want.z()) * (p.z() - want.z()))
                                    + (p.y() - want.y()) * (p.y() - want.y())
                                    + 40 * clear * clear;
                };
        double[] o = new double[1];
        for (int a1 = -150; a1 <= 20; a1 += 4)
            for (int a2 = -60; a2 <= 150; a2 += 4)
                for (int a3 = -40; a3 <= 180; a3 += 6) {
                    at.accept(new double[] {a1, a2, a3}, o);
                    if (o[0] < best[0]) best = new double[] {o[0], a1, a2, a3};
                }
        double[] c = {best[1], best[2], best[3]};
        for (double step = 2; step >= 0.25; step /= 2)
            for (boolean moved = true; moved; ) {
                moved = false;
                for (int i = 0; i < 3; i++)
                    for (int sg = -1; sg <= 1; sg += 2) {
                        c[i] += sg * step;
                        at.accept(c, o);
                        if (o[0] < best[0] - 1e-9) {
                            best[0] = o[0];
                            moved = true;
                        } else c[i] -= sg * step;
                    }
            }
        return coneNeck = c;
    }

    private static V turnX(V p, V j, double deg) {
        double a = Math.toRadians(deg),
                c = Math.cos(a),
                s = Math.sin(a),
                y = p.y() - j.y(),
                z = p.z() - j.z();
        return new V(p.x(), j.y() + y * c - z * s, j.z() + y * s + z * c);
    }

    private Part byName(String n) {
        for (Part q : parts) if (q.name.equals(n)) return q;
        throw new IllegalArgumentException(n);
    }

    double crustFrom() {
        return (craterY() - 3) * scale + yShift;
    }

    double coneBase() {
        return coneTop;
    }

    private double cone(double x, double y, double z) {
        double h = y - coneTop, dz = z + 2, d = Math.hypot(x, dz), a = Math.atan2(x, dz);
        double rough =
                0.55 * noise.fbm(Math.cos(a) * 2.2 + 7, h * 0.18, Math.sin(a) * 2.2, 2)
                        + 0.35 * Math.sin(a * 9 + h * 0.4);
        double rr =
                coneR * (1 - h / coneH)
                        + craterR * 1.15 * (h / coneH)
                        + rough
                        - Math.max(0, -h) * 0.0;
        double outside = Math.max(d - rr, Math.max(h - coneH, -h - 4));
        double pit = Math.max(craterR - 0.7 * Math.max(0, coneH - h) - d, coneH - 3.2 - h);
        return Math.max(
                outside, -Math.max(craterR + (h - (coneH - 3.2)) * 0.6 - d, coneH - 3.4 - h));
    }

    double lead(double x) {
        if (x <= cut2) {
            double u = KinematicRig.clamp((x - root) / (cut2 - root), 0, 1);
            return (volcano ? 6 : 7)
                    + (wrist.z() - (volcano ? 6 : 7))
                            * (volcano ? Math.sqrt(u) : Math.pow(u, 0.85));
        }
        double u = KinematicRig.clamp((x - cut2) / (tips[0][0] - cut2), 0, 1);
        return wrist.z() + (tips[0][1] - wrist.z()) * u * u;
    }

    double trail(double x) {
        double[][] pts = {
            {root, volcano ? -21 : -9},
            {tips[3][0], tips[3][1]},
            {tips[2][0], tips[2][1]},
            {tips[1][0], tips[1][1]},
            {tips[0][0], tips[0][1]}
        };
        for (int i = 0; i < pts.length - 1; i++) {
            double[] a = pts[i], b = pts[i + 1];
            if (x <= b[0] || i == pts.length - 2) {
                double u = KinematicRig.clamp((x - a[0]) / Math.max(1e-3, b[0] - a[0]), 0, 1),
                        len = Math.hypot(b[0] - a[0], b[1] - a[1]);
                double scallop =
                        volcano ? (i == 0 ? 3.5 : 0.16 * len) : (i == 0 ? 8.5 : 0.25 * len);
                return a[1] + (b[1] - a[1]) * u + scallop * Math.sin(Math.PI * u);
            }
        }
        return -36;
    }

    int plate(double bx, double z) {
        double x = Math.abs(bx);
        double ex = tips[3][0] - wrist.x(),
                ez = tips[3][1] - wrist.z(),
                side = ex * (z - wrist.z()) - ez * (x - wrist.x());
        if (x >= cut2 - 0.5 || side > 0 && x > cut1 + 2) return 2;
        return x < cut1 ? 0 : 1;
    }

    private static double seg(double x, double y, double z, V a, V b) {
        double dx = b.x() - a.x(),
                dy = b.y() - a.y(),
                dz = b.z() - a.z(),
                t =
                        KinematicRig.clamp(
                                ((x - a.x()) * dx + (y - a.y()) * dy + (z - a.z()) * dz)
                                        / (dx * dx + dy * dy + dz * dz),
                                0,
                                1);
        return Math.sqrt(
                Math.pow(x - a.x() - t * dx, 2)
                        + Math.pow(y - a.y() - t * dy, 2)
                        + Math.pow(z - a.z() - t * dz, 2));
    }

    double bones(double x, double y, double z) {
        V sh = new V(root - 1, wingY, 6), el = new V(cut1, wingY, lead(cut1)), wr = wrist;
        double ua = KinematicRig.clamp((x - sh.x()) / (el.x() - sh.x()), 0, 1);
        double b = Math.min(seg(x, y, z, sh, el) - (3.3 - 0.8 * ua), seg(x, y, z, el, wr) - 2.3);
        for (int i = 0; i < tips.length; i++) {
            V t = new V(tips[i][0], wingY + 0.3, tips[i][1]);
            double dd = seg(x, y, z, wr.add(new V(0, 0.3, 0)), t),
                    u = Math.min(1, new V(x, y, z).sub(wr).len() / t.sub(wr).len());
            b = Math.min(b, dd - (2.0 - 1.2 * u));
        }
        return b;
    }

    private double wing(double bx, double by, double bz) {
        double s = scale, x = Math.abs(bx / s), y = by / s, z = bz / s;
        double flat =
                x > tipX + 0.5 || x < root - 1 ? 1e9 : Math.max(z - lead(x) + 0.6, trail(x) - z);
        double sag =
                0.6
                        * Math.sin(
                                Math.PI
                                        * KinematicRig.clamp(
                                                (lead(x) - z) / Math.max(1, lead(x) - trail(x)),
                                                0,
                                                1));
        double mem = Math.max(flat, Math.abs(y - (wingY - sag)) - Math.max(thin / 2, 0.75 / s));
        return Math.min(mem, bones(x, y, z)) * s;
    }

    private double spade(double x, double y, double z, V e) {
        double l = e.z() + 1.5 - z,
                w = 5.2 * Math.sin(Math.PI * KinematicRig.clamp(l / 8.5, 0, 1)) * (l < 3 ? 1 : 1);
        return Math.max(
                Math.max(Math.abs(x) - w, -l), Math.max(l - 8.5, Math.abs(y - e.y()) - 0.9));
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("crater", 0, 1, 0),
                new UndergroundChamber.Way("belly", 0, -1, 0.1),
                new UndergroundChamber.Way("breast", 0, -0.35, 1));
    }

    @Override
    public int reach() {
        return (int) (tipX * scale) + 8;
    }

    @Override
    void planned() {
        for (Part q : parts)
            if (!q.name.equals("body"))
                for (long k : q.vox.keySet()) clear.add(key(kx(k), ky(k) + 1, kz(k)));
    }

    static final String LAVA = "Rock_Volcanic_Cracked_Lava",
            EMBER = "Rock_Volcanic_Cracked_Incandescent";

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        if (layer != TOP && layer != SIDE && layer != SUB) return null;
        double s = scale,
                x = (bx + 0.5) / s,
                y = (by - yShift + 0.5) / s,
                z = (bz + 0.5) / s,
                ax = Math.abs(x);
        if (!volcano) {
            boolean frost =
                    skin.id.contains("glacier")
                            || skin.id.contains("tundra")
                            || skin.id.contains("frost");
            boolean emerald =
                    skin.id.contains("emerald")
                            || skin.id.contains("jungle")
                            || skin.id.contains("boreal");
            boolean desert = skin.id.contains("mesa") || skin.id.contains("desert");
            String scaleDark =
                    frost
                            ? "Rock_Ice_Permafrost"
                            : emerald
                                    ? "Wood_Oak_Trunk"
                                    : desert ? "Rock_Sandstone_Red" : "Rock_Basalt";
            String scaleMid =
                    frost
                            ? "Rock_Ice"
                            : emerald
                                    ? "Plant_Moss_Block_Green"
                                    : desert ? "Rock_Sandstone" : "Rock_Volcanic";
            String memColor =
                    frost
                            ? "Rock_Aqua"
                            : emerald
                                    ? "Soil_Grass"
                                    : desert ? "Rock_Sandstone_Red" : "Rock_Magma_Cooled";
            String eyeGlow =
                    frost
                            ? "Rock_Crystal_Cyan_Block"
                            : emerald ? "Rock_Crystal_Yellow_Block" : LAVA;
            if (q.name.equals("head")) {
                double e = Math.hypot(y - eyeAt.y(), z - eyeAt.z());
                if (ax > eyeAt.x() - 1.6 && e < 1.55) return eyeGlow;
                if (z < headAt.z() - 2.2)
                    return z < headAt.z() - 8.5 ? "Rock_Chalk" : "Rock_Basalt";
                if (y < mouthY - 0.05
                        && z > headAt.z() + 3.0
                        && ax > 1.4
                        && Math.floorMod(bz, 2) == 0) return "Rock_Chalk";
                return y > headAt.y() + 1.0 ? scaleDark : scaleMid;
            }
            if (q.name.equals("jaw")) return y < jawAt.y() - 0.9 ? memColor : scaleDark;
            if (q.name.startsWith("wing_")) {
                if (bones(ax, y, z) < 0.35) return scaleDark;
                double c = (lead(ax) - z) / Math.max(1, lead(ax) - trail(ax));
                return c > 0.88 ? scaleDark : memColor;
            }
            if (q.parent == null) {
                if (y > BODY + deep * 0.92 && ax < 1.3) return "Rock_Chalk";
                if (y < BODY - deep * 0.45 && layer != TOP)
                    return Math.floorMod((int) Math.floor(z * 0.8), 2) == 0 ? memColor : scaleDark;
                return scaleMid;
            }
            if (q.name.startsWith("neck_")) {
                if (layer == TOP && ax < 1.25 && !q.vox.containsKey(key(bx, by + 1, bz)))
                    return "Rock_Chalk";
                return layer == SIDE && ax < 2.2 && !q.vox.containsKey(key(bx, by - 1, bz))
                        ? memColor
                        : (layer == TOP ? scaleDark : scaleMid);
            }
            if (q.name.startsWith("tail")) {
                if (y > BODY + 2.8 && ax < 1.2) return "Rock_Chalk";
                return y < BODY - 1.5 ? memColor : scaleMid;
            }
            if (q.name.endsWith("_foot")) return scaleDark;
            return scaleMid;
        }
        for (int i = 0; i < seams.length; i += 2) {
            V j = seams[i], a = seams[i + 1];
            V jj =
                    new V(
                            Math.signum(x) == Math.signum(j.x()) || j.x() == 0 ? j.x() : -j.x(),
                            j.y(),
                            j.z());
            double along =
                    (x - jj.x()) * (j.x() == 0 ? a.x() : Math.abs(a.x()) * Math.signum(x))
                            + (y - jj.y()) * a.y()
                            + (z - jj.z()) * a.z();
            double off = new V(x, y, z).sub(jj).len();
            if (Math.abs(along + 0.2) < 0.3 + 0.5 / s && off < 6.5 && layer == SIDE) return LAVA;
        }
        if (q.parent == null) {
            double h = y - coneTop, dz = z + 2, d = Math.hypot(x, dz), a = Math.atan2(x, dz);
            if (h > coneH - 4.2 && d < craterR + 2.4)
                return h > coneH - 3.6 && d < craterR + 0.8 ? LAVA : EMBER;
            if (h > 2
                    && Math.abs(Math.sin(a * 3.5 + 0.8 * noise.fbm(h * 0.2, a, 3, 2)))
                            < 0.035 + 0.03 * (h / coneH)) return LAVA;
            if (y < BODY - deep * 0.45 && layer != TOP)
                return Math.floorMod((int) Math.floor(z * 0.8) + (int) Math.floor(x * 0.5), 3) == 0
                        ? "Rock_Magma_Cooled"
                        : "Rock_Basalt";
            return null;
        }
        if (q.name.startsWith("wing_")) {
            if (bones(ax, y, z) < 0.25) return "Rock_Volcanic";
            boolean under = !q.vox.containsKey(key(bx, by - 1, bz));
            double c = (lead(ax) - z) / Math.max(1, lead(ax) - trail(ax));
            if (under) return c > 0.85 ? LAVA : "Rock_Magma_Cooled";
            return c > 0.9
                    ? "Rock_Magma_Cooled"
                    : (Math.floorMod((int) Math.floor(ax * 0.35 + z * 0.15), 5) == 0
                            ? "Rock_Basalt"
                            : "Rock_Volcanic");
        }
        if (q.name.equals("jaw"))
            return y > mouthY - 1.4 && layer == SIDE
                    ? LAVA
                    : y < jawAt.y() - 1 ? "Rock_Magma_Cooled" : "Rock_Basalt";
        if (q.name.equals("head")) {
            if (y < mouthY + 0.6 && z > headAt.z() + 0.5 && layer == SIDE) return LAVA;
            double e = Math.hypot(y - eyeAt.y(), z - eyeAt.z());
            if (ax > eyeAt.x() - 1.6 && e < 1.3) return LAVA;
            return y > headAt.y() + 1 ? "Rock_Basalt" : "Rock_Volcanic";
        }
        if (q.name.startsWith("tail") || q.name.startsWith("neck_")) {
            return y < (q.name.startsWith("tail") ? BODY - 1.5 : 0) ? "Rock_Magma_Cooled" : null;
        }
        if (q.name.endsWith("_foot")) return "Rock_Basalt";
        return null;
    }
}
