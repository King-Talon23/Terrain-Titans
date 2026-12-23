package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class OwlShape extends TitanShape {
    static final int PLATES = 3;
    static final double BODY = 22;

    public OwlShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.OWL, skin, seed, scale, cls == null ? "brute" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 823);
        double broad = lerp(r, 8.6, 9.8), long0 = lerp(r, 11.2, 12.6), deep = lerp(r, 7.2, 8.2);
        double wingY = BODY + 2.4;
        double[] cut = {broad - 0.5, broad + 12.5, broad + 24.5, broad + 35.0};
        proportions = String.format("pine owl span %.0f", 2 * cut[3]);

        Part body = part("body", null, new V(0, BODY, 0), null, 0, 0, 0, 0.9, true);
        body.ell(p(0, BODY, 0), broad, deep, long0);
        body.ell(p(0, BODY - 1.2, long0 * 0.32), broad * 0.92, deep * 0.88, long0 * 0.62);

        V nj = new V(0, BODY + 3.2, long0 * 0.64), na = new V(0, 0.45, 0.89).norm();
        Part n1 = part("neck_1", body, nj, na, 2.2, 0.8, 3.6, 0.25, false);
        n1.rootLen = 0.9;
        n1.rootR = 0.3;
        n1.seat = 0.35;
        V hj = nj.add(na.mul(3.6));
        n1.cap(p(nj.add(na.mul(0.8))), p(hj), 3.4, 3.2);

        Part head = part("head", n1, hj, new V(0, 0.2, 0.98).norm(), 2.0, 0.8, 3.4, 0.25, false);
        head.rootLen = 0.8;
        head.rootR = 0.25;
        head.seat = 0.3;
        V hc = hj.add(new V(0, 2.0, 2.2));
        head.ell(p(hc), 5.2, 4.4, 4.2);
        head.cap(p(hc.add(new V(0, -0.4, 3.4))), p(hc.add(new V(0, -2.4, 5.2))), 1.4, 0.55);
        for (int d = -1; d <= 1; d += 2) {
            head.cap(
                    p(hc.add(new V(d * 3.4, 3.0, 0.4))),
                    p(hc.add(new V(d * 6.4, 8.2, -1.2))),
                    1.8,
                    0.65);
        }

        for (int d = -1; d <= 1; d += 2) {
            Part in = body;
            for (int i = 0; i < PLATES; i++) {
                double x0 = cut[i], x1 = cut[i + 1], xm = 0.5 * (x0 + x1);
                double chord = 10.2 - i * 1.4;
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                new V(d * x0, wingY, -1.0),
                                new V(d, 0, 0),
                                i == 0 ? 1.8 : 1.4,
                                0.9,
                                2.2,
                                0.25,
                                i == 0);
                q.neckWide = 5.2 * s;
                q.rootLen = 0.9;
                q.rootR = 0.2;
                q.seat = i == 0 ? 0.9 : 0.15;
                q.ell(p(d * xm, wingY, -1.8), 0.58 * (x1 - x0) + 1.2, 1.85 - i * 0.22, chord);
                q.cap(
                        p(d * (x0 + 0.5), wingY + 0.3, 5.2 - i * 0.8),
                        p(d * (x1 - 0.3), wingY + 0.2, 4.4 - i * 0.8),
                        2.3 - i * 0.2,
                        2.0 - i * 0.2);
                in = q;
            }
            double xr = cut[3] - 1.5;
            Part tip =
                    part(
                            "wing_" + (d > 0 ? "l" : "r") + "_" + (PLATES + 1),
                            in,
                            new V(d * xr, wingY, -1.5),
                            new V(d, 0, 0),
                            1.1,
                            0.8,
                            1.6,
                            0.2,
                            false);
            tip.neckWide = 2.8 * s;
            tip.rootLen = 0.6;
            tip.rootR = 0.15;
            tip.seat = 0.1;
            tip.ell(p(d * (cut[3] + 2.8), wingY, -2.0), 5.2, 1.5, 7.6);
        }

        V tj = new V(0, BODY - 0.6, -long0 * 0.84), back = new V(0, -0.04, -1).norm();
        Part tail = part("tail", body, tj, back, 2.0, 1.0, 3.6, 0.25, false);
        tail.rootLen = 1.2;
        tail.rootR = 0.35;
        tail.seat = 0.4;
        tail.ell(p(tj.add(new V(0, -0.4, -5.5))), 6.8, 1.6, 6.2);

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            V hip = new V(d * 4.4, BODY - 5.0, 0.4),
                    heel = new V(d * 4.8, 10.6, -2.2),
                    ank = new V(d * 5.0, 3.0, 0.6);
            V ta = heel.sub(hip).norm(), sa = ank.sub(heel).norm();
            Part th = part("leg_" + sd + "_upper", body, hip, ta, 2.0, 1.0, 3.6, 0.4, false);
            th.rootLen = 1.1;
            th.rootR = 0.6;
            th.cap(p(hip.add(ta.mul(1.6))), p(heel), 2.8, 1.6);
            Part sh = part("leg_" + sd + "_lower", th, heel, sa, 1.3, 0.8, 2.0, 0.18, false);
            sh.rootLen = 0.5;
            sh.rootR = 0.1;
            sh.seat = 0.2;
            sh.cap(p(heel.add(sa.mul(1.0))), p(ank), 1.4, 1.3);
            Part ft = part("leg_" + sd + "_foot", sh, ank, down, 1.3, 0.8, 2.0, 0.18, false);
            ft.rootLen = 0.2;
            ft.rootR = 0.25;
            ft.seat = 0.1;
            ft.sole = true;
            ft.ell(p(ank.x(), 1.2, ank.z() + 0.4), 2.3, 1.6, 2.8);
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
