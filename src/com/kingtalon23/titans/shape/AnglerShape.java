package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class AnglerShape extends TitanShape {
    static final int STRIPS = 4, TAIL = 4;
    private static final double HINGE = 8.0;

    public AnglerShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.ANGLER, skin, seed, scale, cls == null ? "titan" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 907);
        double rx = lerp(r, 11.2, 12.8), ry = lerp(r, 9.8, 11.2), rz = lerp(r, 15.5, 17.5);
        proportions = String.format("trench angler body %.0f x %.0f", 2 * rx, 2 * rz);

        Part disc = part("disc", null, new V(0, HINGE, 0), null, 0, 0, 0, 0.85, true);
        disc.ell(p(0, HINGE + 1.5, 0), rx, ry, rz);
        disc.ell(p(0, HINGE - 3.6, rz * 0.72), rx * 0.82, 3.6, 7.6);
        for (int i = -3; i <= 3; i++) {
            double fx = i * 2.5, fz = rz * 0.96 - Math.abs(i) * 0.65;
            disc.cap(
                    p(fx, HINGE - 2.2, fz),
                    p(fx * 0.92, HINGE + 2.6 + (3 - Math.abs(i)) * 0.45, fz + 0.6),
                    0.95,
                    0.4);
        }
        V l0 = new V(0, HINGE + ry * 0.85, rz * 0.25);
        V l1 = new V(0, HINGE + ry + 10.5, rz * 0.62);
        V l2 = new V(0, HINGE + ry + 9.2, rz * 1.28);
        V bulb = new V(0, HINGE + 4.8, rz * 1.48);
        disc.cap(p(l0), p(l1), 1.6, 1.2);
        disc.cap(p(l1), p(l2), 1.2, 0.95);
        disc.cap(p(l2), p(bulb), 0.95, 0.75);
        disc.ell(p(bulb), 2.8, 3.2, 2.8);

        for (int d = -1; d <= 1; d += 2) {
            for (int i = 0; i < STRIPS; i++) {
                double u = i / (STRIPS - 1.0);
                double z = KinematicRig.lerp(rz * 0.22, -rz * 0.42, u);
                double span = KinematicRig.lerp(11.5, 8.0, u);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                disc,
                                new V(d * (rx - 0.8), HINGE - 1.0, z),
                                new V(d, 0, 0),
                                1.4,
                                0.8,
                                1.8,
                                0.4,
                                false);
                q.neckWide = 3.0 * s;
                q.rootLen = 0.8;
                q.rootR = 0.35;
                q.cap(
                        p(d * rx, HINGE - 1.0, z),
                        p(d * (rx + span), HINGE - 1.8, z - 3.5),
                        1.6,
                        0.75);
            }
        }

        Part up = disc;
        V at = new V(0, HINGE + 0.5, -rz + 1.0), back = new V(0, 0, -1);
        for (int i = 0; i < TAIL; i++) {
            double rad = 3.6 - i * 0.65;
            Part q =
                    part(
                            "tail_" + (i + 1),
                            up,
                            at,
                            back,
                            Math.max(1.2, rad * 0.75),
                            1.1,
                            rad + 0.9,
                            0.3,
                            false);
            q.rootLen = 1.1;
            q.rootR = 0.3;
            q.seat = 0.4;
            V end = at.add(back.mul(8.2));
            q.cap(p(at.add(back.mul(1.0))), p(end), rad, Math.max(0.85, rad - 0.55));
            if (i == TAIL - 1) {
                q.cap(p(end), p(end.add(new V(0, 7.8, -6.2))), 1.5, 0.6);
                q.cap(p(end), p(end.add(new V(0, -7.0, -6.2))), 1.5, 0.6);
            }
            up = q;
            at = end;
        }
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("wing_") ? "arms" : "legs";
        grow(disc, (int) Math.ceil((HINGE + ry) * s), (int) Math.floor((HINGE - ry * 0.4) * s));
    }
}
