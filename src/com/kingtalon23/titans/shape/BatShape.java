package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class BatShape extends TitanShape {
    static final int PLATES = 3;
    static final double BODY = 20;

    public BatShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.BAT, skin, seed, scale, cls == null ? "brute" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 811);
        double broad = lerp(r, 6.2, 7.2), long0 = lerp(r, 10.5, 12.0), deep = lerp(r, 5.2, 6.2);
        double wingY = BODY + 2.2;
        double[] cut = {broad - 0.4, broad + 13.0, broad + 26.0, broad + 38.0};
        proportions = String.format("stalactite bat span %.0f", 2 * cut[3]);

        Part body = part("body", null, new V(0, BODY, 0), null, 0, 0, 0, 0.85, true);
        body.ell(p(0, BODY, 0), broad, deep, long0);
        body.ell(p(0, BODY + 1.0, long0 * 0.35), broad * 0.9, deep * 0.85, long0 * 0.55);
        for (int i = -2; i <= 2; i++) {
            double z = i * 3.4;
            body.cap(
                    p(0, BODY + deep * 0.7, z),
                    p(0, BODY + deep + 4.4 - Math.abs(i) * 0.6, z - 1.2),
                    1.5,
                    0.55);
        }

        V nj = new V(0, BODY + 1.2, long0 * 0.72), na = new V(0, 0.25, 0.96).norm();
        Part n1 = part("neck_1", body, nj, na, 1.8, 0.8, 3.0, 0.25, false);
        n1.rootLen = 0.8;
        n1.rootR = 0.25;
        n1.seat = 0.3;
        V hj = nj.add(na.mul(3.8));
        n1.cap(p(nj.add(na.mul(0.8))), p(hj), 2.3, 2.0);

        Part head = part("head", n1, hj, na, 1.6, 0.8, 2.8, 0.25, false);
        head.rootLen = 0.7;
        head.rootR = 0.2;
        head.seat = 0.3;
        V hc = hj.add(new V(0, 1.0, 2.8));
        head.ell(p(hc), 3.4, 2.8, 3.6);
        head.ell(p(hc.add(new V(0, -0.6, 3.2))), 2.2, 1.6, 2.4);
        for (int d = -1; d <= 1; d += 2) {
            head.cap(
                    p(hc.add(new V(d * 2.2, 2.2, -0.2))),
                    p(hc.add(new V(d * 4.4, 9.2, -1.6))),
                    1.7,
                    0.55);
            head.cap(
                    p(hc.add(new V(d * 1.4, -1.4, 4.2))),
                    p(hc.add(new V(d * 1.4, -3.6, 4.6))),
                    0.65,
                    0.3);
        }

        for (int d = -1; d <= 1; d += 2) {
            Part in = body;
            for (int i = 0; i < PLATES; i++) {
                double x0 = cut[i], x1 = cut[i + 1], xm = 0.5 * (x0 + x1);
                double zLead = 5.5 - i * 1.6, zTrail = -11.0 + i * 2.0;
                double halfZ = 0.5 * (zLead - zTrail), midZ = 0.5 * (zLead + zTrail);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                new V(d * x0, wingY, 0),
                                new V(d, 0, 0),
                                i == 0 ? 1.6 : 1.3,
                                0.8,
                                2.0,
                                0.25,
                                i == 0);
                q.neckWide = 4.2 * s;
                q.rootLen = 0.8;
                q.rootR = 0.2;
                q.seat = i == 0 ? 0.8 : 0.15;
                q.ell(p(d * xm, wingY, midZ), 0.56 * (x1 - x0) + 1.0, 1.45 - i * 0.15, halfZ);
                q.cap(p(d * x0, wingY + 0.6, zLead), p(d * x1, wingY + 1.1, zLead - 1.4), 2.1, 1.6);
                q.cap(
                        p(d * xm, wingY + 0.4, zLead - 0.5),
                        p(d * xm, wingY - 0.5, zTrail - 3.2),
                        1.5,
                        0.75);
                q.cap(
                        p(d * (x1 - 1.5), wingY + 0.4, zLead - 1.0),
                        p(d * (x1 - 0.5), wingY - 0.5, zTrail - 2.2),
                        1.3,
                        0.7);
                in = q;
            }
            double xr = cut[3] - 1.5;
            Part tip =
                    part(
                            "wing_" + (d > 0 ? "l" : "r") + "_" + (PLATES + 1),
                            in,
                            new V(d * xr, wingY + 0.8, 0),
                            new V(d, 0, 0),
                            1.0,
                            0.7,
                            1.5,
                            0.2,
                            false);
            tip.neckWide = 2.4 * s;
            tip.rootLen = 0.5;
            tip.rootR = 0.15;
            tip.seat = 0.1;
            tip.ell(p(d * (cut[3] + 2.5), wingY + 0.8, -1.5), 4.6, 1.15, 5.2);
            tip.cap(
                    p(d * xr, wingY + 1.0, 1.8),
                    p(d * (cut[3] + 8.0), wingY + 2.0, -4.5),
                    1.4,
                    0.65);
        }

        V tj = new V(0, BODY - 0.4, -long0 * 0.82), back = new V(0, -0.05, -1).norm();
        Part tail = part("tail", body, tj, back, 1.6, 0.9, 2.8, 0.2, false);
        tail.rootLen = 1.0;
        tail.rootR = 0.3;
        tail.seat = 0.35;
        tail.cap(p(tj), p(tj.add(new V(0, -1.0, -11.0))), 2.0, 0.65);

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            V hip = new V(d * 3.8, BODY - 4.2, -0.5),
                    heel = new V(d * 4.2, 9.6, -2.6),
                    ank = new V(d * 4.4, 2.6, 0.4);
            V ta = heel.sub(hip).norm(), sa = ank.sub(heel).norm();
            Part th = part("leg_" + sd + "_upper", body, hip, ta, 1.6, 0.8, 3.0, 0.3, false);
            th.rootLen = 0.9;
            th.rootR = 0.45;
            th.cap(p(hip.add(ta.mul(1.5))), p(heel), 2.0, 1.2);
            Part sh = part("leg_" + sd + "_lower", th, heel, sa, 1.1, 0.7, 1.8, 0.15, false);
            sh.rootLen = 0.5;
            sh.rootR = 0.1;
            sh.seat = 0.2;
            sh.cap(p(heel.add(sa.mul(1.0))), p(ank), 1.2, 1.05);
            Part ft = part("leg_" + sd + "_foot", sh, ank, down, 1.1, 0.7, 1.8, 0.15, false);
            ft.rootLen = 0.2;
            ft.rootR = 0.2;
            ft.seat = 0.1;
            ft.sole = true;
            ft.ell(p(ank.x(), 1.1, ank.z() + 0.4), 1.9, 1.3, 2.2);
        }

        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("wing_")
                                            ? "arms"
                                            : q.name.equals("tail") ? "legs" : "head";
        grow(body, (int) Math.ceil((BODY + deep) * s), (int) Math.floor((BODY - deep * 0.6) * s));
    }
}
