package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class SealShape extends TitanShape {
    static final int STRIPS = 4, TAIL = 4;
    private static final double HINGE = 5.5;

    public SealShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.SEAL, skin, seed, scale, cls == null ? "brute" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 913);
        double rx = lerp(r, 8.2, 9.4), ry = lerp(r, 6.2, 7.2), rz = lerp(r, 16.5, 18.5);
        proportions = String.format("berg seal %.0f long x %.0f wide", 2 * rz, 2 * rx);

        Part disc = part("disc", null, new V(0, HINGE, 0), null, 0, 0, 0, 0.75, true);
        disc.ell(p(0, HINGE + 0.8, 0), rx, ry, rz);
        disc.ell(p(0, HINGE + 2.6, rz * 0.84), 5.2, 4.4, 5.8);
        disc.ell(p(0, HINGE + 1.6, rz * 1.08), 3.4, 2.6, 3.4);
        for (int i = -2; i <= 2; i++) {
            double z = i * 5.2;
            disc.cap(
                    p(lerp(r, -2.5, 2.5), HINGE + ry * 0.65, z),
                    p(lerp(r, -2.0, 2.0), HINGE + ry + lerp(r, 3.2, 6.5), z - 1.5),
                    3.2,
                    1.4);
        }

        for (int d = -1; d <= 1; d += 2) {
            for (int i = 0; i < STRIPS; i++) {
                double u = i / (STRIPS - 1.0);
                double z = KinematicRig.lerp(rz * 0.42, -rz * 0.20, u);
                double span = KinematicRig.lerp(14.5, 7.5, u);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                disc,
                                new V(d * (rx - 0.6), HINGE - 0.6, z),
                                new V(d, 0, 0),
                                1.4,
                                0.8,
                                1.8,
                                0.4,
                                false);
                q.neckWide = 3.4 * s;
                q.rootLen = 0.8;
                q.rootR = 0.35;
                q.cap(
                        p(d * rx, HINGE - 0.6, z),
                        p(d * (rx + span), HINGE - 1.4, z - 5.2),
                        2.1 - u * 0.4,
                        0.9);
            }
        }

        Part up = disc;
        V at = new V(0, HINGE, -rz + 1.0), back = new V(0, 0, -1);
        for (int i = 0; i < TAIL; i++) {
            double rad = 4.2 - i * 0.75;
            Part q =
                    part(
                            "tail_" + (i + 1),
                            up,
                            at,
                            back,
                            Math.max(1.2, rad * 0.75),
                            1.1,
                            rad + 0.8,
                            0.3,
                            false);
            q.rootLen = 1.1;
            q.rootR = 0.3;
            q.seat = 0.4;
            V end = at.add(back.mul(6.8));
            q.cap(p(at.add(back.mul(1.0))), p(end), rad, Math.max(1.0, rad - 0.6));
            if (i == TAIL - 1) {
                for (int d = -1; d <= 1; d += 2) {
                    q.cap(p(end), p(end.add(new V(d * 6.5, -0.4, -7.2))), 1.8, 0.8);
                }
            }
            up = q;
            at = end;
        }
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("wing_") ? "arms" : "legs";
        grow(disc, (int) Math.ceil((HINGE + ry) * s), (int) Math.floor((HINGE - ry * 0.4) * s));
    }
}
