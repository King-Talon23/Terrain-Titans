package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class RayShape extends TitanShape {
    static final int STRIPS = 4, TAIL = 4;
    private static final double HINGE = 2.9;

    private final double half, front, rear, wide0, sweep, swell, hump, humpR, pf, pr, thick;
    private final double[] cut = new double[STRIPS + 1], side = new double[STRIPS];
    private final List<double[]> marks = new ArrayList<>();
    private final double eyeX, eyeZ;
    private Part last;

    public RayShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.STINGRAY,
                skin,
                seed,
                scale,
                cls == null ? TitanHealthConfig.classFor(48 * scale) : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 29);
        half = lerp(r, 31, 36.5);
        front = lerp(r, 20, 23.5);
        rear = lerp(r, 22, 26);
        wide0 = lerp(r, 0.5, 3.5);
        sweep = lerp(r, 1.5, 5.5);
        swell = lerp(r, 0.92, 1.1);
        hump = lerp(r, 7.4, 9.2);
        humpR = lerp(r, 8.6, 10.2);
        pf = lerp(r, 1.24, 1.5);
        pr = lerp(r, 1.12, 1.34);
        thick = lerp(r, 4.6, 5.6);
        double link = lerp(r, 12.2, 15), tailR = lerp(r, 2.5, 3.1), spine = lerp(r, 6.5, 9.5);
        proportions =
                String.format(
                        "%.0f wide, disc %.0f long, tail %.0f, widest %.1f before the middle, tips"
                                + " %.1f back, hump %.1f high and %.1f wide, edge %.2f/%.2f",
                        2 * half,
                        front + rear,
                        4 * link + 3,
                        wide0,
                        sweep,
                        hump,
                        2 * humpR,
                        pf,
                        pr);

        double z0 = front * 0.76, z1 = -rear * 0.64;
        for (int i = 0; i <= STRIPS; i++) cut[i] = z0 + (z1 - z0) * i / STRIPS;
        for (int i = 0; i < STRIPS; i++) {
            double z = (cut[i] + cut[i + 1]) / 2 / 27;
            side[i] = 12.8 * Math.sqrt(1 - z * z);
        }

        Part disc = part("disc", null, new V(0, HINGE, 0), null, 0, 0, 0, 0.9, true);
        disc.prims.add(
                Prim.form(new V(0, 4 * s, 0), new V((half + 3) * s, 12 * s, 30 * s), this::body));
        disc.only = (x, y, z) -> strip(x, z) < 0;
        disc.ell(p(0, 2.8, front - 1.5), 3.4, 2.0, 3.4);
        for (int d = -1; d <= 1; d += 2) disc.ell(p(d * 5.2, 2.5, -rear + 1.0), 3.4, 1.5, 4.4);
        for (int i = 0; i < 3; i++)
            disc.ell(
                    p(lerp(r, -0.7, 0.7), 5.6 - 0.9 * i, -10.5 - 3.6 * i), 2.3, 2.2 - 0.3 * i, 2.8);
        int lumps = 4 + r.nextInt(4);
        for (int i = 0; i < lumps; i++) {
            double a = lerp(r, 0, Math.PI * 2), d = lerp(r, 7.5, 12), h = lerp(r, 1.6, 2.6);
            disc.ell(
                    p(
                            Math.cos(a) * d,
                            top(Math.cos(a) * d, Math.sin(a) * d) - 0.4,
                            Math.sin(a) * d),
                    h,
                    h * 0.9,
                    h);
        }
        eyeX = lerp(r, 6.2, 7.6);
        eyeZ = front * 0.6;
        for (int d = -1; d <= 1; d += 2)
            disc.ell(p(d * eyeX, top(eyeX, eyeZ) + 1.0, eyeZ), 3.0, 3.2, 3.3);

        for (int d = -1; d <= 1; d += 2)
            for (int i = 0; i < STRIPS; i++) {
                double z = (cut[i] + cut[i + 1]) / 2, long2 = (cut[i] - cut[i + 1]) / 2;
                Part q =
                        part(
                                "wing_" + (d > 0 ? "l" : "r") + "_" + (i + 1),
                                disc,
                                new V(d * side[i], HINGE, z),
                                new V(d, 0, 0),
                                1.7,
                                1.1,
                                2.0,
                                0.9,
                                true);
                final int me = i, to = d;
                q.prims.add(
                        Prim.form(
                                new V(d * (side[i] + half) / 2 * s, 4 * s, (z - 2) * s),
                                new V((half - side[i]) / 2 * s + 3, 12 * s, (long2 + 5) * s),
                                this::body));
                q.only = (x, y, zz) -> x * to > 0 && strip(x, zz) == me;
                q.neckWide = 0.92 * long2 * s;
                q.rootLen = 1.2;
                q.rootR = 0.7;
                q.tallest = (int) Math.round(7 * Math.sqrt(s)) + 1;
            }

        Part up = disc;
        V at = new V(0, HINGE, -rear + 0.5), back = new V(0, 0, -1);
        for (int i = 0; i < TAIL; i++) {
            double a = tailR * (1 - 0.2 * i),
                    b = tailR * (1 - 0.2 * (i + 1)),
                    nl = i == 0 ? 1.6 : 1.3;
            Part q =
                    part(
                            "tail_" + (i + 1),
                            up,
                            at,
                            back,
                            Math.max(1.3, a * 0.78),
                            nl,
                            a + 1.2,
                            0.35,
                            false);
            q.rootLen = 1.5;
            q.rootR = 0.25;
            q.seat = 0.4;
            V from = at.add(back.mul(nl + 0.8)), end = at.add(back.mul(link));
            q.cap(from, end, a, b);
            if (i < TAIL - 1)
                for (int k = 0; k < 2; k++)
                    q.ell(
                            p(0, HINGE + a * 0.85, from.z() - (k + 0.5) * link * 0.38),
                            0.9,
                            1.1,
                            1.5);
            else {
                V foot = at.add(back.mul(link * 0.45)).add(new V(0, a * 0.6, 0));
                q.cap(foot, foot.add(new V(0, 2.4, -spine * 0.55)), 1.35, 1.05);
                q.cap(
                        foot.add(new V(0, 2.4, -spine * 0.55)),
                        foot.add(new V(0, 2.9, -spine)),
                        1.05,
                        0.55);
                for (int k = -1; k <= 1; k += 2)
                    q.cap(
                            foot.add(new V(0, 1.6, -spine * 0.35)),
                            foot.add(new V(k * 2.3, 1.2, -spine * 0.12)),
                            0.8,
                            0.45);
                last = q;
            }
            up = q;
            at = end;
        }
        int n = 7 + r.nextInt(6);
        for (int t = 0; t < 200 && marks.size() < 2 * n; t++) {
            double x = lerp(r, 3, half * 0.82),
                    z = lerp(r, -rear * 0.7, front * 0.75),
                    w = lerp(r, 1.2, 2.5),
                    o = around(x, z);
            if (o > 0.82 || Math.hypot(x - eyeX, z - eyeZ) < 5) continue;
            boolean far = true;
            for (double[] m : marks)
                if (Math.hypot(m[0] - x, m[1] - z) < m[2] + w + 2.2) far = false;
            if (!far) continue;
            double ring = w > 1.7 && r.nextDouble() < 0.6 ? 1 : 0;
            marks.add(new double[] {x, z, w, ring});
            marks.add(new double[] {-x, z, w, ring});
        }
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("wing_") ? "arms" : "legs";
        grow(disc, (int) Math.ceil((thick + hump) * s), 0);
    }

    private double around(double x, double z) {
        double u = Math.abs(x) / half, zz = z - wide0 + sweep * u * u, p = zz > 0 ? pf : pr;
        return Math.pow(
                Math.pow(u, p)
                        + Math.pow(Math.abs(zz) / (zz > 0 ? front - wide0 : rear + wide0), p),
                1 / p);
    }

    private double top(double x, double z) {
        double o = Math.min(1, around(x, z)), d = Math.hypot(x, (z - 1) * 0.86) / humpR;
        return 2.2
                + thick * Math.pow(1 - o, 0.62)
                + hump * Math.exp(-d * d * d * 0.9) * (d < 3 ? 1 : 0);
    }

    private double body(double bx, double by, double bz) {
        double s = scale, x = bx / s, y = by / s, z = bz / s, o = around(x, z);
        double wave = 0.035 * noise.fbm(x * 0.11 + 9, 4.4, z * 0.11, 2) * Math.min(1, o);
        double
                out =
                        (o - 1 + wave)
                                * (x == 0 && z == 0 ? 20 : Math.max(16, Math.hypot(x, z) * 0.8)),
                low = 1.1 * Math.pow(Math.min(1, o), 3);
        return Math.max(out, Math.max(0.8 * (y - top(x, z)), low - y)) * s;
    }

    private int strip(double bx, double bz) {
        double x = Math.abs(bx / scale), z = bz / scale;
        for (int i = 0; i < STRIPS; i++)
            if (x > side[i] && z <= seam(i, x, side[i]) && z > seam(i + 1, x, side[i])) return i;
        return -1;
    }

    private double seam(int i, double x, double from) {
        double o = x - 12;
        return cut[i]
                + (o <= 0
                        ? 0
                        : -0.1 * o
                                + 0.5
                                        * noise.fbm(o * 0.16 + i * 7.7, 1.5, 0.5, 2)
                                        * Math.min(1, o / 4));
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("top of the back", 0, 1, -0.05));
    }

    @Override
    public int reach() {
        return (int) (half * scale) + 8;
    }

    @Override
    void planned() {
        for (int d = -1; d <= 1; d += 2)
            for (double x = 2; x < 12; x += 0.4)
                for (double z = -4; z < 5; z += 0.4)
                    for (int y = 1; y < 12 * scale; y++)
                        clear.add(
                                key(
                                        (int) Math.floor(d * x * scale),
                                        (int) Math.floor((top(x, eyeZ + z) + 1) * scale)
                                                + y
                                                + yShift,
                                        (int) Math.floor((eyeZ + z) * scale)));
        if (room == null) return;
        for (long k : room.thin)
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    for (int y = 1; y < 24 * scale; y++)
                        clear.add(key(kx(k) + dx, ky(k) + y, kz(k) + dz));
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        if (layer != TOP && layer != SIDE && layer != SUB) return null;
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (q == last && y > HINGE + 1.15 * 1.0 && !skin.spine.isEmpty() && layer != SUB)
            return skin.spine.pick(u);
        if (q.name.startsWith("tail_"))
            return layer == SUB
                    ? null
                    : y < HINGE - 0.9
                            ? skin.belly.pick(u)
                            : skin.spots.isEmpty()
                                            || Math.floorMod((int) Math.floor((z + 100) / 1.9), 3)
                                                    != 0
                                    ? null
                                    : skin.spots.pick(0.2);
        if (q.parent == null) {
            double ex = Math.abs(x) - eyeX, ey = y - top(eyeX, eyeZ) - 1.7, ez = z - eyeZ;
            double e = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (e < 4.2 && ey > -2 && !skin.eye.isEmpty())
                return Math.hypot(ey - 0.3, ez - 0.4) < 1.6 && ex > 0.9
                        ? skin.eye.pick(0)
                        : skin.belly.pick(u);
        }
        if (y < top(x, z) * 0.5
                && y < HINGE + 0.6
                && layer != SUB
                && around(x, z) < 1.1
                && !q.vox.containsKey(key(bx, by - 1, bz))) return skin.belly.pick(u);
        if (layer == SUB) return null;
        if (around(x, z) > 0.9) return skin.belly.pick(0.1);
        for (double[] m : marks) {
            double d = Math.hypot(x - m[0], z - m[1]);
            if (d < m[2] && (m[3] == 0 || d > m[2] - 1.15))
                return skin.spots.isEmpty()
                        ? null
                        : skin.spots.pick(
                                noise.u((int) (Math.abs(m[0]) * 10), 5, (int) (m[1] * 10)));
        }
        return null;
    }
}
