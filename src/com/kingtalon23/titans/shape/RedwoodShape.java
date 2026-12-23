package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class RedwoodShape extends TitanShape {
    final List<Prim> leaf = new ArrayList<>(), wood = new ArrayList<>();
    final double hip, shoulderY, crownY, topY, legGap;
    private double tiers = 1, scarA = Double.NaN, scarH;
    final V eyeL, eyeR, mouth;

    public RedwoodShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.REDWOOD, skin, seed, scale, cls);
    }

    public static RedwoodShape greatroot(TitanSkin skin, long seed, double scale, String cls) {
        return new RedwoodShape(TitanSpecies.of("greatroot"), skin, seed, scale, cls);
    }

    private RedwoodShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(kind, skin, seed, scale, cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 23);
        final double nl = 2.0;
        double girth = lerp(r, 0.94, 1.08),
                tall = lerp(r, 0.95, 1.06),
                droop = lerp(r, 0.8, 1.0),
                crownW = lerp(r, 0.9, 1.12);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4606);
        crownW *= lerp(rv, 0.8, 1.28);
        tiers = lerp(rv, 0.8, 1.45);
        scarA = rv.nextDouble() < 0.55 ? lerp(rv, -Math.PI, Math.PI) : Double.NaN;
        scarH = lerp(rv, 10, 22);
        variety =
                String.format(
                        "crown %.2f wide, tiers %.2f apart, %s",
                        crownW,
                        tiers,
                        Double.isNaN(scarA)
                                ? "no fire scar"
                                : String.format("a fire scar %.0f high", scarH));
        legGap = 7.4 * girth;
        double ankle = 5, kneeY = ankle + 12 + nl, h = kneeY + 12 + nl;
        hip = h;
        shoulderY = h + 30 * tall;
        crownY = h + 44 * tall;
        topY = crownY + 52 * tall;
        proportions =
                String.format(
                        "girth %.2f, tall %.2f, droop %.2f, crown %.2f",
                        girth, tall, droop, crownW);

        Part torso = part("torso", null, new V(0, h + 4, 0), null, 0, 0, 0, 0.6, false);
        wood(torso.cap(p(0, h - 3, 0), p(0, h + 4, 0), 13.0 * girth, 10.5 * girth));
        wood(torso.cap(p(0, h + 4, 0), p(0, h + 14, 0), 10.5 * girth, 7.0 * girth));
        wood(torso.cap(p(0, h + 14, 0), p(0, crownY + 2, 0), 7.0 * girth, 4.8 * girth));
        wood(torso.ell(p(0, h, 0), 13.0 * girth, 3.5, 11.0 * girth));
        for (int i = 0; i < 5; i++) {
            double a = i * 2 * Math.PI / 5 + lerp(r, -0.3, 0.3);
            wood(
                    torso.cap(
                            p(Math.sin(a) * 9 * girth, h + 1, Math.cos(a) * 8 * girth),
                            p(Math.sin(a) * 6 * girth, h + 14, Math.cos(a) * 5.5 * girth),
                            3.2,
                            1.2));
        }
        eyeL = new V(3.4, shoulderY + 7, 0);
        eyeR = new V(-3.4, shoulderY + 7.6, 0);
        mouth = new V(0, shoulderY + 1.5, 0);
        sprays(torso, r, shoulderY + 6, crownY - 1, 9.5 * crownW, 7.5 * crownW, girth * 5.2);

        V hj = new V(0, crownY, 0), up = new V(0, 1, 0);
        Part head = part("head", torso, hj, up, 4.2 * girth, nl, 6.0, 0.6, false);
        wood(head.cap(p(0, crownY + nl, 0), p(0, topY, 0), 4.8 * girth, 0.8));
        sprays(head, r, crownY + 3, topY - 3, 8.5 * crownW, 2.0, girth * 4.6);
        leaf.add(last(head.ell(p(0, topY - 1, 0), 2.6, 4.0, 2.6)));

        for (int side = -1; side <= 1; side += 2) {
            String sd = side > 0 ? "l" : "r";
            V sj = new V(side * 5.6 * girth, shoulderY, 0.8),
                    sa = new V(side * 0.6, -0.75 * droop, 0.15).norm();
            Part ua = part("arm_" + sd + "_upper", torso, sj, sa, 3.0, nl, 6.5, 0.6, false);
            V ball = sj.add(sa.mul(nl + 2.4)),
                    ej = ball.add(new V(side * 0.55, -0.8 * droop, 0.2).norm().mul(18));
            wood(ua.ell(p(ball), 3.6, 3.4, 3.6));
            wood(ua.cap(p(ball), p(ej), 3.2, 2.5));
            for (int i = 1; i <= 5; i++) {
                V at = p(ball).add(p(ej).sub(p(ball)).mul(i / 5.4));
                double a = i * 2.1;
                leaf.add(
                        last(
                                ua.ell(
                                        at.add(new V(Math.cos(a) * 1.5, 2.4, Math.sin(a) * 3.2)),
                                        4.4,
                                        1.4,
                                        4.0)));
                leaf.add(
                        last(
                                ua.ell(
                                        at.add(new V(side * 1.2, -2.6, -Math.sin(a) * 2.5)),
                                        3.4,
                                        1.2,
                                        3.2)));
            }
            V ea = new V(side * 0.22, -0.92, 0.3).norm();
            Part fa = part("arm_" + sd + "_lower", ua, ej, ea, 2.6, nl, 5.5, 0.6, false);
            V wrist = ej.add(ea.mul(nl + 14));
            wood(fa.cap(p(ej.add(ea.mul(nl + 0.5))), p(wrist), 2.5, 1.8));
            for (int f = 0; f < 5; f++) {
                double a = (f - 2) * 0.42;
                V d =
                        new V(
                                        ea.x() + side * Math.sin(a) * 0.6,
                                        ea.y(),
                                        ea.z() + Math.cos(a) * 0.55)
                                .norm();
                wood(fa.cap(p(wrist), p(wrist.add(d.mul(lerp(r, 6, 8.5)))), 1.4, 0.7));
            }
            for (int i = 0; i < 4; i++) {
                V at = ej.add(ea.mul(3 + i * 3.6));
                double a = i * 2.4 + side;
                leaf.add(
                        last(
                                fa.ell(
                                        p(at.add(new V(Math.cos(a) * 2.6, 0.4, Math.sin(a) * 2.6))),
                                        3.8,
                                        1.3,
                                        3.6)));
            }
            leaf.add(last(fa.ell(p(wrist.add(ea.mul(4))), 4.6, 1.6, 4.6)));
        }

        for (int side = -1; side <= 1; side += 2) {
            String sd = side > 0 ? "l" : "r";
            V down = new V(0, -1, 0);
            V hipJ = new V(side * legGap, h, 0),
                    knee = new V(side * (legGap + 0.4), kneeY, 0.8),
                    ank = new V(side * (legGap + 0.6), ankle, 0);
            Part th = part("leg_" + sd + "_upper", torso, hipJ, down, 5.0, nl, 7.0, 0.6, false);
            wood(
                    th.cap(
                            p(hipJ.x(), h - nl - 1.5, 0),
                            p(knee.x(), kneeY + 0.8, knee.z()),
                            6.7 * girth,
                            6.1 * girth));
            Part sh = part("leg_" + sd + "_lower", th, knee, down, 4.6, nl, 6.6, 0.6, false);
            wood(
                    sh.cap(
                            p(knee.x(), kneeY - nl - 1, knee.z()),
                            p(ank.x(), ankle + 0.8, 0),
                            6.0 * girth,
                            5.6 * girth));
            for (int i = 0; i < 4; i++) {
                double a = lerp(r, 0, 2 * Math.PI), y = lerp(r, ankle + 2, kneeY - 3);
                V from = p(knee.x() + Math.sin(a) * 5.2, y, Math.cos(a) * 5.2);
                wood(
                        sh.cap(
                                from,
                                from.add(
                                        new V(
                                                Math.sin(a) * 2.5,
                                                -lerp(r, 4, 7),
                                                Math.cos(a) * 2.5)),
                                1.1,
                                0.5));
            }
            Part ft = part("leg_" + sd + "_foot", sh, ank, down, 4.2, 1.5, 6.4, 0.6, false);
            ft.rootLen = 0.3;
            ft.rootR = 0.6;
            ft.sole = true;
            wood(ft.ell(p(ank.x(), 2.2, 0.8), 7.2 * girth, 3.4, 7.6 * girth));
            int roots = 6;
            for (int i = 0; i < roots; i++) {
                double a =
                        (side > 0 ? 0.55 : -0.55)
                                + (i - (roots - 1) / 2.0) * 0.6
                                + lerp(r, -0.15, 0.15);
                double len = lerp(r, 12, 17) * (Math.cos(a) > 0 ? 1 : 0.75);
                V from = p(ank.x() + Math.sin(a) * 4, 2.6, Math.cos(a) * 4),
                        to = p(ank.x() + Math.sin(a) * len, 0.5, Math.cos(a) * len);
                wood(ft.cap(from, to, 3.0, 1.1));
            }
        }
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("leg_")
                                    ? "legs"
                                    : q.name.startsWith("arm_") ? "arms" : "head";
        grow(torso, (int) Math.floor((h + 6) * s), (int) Math.floor((h - 1) * s));
    }

    private void sprays(
            Part q, Random r, double y0, double y1, double R0, double R1, double trunkR) {
        for (double y = y0; y < y1; y += lerp(r, 2.6, 3.6) * tiers) {
            double t = (y - y0) / (y1 - y0), R = R0 + (R1 - R0) * t, tr = trunkR * (1 - 0.7 * t);
            int spokes = 3 + r.nextInt(3);
            double a0 = lerp(r, 0, 2 * Math.PI);
            for (int k = 0; k < spokes; k++) {
                double a = a0 + k * 2 * Math.PI / spokes + lerp(r, -0.4, 0.4),
                        L = R * lerp(r, 0.7, 1.1);
                V from = p(Math.sin(a) * tr * 0.6, y, Math.cos(a) * tr * 0.6),
                        to = p(Math.sin(a) * (tr + L), y - L * 0.22, Math.cos(a) * (tr + L));
                wood(q.cap(from, to, 1.2, 0.6));
                int pads = Math.max(1, (int) Math.round(L / 4.5));
                for (int i = 0; i < pads; i++) {
                    double f = 0.45 + 0.55 * (i + 1) / pads,
                            pr = 2.6 + 1.6 * (1 - t) * lerp(r, 0.8, 1.2);
                    V c =
                            p(
                                    Math.sin(a) * (tr + L * f),
                                    y - L * 0.22 * f + 0.6,
                                    Math.cos(a) * (tr + L * f));
                    leaf.add(last(q.ell(c, pr, 1.3, pr)));
                }
            }
        }
    }

    private Prim last(Part q) {
        return q.prims.get(q.prims.size() - 1);
    }

    private void wood(Part q) {
        wood.add(last(q));
    }

    public static boolean bark(String block) {
        return block.equals("Wood_Redwood_Trunk")
                || block.equals("Wood_Cedar_Trunk")
                || block.equals("Wood_Fir_Trunk");
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        if (q.parent != null) return true;
        for (int d = 1; d <= 3; d++)
            if (!q.vox.containsKey(key(x + d, y, z))
                    || !q.vox.containsKey(key(x - d, y, z))
                    || !q.vox.containsKey(key(x, y, z + d))
                    || !q.vox.containsKey(key(x, y, z - d))
                    || !q.vox.containsKey(key(x, y + d, z))) return true;
        return false;
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = bx + 0.5, y = by - yShift + 0.5, z = bz + 0.5;
        boolean inWood = false;
        for (Prim m : wood)
            if (m.dist(x, y, z) < 0.35) {
                inWood = true;
                break;
            }
        if (!inWood) for (Prim m : leaf) if (m.dist(x, y, z) < 0.6) return "Plant_Leaves_Redwood";
        if (layer == CORE) return "Wood_Redwood_Trunk_Full";
        double X = x / s, Y = y / s, Z = z / s;
        if (q.parent == null) {
            double ang = Math.atan2(X, Z), rr = Math.hypot(X, Z);
            for (V e : new V[] {eyeL, eyeR}) {
                double ea = Math.atan2(e.x(), 9), d = Math.hypot((ang - ea) * rr, Y - e.y());
                if (Z > 0 && d < 1.3) return "Wood_Burnt_Trunk";
                if (Z > 0 && d < 2.2) return "Wood_Fir_Trunk";
            }
            if (Z > 0 && Math.abs(X) < 1.0 + 0.5 * Math.sin(Y) && Math.abs(Y - mouth.y()) < 3.2)
                return "Wood_Fir_Trunk";
        }
        double ang = Math.atan2(X, Z), circ = ang * Math.hypot(X, Z) / Math.max(1, s * 0.0 + 1);
        double wig = 0.45 * noise.fbm(X * 0.1, Y * 0.05, Z * 0.1, 2), cell = (circ + wig) / 3.2;
        double col = Math.floor(cell), row = (Y + 13 * noise.u((int) col, 31, 7)) / 14.0;
        boolean seam = cell - col < 0.2 || row - Math.floor(row) < 0.04;
        if (q.parent == null
                && !Double.isNaN(scarA)
                && layer != CORE
                && Y > hip - 2
                && Y < hip + scarH) {
            double da = Math.abs(Math.IEEEremainder(ang - scarA, 2 * Math.PI)),
                    w = 0.55 * (1 - (Y - hip + 2) / (scarH + 2)) + 0.12;
            if (da < w) return da < w * 0.6 ? "Wood_Burnt_Trunk" : "Wood_Fir_Trunk";
        }
        if (layer == SIDE
                && seam
                && (q.parent == null || q.name.startsWith("leg_") || q.name.equals("head")))
            return "Wood_Fir_Trunk";
        return u > 0.82 ? "Wood_Cedar_Trunk" : "Wood_Redwood_Trunk";
    }
}
