package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.behavior.LedgeNavigator;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class GolemShape extends TitanShape {
    private double hips;

    GolemShape(TitanSkin skin, long seed, double scale) {
        this(skin, seed, scale, null);
    }

    public GolemShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.GOLEM, skin, seed, scale, cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 11);
        double girth = lerp(r, 0.95, 1.12),
                sw = lerp(r, 1.02, 1.16),
                hunch = lerp(r, 0.4, 2.2),
                hd = lerp(r, 0.98, 1.16);
        double lt = lerp(r, 4.2, 4.9),
                ls = lerp(r, 3.7, 4.4),
                lu = lerp(r, 8.4, 9.8),
                lf = lerp(r, 8.8, 10.4),
                fist = lerp(r, 5.8, 6.8);
        double asym = lerp(r, -1, 1), legGap = lerp(r, 6.2, 6.9), hump = lerp(r, 0.98, 1.14);
        proportions =
                String.format(
                        "girth %.2f, shoulders %.2f, hunch %.2f, head %.2f, thigh %.1f, shin %.1f,"
                            + " upper arm %.1f, forearm %.1f, fist %.1f, leg gap %.1f, hump %.2f",
                        girth, sw, hunch, hd, lt, ls, lu, lf, fist, legGap, hump);

        final double nl = 0.45;
        double ankle = 3.9, kneeY = ankle + ls + nl, h = kneeY + lt + nl, kneeZ = 1.5;

        Part torso = part("torso", null, new V(0, h + 2.2, -0.9), null, 0, 0, 0, 1.7, true);
        torso.ell(p(0, h + 1.2, -0.7), 8.4 * girth, 5.0, 6.0 * girth);
        torso.ell(p(0, h + 8.0, -0.1 + 0.25 * hunch), 8.6 * girth, 6.0, 6.9 * girth);
        torso.ell(p(0, h + 15.6, -1.6 + 0.45 * hunch), 13.2 * sw * hump, 8.4 * hump, 8.1 * girth);
        for (int side = -1; side <= 1; side += 2) {
            torso.ell(
                    p(side * 12.2 * sw, h + 18.6, -0.9 + 0.4 * hunch),
                    6.5 * girth,
                    5.8,
                    6.2 * girth);
            torso.ell(
                    p(side * 15.2 * sw, h + 21.2, -1.3 + 0.35 * hunch),
                    4.0 * girth,
                    4.8,
                    4.3 * girth);
        }
        int crest = 5 + r.nextInt(4);
        for (int i = 0; i < crest; i++)
            torso.ell(
                    p(
                            lerp(r, -9.0, 9.0) * sw,
                            h + 22.0 + lerp(r, -0.2, 4.6) * hump,
                            -4.4 + 0.4 * hunch + lerp(r, -2.8, 0.6)),
                    lerp(r, 3.2, 5.2),
                    lerp(r, 3.6, 5.6),
                    lerp(r, 3.0, 4.6));
        int lumps = 4 + r.nextInt(3);
        for (int i = 0; i < lumps; i++) {
            double a = lerp(r, 0.75, Math.PI * 2 - 0.75) - Math.PI * 0.5;
            double lx = Math.sin(a) * 10.2 * sw, lz = Math.cos(a) * 7.4;
            if (lz > 1.8 && Math.abs(lx) < 9.0) lz = -Math.abs(lz);
            torso.ell(
                    p(lx, h + lerp(r, 9.5, 18.5), lz),
                    lerp(r, 2.4, 3.9),
                    lerp(r, 2.4, 3.8),
                    lerp(r, 2.4, 3.9));
        }

        V hj = new V(0, h + 15.4, 6.4 + 0.45 * hunch), ha = new V(0, 0.08, 1.0).norm();
        Part head = part("head", torso, hj, ha, 2.6 * hd, 0.75, 5.4 * hd, 0.78, true);
        head.rootLen = 2.4;
        head.rootR = 1.8;
        head.seat = 2.2;
        V hc = hj.add(ha.mul(0.75 + 3.5 * hd));
        head.ell(p(hc), 5.1 * hd, 4.0 * hd, 3.7 * hd);
        head.ell(p(hc.add(new V(0, 1.75 * hd, 2.55 * hd))), 5.5 * hd, 1.50 * hd, 2.75 * hd);
        head.ell(p(hc.add(new V(0, 0.15 * hd, 1.65 * hd))), 1.45 * hd, 1.25 * hd, 2.10 * hd);
        head.ell(p(hc.add(new V(0, -2.05 * hd, 1.85 * hd))), 4.7 * hd, 1.85 * hd, 2.65 * hd);

        for (int side = -1; side <= 1; side += 2) {
            String sd = side > 0 ? "l" : "r";
            double lu2 = lu + side * asym * 0.45,
                    lf2 = lf - side * asym * 0.45,
                    f2 = fist * lerp(r, 0.95, 1.08);

            V sj = new V(side * (12.0 * sw + 1.6 * girth), h + 15.6, -0.5 + 0.4 * hunch),
                    sa = new V(side * 0.46, -0.88, 0.08).norm();
            Part ua =
                    part(
                            "arm_" + sd + "_upper",
                            torso,
                            sj,
                            sa,
                            4.1 * girth,
                            nl,
                            4.4 * girth,
                            1.0,
                            true);
            ua.rootLen = 0.9;
            ua.rootR = 0.5;
            ua.seat = 1.2;
            V uaTop = sj.add(sa.mul(nl + 0.6));
            V ej = new V(sj.x() + side * 4.4, sj.y() - lu2, sj.z() + 0.9);
            V uaBot = new V(ej.x() - side * 0.15, ej.y() + 0.8, ej.z() - 0.05);
            ua.cap(p(uaTop), p(uaBot), 4.4 * girth, 4.2 * girth);

            V ea = new V(side * 0.09, -0.95, 0.30).norm();
            Part fa =
                    part(
                            "arm_" + sd + "_lower",
                            ua,
                            ej,
                            ea,
                            4.1 * girth,
                            nl,
                            4.4 * girth,
                            1.1,
                            true);
            fa.rootLen = 0.9;
            fa.rootR = 0.5;
            fa.seat = 1.1;
            V faTop = ej.add(ea.mul(nl + 0.6));
            V wrist = ej.add(ea.mul(nl + lf2)), fc = wrist.add(ea.mul(2.4));
            fa.cap(p(faTop), p(wrist), 4.4 * girth, 5.5 * girth);
            fa.ell(p(fc), f2 * 1.10, f2 * 0.96, f2 * 1.06);
            for (int i = 0; i < 4; i++) {
                double kx = (i - 1.5) * f2 * 0.46;
                fa.ell(
                        p(fc.add(new V(kx, -f2 * lerp(r, 0.36, 0.58), f2 * lerp(r, 0.48, 0.76)))),
                        lerp(r, 2.2, 3.0),
                        lerp(r, 1.9, 2.6),
                        lerp(r, 2.2, 3.0));
            }
        }

        for (int side = -1; side <= 1; side += 2) {
            String sd = side > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            V hip = new V(side * legGap, h, -0.4),
                    knee = new V(side * (legGap + 0.4), kneeY, kneeZ),
                    ank = new V(side * (legGap + 0.6), ankle, 0.1);

            Part th =
                    part(
                            "leg_" + sd + "_upper",
                            torso,
                            hip,
                            down,
                            3.2 * girth,
                            nl,
                            3.4 * girth,
                            0.90,
                            false);
            th.rootLen = 0.8;
            th.rootR = 0.4;
            th.seat = 1.0;
            th.cap(
                    p(hip.x() + side * 0.15, h - nl - 0.5, -0.3),
                    p(knee.x(), kneeY + 0.6, knee.z()),
                    3.5 * girth,
                    3.3 * girth);

            Part sh =
                    part(
                            "leg_" + sd + "_lower",
                            th,
                            knee,
                            down,
                            3.1 * girth,
                            nl,
                            3.3 * girth,
                            0.90,
                            false);
            sh.rootLen = 0.8;
            sh.rootR = 0.4;
            sh.seat = 0.95;
            sh.cap(
                    p(knee.x(), kneeY - nl - 0.5, knee.z()),
                    p(ank.x(), ankle + 0.6, ank.z()),
                    3.3 * girth,
                    3.6 * girth);

            Part ft =
                    part(
                            "leg_" + sd + "_foot",
                            sh,
                            ank,
                            down,
                            3.1 * girth,
                            0.45,
                            3.3 * girth,
                            0.75,
                            false);
            ft.rootLen = 0.4;
            ft.rootR = 0.4;
            ft.sole = true;
            ft.ell(p(ank.x() + side * 0.1, 1.8, 1.4), 3.9 * girth, 2.2, 5.8);
            th.viny = sh.viny = ft.viny = true;
            for (int i = 0; i < 3; i++)
                ft.ell(
                        p(
                                ank.x() + (i - 1) * 2.2 + lerp(r, -0.3, 0.3),
                                1.1,
                                5.9 + lerp(r, -0.4, 0.5)),
                        lerp(r, 1.5, 1.9),
                        lerp(r, 1.3, 1.7),
                        lerp(r, 1.5, 1.9));
        }
        hips = h * s;
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("arm_") ? "arms" : "head";
        grow(torso, (int) Math.floor((h + 16.5) * s), (int) Math.floor((h + 7.5) * s));
    }

    @Override
    String ledges() {
        return new LedgeNavigator(this, hips + yShift).build();
    }
}
