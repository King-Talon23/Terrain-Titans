package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;

import java.util.Random;

public final class LionfishShape extends TitanShape {
    static final int STRIPS = 4, TAIL = 4;
    private static final double HINGE = 6.0;

    public LionfishShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.LIONFISH, skin, seed, scale, cls == null ? "brute" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 901);
        double bodyR = lerp(r, 7.2, 8.4), bodyL = lerp(r, 14.5, 16.5);
        proportions = String.format("coral lionfish body %.0f x %.0f", 2 * bodyR, 2 * bodyL);

        Part disc = part("disc", null, new V(0, HINGE, 0), null, 0, 0, 0, 0.7, true);
        disc.ell(p(0, HINGE + 1.2, 0), bodyR, bodyR * 0.92, bodyL);
        disc.ell(p(0, HINGE + 0.8, bodyL * 0.65), bodyR * 0.62, bodyR * 0.68, 5.2);
        for (int i = 0; i < 7; i++) {
            double u = i / 6.0;
            double z = KinematicRig.lerp(bodyL * 0.45, -bodyL * 0.65, u);
            double spineH = KinematicRig.lerp(13.5, 8.5, Math.abs(u - 0.35));
            double sweep = KinematicRig.lerp(2.5, -6.5, u);
            disc.cap(
                    p(0, HINGE + bodyR * 0.72, z),
                    p(0, HINGE + bodyR * 0.72 + spineH, z + sweep),
                    1.35,
                    0.55);
        }

        for (int d = -1; d <= 1; d += 2) {
            for (int i = 0; i < STRIPS; i++) {
                double u = i / (STRIPS - 1.0);
                double z = KinematicRig.lerp(bodyL * 0.38, -bodyL * 0.35, u);
                double span = KinematicRig.lerp(19.5, 13.0, u);
                double sweep = KinematicRig.lerp(3.5, -6.0, u);
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                disc,
                                new V(d * (bodyR - 0.6), HINGE, z),
                                new V(d, 0, 0),
                                1.4,
                                0.8,
                                1.8,
                                0.4,
                                false);
                q.neckWide = 3.2 * s;
                q.rootLen = 0.8;
                q.rootR = 0.35;
                q.cap(
                        p(d * bodyR, HINGE, z),
                        p(d * (bodyR + span), HINGE + 3.2 - u * 2.0, z + sweep),
                        1.45,
                        0.6);
                q.cap(
                        p(d * bodyR, HINGE - 1.2, z - 1.4),
                        p(d * (bodyR + span * 0.82), HINGE - 1.8, z + sweep - 2.6),
                        1.15,
                        0.5);
            }
        }

        Part up = disc;
        V at = new V(0, HINGE, -bodyL + 0.5), back = new V(0, 0, -1);
        for (int i = 0; i < TAIL; i++) {
            double rad = 2.6 - i * 0.45;
            Part q =
                    part(
                            "tail_" + (i + 1),
                            up,
                            at,
                            back,
                            Math.max(1.0, rad * 0.75),
                            1.0,
                            rad + 0.8,
                            0.25,
                            false);
            q.rootLen = 1.0;
            q.rootR = 0.25;
            q.seat = 0.35;
            V end = at.add(back.mul(6.8));
            q.cap(p(at.add(back.mul(1.0))), p(end), rad, Math.max(0.7, rad - 0.4));
            if (i == TAIL - 1) {
                q.cap(p(end), p(end.add(new V(0, 6.2, -5.5))), 1.2, 0.55);
                q.cap(p(end), p(end.add(new V(0, -5.5, -5.5))), 1.2, 0.55);
            }
            up = q;
            at = end;
        }
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("wing_") ? "arms" : "legs";
        grow(
                disc,
                (int) Math.ceil((HINGE + bodyR) * s),
                (int) Math.floor((HINGE - bodyR * 0.5) * s));
    }
}
