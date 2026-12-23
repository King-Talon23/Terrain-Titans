package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class SkyrayShape extends TitanShape {
    static final int PLATES = 3;
    static final double BODY = 22;

    public SkyrayShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.SKYRAY, skin, seed, scale, cls == null ? "titan" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 919);
        double broad = lerp(r, 10.5, 12.2), long0 = lerp(r, 15.0, 17.5), deep = lerp(r, 4.6, 5.4);
        double wingY = BODY + 0.8;
        double[] cut = {broad - 0.5, broad + 15.0, broad + 31.0, broad + 46.0};
        proportions =
                String.format(
                        "skyray span %.0f, body %.0f x %.0f", 2 * cut[3], 2 * broad, 2 * long0);

        Part body = part("body", null, new V(0, BODY, 0), null, 0, 0, 0, 0.75, true);
        body.ell(p(0, BODY, 0), broad, deep, long0);
        body.ell(p(0, BODY - 0.6, long0 * 0.48), broad * 0.88, deep * 0.72, long0 * 0.45);
        body.ell(p(0, BODY + deep * 0.78, -1.0), broad * 0.55, 2.6, long0 * 0.55);
        for (int d = -1; d <= 1; d += 2) {
            body.cap(
                    p(d * 6.8, BODY - 0.4, long0 * 0.52),
                    p(d * 8.4, BODY - 0.8, long0 * 0.95),
                    2.1,
                    1.1);
        }

        V nj = new V(0, BODY + 0.4, long0 * 0.74), na = new V(0, 0.08, 1.0).norm();
        Part n1 = part("neck_1", body, nj, na, 2.0, 0.8, 3.6, 0.25, false);
        n1.rootLen = 0.8;
        n1.rootR = 0.25;
        n1.seat = 0.35;
        V hj = nj.add(na.mul(4.5));
        n1.cap(p(nj.add(na.mul(1.0))), p(hj), 2.6, 2.2);

        Part head = part("head", n1, hj, na, 1.8, 0.8, 3.2, 0.25, false);
        head.rootLen = 0.8;
        head.rootR = 0.2;
        head.seat = 0.3;
        head.ell(p(hj.add(new V(0, 0.2, 3.0))), 4.4, 2.2, 3.8);

        for (int d = -1; d <= 1; d += 2) {
            Part in = body;
            for (int i = 0; i < PLATES; i++) {
                double x0 = cut[i], x1 = cut[i + 1];
                double u0 = (x0 - cut[0]) / (cut[3] - cut[0]);
                double u1 = (x1 - cut[0]) / (cut[3] - cut[0]);
                double zLead0 = long0 * 0.55 - u0 * 14.0, zLead1 = long0 * 0.55 - u1 * 14.0;
                double zTrail0 = -long0 * 0.65 + u0 * 6.0, zTrail1 = -long0 * 0.65 + u1 * 6.0;
                double midZ = 0.5 * (zLead0 + zTrail0);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                in,
                                new V(d * x0, wingY, midZ),
                                new V(d, 0, 0),
                                i == 0 ? 1.8 : 1.4,
                                0.9,
                                i == 0 ? 2.6 : 2.0,
                                0.25,
                                i == 0);
                q.neckWide = (i == 0 ? 5.2 : 4.2) * s;
                q.rootLen = 0.9;
                q.rootR = 0.2;
                q.seat = i == 0 ? 0.9 : 0.15;
                q.tallest = (int) Math.round(3 * Math.sqrt(s)) + 1;
                double thick = KinematicRig.lerp(2.5, 1.1, 0.5 * (u0 + u1));
                for (int k = 0; k < 4; k++) {
                    double f = k / 3.0;
                    double px0 = d * (x0 + 1.0), px1 = d * (x1 - 0.5);
                    double pz0 = KinematicRig.lerp(zLead0, zTrail0, f),
                            pz1 = KinematicRig.lerp(zLead1, zTrail1, f);
                    q.cap(
                            p(px0, wingY, pz0),
                            p(px1, wingY + (i == 2 ? 0.8 : 0), pz1),
                            thick,
                            thick * 0.82);
                }
                in = q;
            }
            double xr = cut[3] - 2.0, zr = -3.5;
            Part tip =
                    part(
                            "wing_" + (d > 0 ? "l" : "r") + "_" + (PLATES + 1),
                            in,
                            new V(d * xr, wingY + 0.6, zr),
                            new V(d, 0, 0),
                            1.1,
                            0.8,
                            1.6,
                            0.2,
                            false);
            tip.neckWide = 2.4 * s;
            tip.rootLen = 0.6;
            tip.rootR = 0.15;
            tip.seat = 0.1;
            tip.cap(
                    p(d * xr, wingY + 0.6, zr + 2.0),
                    p(d * (cut[3] + 7.5), wingY + 1.4, zr - 5.5),
                    1.4,
                    0.65);
        }

        V tj = new V(0, BODY + 0.2, -long0 * 0.85), back = new V(0, 0.04, -1).norm();
        Part tail = part("tail", body, tj, back, 1.8, 1.0, 3.4, 0.2, false);
        tail.rootLen = 1.2;
        tail.rootR = 0.3;
        tail.seat = 0.4;
        tail.cap(p(tj), p(tj.add(new V(0, 0.4, -14.0))), 2.2, 1.3);
        tail.cap(p(tj.add(new V(0, 0.4, -14.0))), p(tj.add(new V(0, 1.0, -30.0))), 1.3, 0.65);

        for (int d = -1; d <= 1; d += 2) {
            String sd = d > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            V hip = new V(d * 4.6, BODY - 3.6, 0.4),
                    heel = new V(d * 5.0, 10.2, -2.4),
                    ank = new V(d * 5.2, 2.8, 0.6);
            V ta = heel.sub(hip).norm(), sa = ank.sub(heel).norm();
            Part th = part("leg_" + sd + "_upper", body, hip, ta, 1.8, 0.9, 3.4, 0.3, false);
            th.rootLen = 1.0;
            th.rootR = 0.5;
            th.cap(p(hip.add(ta.mul(1.8))), p(heel), 2.2, 1.3);
            Part sh = part("leg_" + sd + "_lower", th, heel, sa, 1.2, 0.8, 2.0, 0.15, false);
            sh.rootLen = 0.5;
            sh.rootR = 0.1;
            sh.seat = 0.2;
            sh.cap(p(heel.add(sa.mul(1.2))), p(ank), 1.3, 1.15);
            Part ft = part("leg_" + sd + "_foot", sh, ank, down, 1.2, 0.8, 2.0, 0.15, false);
            ft.rootLen = 0.2;
            ft.rootR = 0.25;
            ft.seat = 0.1;
            ft.sole = true;
            ft.ell(p(ank.x(), 1.1, ank.z() + 0.4), 2.0, 1.4, 2.4);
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
