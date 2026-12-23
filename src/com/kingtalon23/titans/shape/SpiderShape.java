package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class SpiderShape extends TitanShape {
    public static final int PAIRS = 4;
    static final double BODY = 7.0;
    private static final double[] WAY = {32, 68, 109, 146};

    private record Spike(Part on, double x, double z, double from, double to, double wide) {}

    private final java.util.ArrayList<Spike> spikes = new java.util.ArrayList<>();
    private final Map<String, V[]> bent = new HashMap<>();
    private final Set<Long> eyes = new HashSet<>();
    private final boolean glows;
    private final double rearW, rearH, rearL, rearY, rearZ;

    public SpiderShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.SPIDER, skin, seed, scale, cls);
    }

    public static SpiderShape ambertick(TitanSkin skin, long seed, double scale, String cls) {
        return new SpiderShape(TitanSpecies.of("ambertick"), skin, seed, scale, cls);
    }

    public static SpiderShape hivemother(TitanSkin skin, long seed, double scale, String cls) {
        return new SpiderShape(TitanSpecies.of("hivemother"), skin, seed, scale, cls);
    }

    public static SpiderShape deeproot(TitanSkin skin, long seed, double scale, String cls) {
        return new SpiderShape(TitanSpecies.of("deeproot"), skin, seed, scale, cls);
    }

    private SpiderShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale,
                cls == null
                        ? TitanHealthConfig.classFor(
                                (kind.id().equals("ambertick") ? 24 : 48) * scale)
                        : cls);
        String vein = skin.accent.isEmpty() ? "" : skin.accent.pick(0);
        glows = vein.contains("Lava") || vein.contains("Crystal");
        final double s = scale, thin = 0.82 / s;
        Random r = new Random(seed * 0x5DEECE66DL + 59);
        double broad = lerp(r, 4.9, 5.7),
                flat = lerp(r, 3.6, 4.1),
                longer = lerp(r, 6.6, 7.4),
                legs = lerp(r, 0.95, 1.07),
                thick = lerp(r, 0.92, 1.12);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4202);
        double belly = lerp(rv, 0.86, 1.18), spikeK = lerp(rv, 0.7, 1.45);
        int bigMore = rv.nextInt(4) - 1, frontN = 1 + rv.nextInt(4);
        legs *= lerp(rv, 0.93, 1.08);
        rearW = lerp(r, 7.6, 8.8) * belly;
        rearH = lerp(r, 5.7, 6.5) * belly;
        rearL = lerp(r, 9.2, 10.6) * belly;
        rearY = BODY + lerp(r, 1.5, 2.2);
        double waist = -longer - 1.4;
        rearZ = waist - 2.6 - rearL * 0.94;

        Part rear = part("body", null, new V(0, BODY + 1, waist - 6), null, 0, 0, 0, 0.8, true);
        rear.ell(p(0, rearY, rearZ), rearW, rearH, rearL);
        rear.ell(p(0, rearY - 0.9, rearZ + rearL * 0.28), rearW * 0.88, rearH * 0.86, rearL * 0.66);
        rear.ell(p(0, rearY - 0.3, rearZ - rearL * 0.3), rearW * 0.86, rearH * 0.86, rearL * 0.68);
        if (kind.id().equals("ambertick")) {
            rear.ell(p(0, rearY + 3.2, rearZ), rearW * 1.25, rearH * 1.35, rearL * 1.15);
        } else if (kind.id().equals("hivemother")) {
            rear.ell(p(0, rearY + 4.5, rearZ), rearW * 1.15, rearH * 1.45, rearL * 1.05);
            rear.ell(p(0, rearY + 10.5, rearZ), rearW * 0.82, rearH * 1.05, rearL * 0.78);
            rear.ell(p(0, rearY + 15.2, rearZ), rearW * 0.48, rearH * 0.65, rearL * 0.46);
        } else if (kind.id().equals("deeproot")) {
            rear.cap(
                    p(0, rearY + 2.0, rearZ),
                    p(0, rearY + 26.0, rearZ),
                    rearW * 0.78,
                    rearW * 0.42);
            for (int i = 0; i < 5; i++) {
                double a = i * 2.0 * Math.PI / 5.0;
                rear.cap(
                        p(
                                Math.sin(a) * rearW * 0.9,
                                rearY + 1.0,
                                rearZ + Math.cos(a) * rearL * 0.75),
                        p(
                                Math.sin(a) * rearW * 0.4,
                                rearY + 18.0,
                                rearZ + Math.cos(a) * rearL * 0.35),
                        2.2,
                        1.1);
                rear.cap(
                        p(
                                Math.sin(a) * rearW * 0.35,
                                rearY + 23.0,
                                rearZ + Math.cos(a) * rearL * 0.35),
                        p(
                                Math.sin(a) * rearW * 1.35,
                                rearY + 28.5,
                                rearZ + Math.cos(a) * rearL * 1.1),
                        2.1,
                        0.9);
            }
            rear.ell(p(0, rearY + 26.5, rearZ), rearW * 1.15, 3.8, rearL * 0.95);
        }
        for (int d = -1; d <= 1; d += 2)
            rear.cap(
                    p(d * 0.9, rearY - rearH * 0.5, rearZ - rearL * 0.8),
                    p(d * 1.0, rearY - rearH * 0.66, rearZ - rearL * 0.92),
                    1.1,
                    Math.max(0.8, thin));

        Part front =
                part(
                        "front",
                        rear,
                        new V(0, BODY + 0.2, waist),
                        new V(0, 0, 1),
                        1.9,
                        2.3,
                        3.8,
                        0.3,
                        false);
        front.rootLen = 3;
        front.rootR = 0.5;
        front.seat = 0.4;
        front.ell(p(0, BODY, 0), broad, flat, longer);
        front.ell(p(0, BODY + 1.9, longer * 0.64), broad * 0.8, flat * 1.02, longer * 0.52);
        front.ell(p(0, BODY + 0.9, -longer * 0.3), broad * 0.8, flat * 0.9, longer * 0.5);
        for (int d = -1; d <= 1; d += 2) {
            front.cap(
                    p(d * 2.6, BODY + 0.7, longer * 0.8),
                    p(d * 5.4, BODY + 0.8, longer + 3.2),
                    1.35,
                    Math.max(1.0, thin * 1.1));
            front.cap(
                    p(d * 5.4, BODY + 0.8, longer + 3.2),
                    p(d * 4.6, BODY - 3.8, longer + 5.4),
                    Math.max(1.05, thin * 1.1),
                    Math.max(0.75, thin));
        }

        for (int d = -1; d <= 1; d += 2) {
            V at = new V(d * Math.max(2.5, 1.62 / s), BODY - 2.3, longer * 1.0),
                    ax = new V(0, -0.74, 0.67).norm();
            Part q = part("fang_" + (d > 0 ? "l" : "r"), front, at, ax, 1.5, 0.9, 2.2, 0.12, false);
            q.rootLen = 0.6;
            q.rootR = 0.3;
            q.seat = 0.4;
            V knob = at.add(ax.mul(2.6)), end = knob.add(new V(-d * 0.4, -3.3, -0.9));
            q.ell(p(knob), 2.0, 2.3, 2.1);
            q.cap(p(knob), p(end), 1.3, Math.max(0.6, thin));
            final int to = d;
            q.only = (x, y, z) -> x * to > 0;
        }

        for (int i = 0; i < PAIRS; i++)
            for (int d = -1; d <= 1; d += 2) {
                String n = leg(i, d);
                double a = Math.toRadians(WAY[i] + lerp(r, -3, 3)),
                        l =
                                legs
                                        * (i == 0 ? 1.12 : i == 1 ? 1.0 : i == 2 ? 0.92 : 1.12)
                                        * lerp(r, 0.98, 1.02),
                        up = Math.toRadians(46 + (i == 3 ? 3 : 0)),
                        down = Math.toRadians(41);
                V out = new V(d * Math.sin(a), 0, Math.cos(a)),
                        hip =
                                new V(
                                        d * (broad - 0.8) * Math.max(0.86, Math.sin(a)),
                                        BODY - 0.6,
                                        (longer - 1.4) * 0.74 * Math.cos(a) - 0.9);
                V ua = out.mul(Math.cos(up)).add(new V(0, Math.sin(up), 0)),
                        knee = hip.add(ua.mul(13.8 * l));
                V la = out.mul(Math.cos(down)).add(new V(0, -Math.sin(down), 0)),
                        ankle = knee.add(la.mul(12.8 * l));
                V tip = new V(ankle.x() + out.x() * 6.4, 0, ankle.z() + out.z() * 6.4),
                        fa = tip.sub(ankle).norm();
                bent.put(n, new V[] {hip, knee, ankle, tip});
                Part th = part(n + "_upper", front, hip, ua, 1.6, 1.0, 2.5, 0.25, false);
                th.rootLen = 0.8;
                th.rootR = 0.35;
                th.seat = 0.5;
                V mid = hip.add(ua.mul(5.4 * l));
                th.cap(p(hip.add(ua.mul(1.8))), p(mid), 1.6 * thick, 2.15 * thick);
                th.cap(p(mid), p(knee.sub(ua.mul(0.3))), 2.15 * thick, 1.45 * thick);
                Part sh = part(n + "_lower", th, knee, la, 1.35, 0.9, 2.1, 0.2, false);
                sh.rootLen = 0.6;
                sh.rootR = 0.2;
                sh.seat = 0.35;
                sh.cap(p(knee.add(la.mul(1.2))), p(knee.add(la.mul(5))), 1.45 * thick, 1.6 * thick);
                sh.cap(p(knee.add(la.mul(5))), p(ankle), 1.6 * thick, Math.max(1.05, thin));
                Part ft = part(n + "_foot", sh, ankle, fa, 1.1, 0.8, 1.7, 0.1, false);
                ft.rootLen = 0.4;
                ft.rootR = 0.1;
                ft.seat = 0.2;
                ft.sole = true;
                ft.cap(
                        p(ankle.add(fa.mul(0.9))),
                        p(tip),
                        Math.max(1.15, thin),
                        Math.max(0.62, thin));
                double tall = lerp(r, 2.6, 4.6);
                spike(
                        th,
                        knee.x() - out.x() * 0.8,
                        knee.z() - out.z() * 0.8,
                        knee.y(),
                        knee.y() + tall,
                        0.8);
            }

        int big = Math.max(2, 3 + r.nextInt(2) + bigMore), small = 5 + r.nextInt(4);
        for (int i = 0; i < big; i++) {
            double u = (i + 0.5) / big;
            back(
                    rear,
                    lerp(r, -1.6, 1.6),
                    rearZ + rearL * (0.62 - 1.2 * u),
                    lerp(r, 8, 12) * spikeK * (1 - 0.35 * Math.abs(2 * u - 1)),
                    lerp(r, 1.9, 2.5));
        }
        for (int i = 0; i < small; i++) {
            double a = i * 2 * Math.PI / small + lerp(r, -0.3, 0.3), o = lerp(r, 0.46, 0.7);
            back(
                    rear,
                    Math.sin(a) * rearW * o,
                    rearZ + Math.cos(a) * rearL * o,
                    lerp(r, 3.8, 7.2),
                    lerp(r, 1.2, 1.7));
        }
        for (int i = 0; i < 3; i++) {
            double x = lerp(r, -3, 3),
                    z = lerp(r, -longer * 0.62, -longer * 0.05),
                    h = lerp(r, 2.2, 4.4);
            if (i < frontN) spike(front, x, z, BODY + flat * 0.5, BODY + flat + h * spikeK, 1.25);
        }
        for (int i = 3; i < frontN; i++) {
            double x = lerp(rv, -3, 3), z = lerp(rv, -longer * 0.62, -longer * 0.05);
            spike(front, x, z, BODY + flat * 0.5, BODY + flat + lerp(rv, 2.2, 4.4) * spikeK, 1.25);
        }
        variety =
                String.format(
                        "abdomen %.2f, spikes %.2f high, %d big ones on its back, %d on its head,"
                                + " legs %.2f",
                        belly, spikeK, big, frontN, legs);
        proportions =
                String.format(
                        "legs %.2f long and %.2f thick, front body %.0f wide and %.0f long, rear"
                                + " body %.0f wide, %.0f high and %.0f long, %d spikes on its back",
                        legs,
                        thick,
                        2 * broad,
                        2 * longer,
                        2 * rearW,
                        2 * rearH,
                        2 * rearL,
                        big + small);
        for (Part q : parts)
            q.holds = q.parent == null ? "back" : q.name.startsWith("leg_") ? "legs" : "head";
        grow(
                rear,
                (int) Math.ceil((rearY + rearH) * s),
                (int) Math.floor((rearY - rearH * 0.7) * s));
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.parent == null && (z + 0.5) / scale < rearZ - 0.15 * rearL;
    }

    public static String leg(int pair, int side) {
        return "leg_" + (side > 0 ? "l" : "r") + (pair + 1);
    }

    private void back(Part rear, double x, double z, double tall, double wide) {
        double in = 1 - sq(x / rearW) - sq((z - rearZ) / rearL),
                top = rearY + rearH * Math.sqrt(Math.max(0.1, in));
        spike(rear, x, z, top - 1.8, top + tall, wide);
    }

    private static double sq(double v) {
        return v * v;
    }

    private void spike(Part on, double x, double z, double from, double to, double wide) {
        double s = scale, cx = (Math.floor(x * s) + 0.5) / s, cz = (Math.floor(z * s) + 0.5) / s;
        spikes.add(new Spike(on, cx, cz, from, to, wide));
        on.prims.add(
                Prim.form(
                        new V(cx * s, (from + to) / 2 * s, cz * s),
                        new V((wide + 0.5) * s + 1, (to - from) / 2 * s + 1, (wide + 0.5) * s + 1),
                        (bx, by, bz) -> {
                            double u = KinematicRig.clamp((by / s - from) / (to - from), 0, 1.2),
                                    rad =
                                            Math.max(
                                                    0.62,
                                                    wide * s * Math.pow(Math.max(0, 1 - u), 0.8));
                            return by > to * s || by < from * s
                                    ? 1
                                    : Math.hypot(bx - cx * s, bz - cz * s) - rad;
                        }));
    }

    public V[] bent(String leg) {
        V[] b = bent.get(leg), o = new V[4];
        for (int i = 0; i < 4; i++)
            o[i] = new V(b[i].x() * scale, b[i].y() * scale + yShift, b[i].z() * scale);
        return o;
    }

    public V middle() {
        return new V(0, BODY * scale + yShift, 0);
    }

    public V rear() {
        return new V(0, rearY * scale + yShift, rearZ * scale);
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("belly", 0, -1, 0),
                new UndergroundChamber.Way("left side", 1, 0, 0),
                new UndergroundChamber.Way("right side", -1, 0, 0));
    }

    @Override
    public int reach() {
        return (int) (30 * scale) + 6;
    }

    @Override
    void planned() {
        double s = scale;
        for (Part q : parts)
            if (q.parent != null)
                for (long k : q.vox.keySet()) clear.add(key(kx(k), ky(k) + 1, kz(k)));
        Part f = parts.get(1);
        int[] b = bounds(f);
        int top = b[4];
        while (top > b[1] && (face(f, b, 0, top) == NONE || face(f, b, -1, top) == NONE)) top--;
        int low = top;
        while (low > b[1] && face(f, b, 0, low - 1) != NONE && low > top - 6 * s) low--;
        int wide = s < 1.3 ? 1 : 2,
                off = Math.max(1, (int) Math.round(1.3 * s)),
                gap = top - low >= 3 && s > 0.8 ? 2 : 1,
                main = top - Math.max(gap, (int) Math.round(1.7 * s * (s > 0.8 ? 1 : 0.5)));
        for (int d = 0; d < 2; d++) {
            for (int i = 0; i < wide; i++)
                for (int j = 0; j < Math.max(2, wide); j++) eye(f, b, d, off + i, main - j);
            eye(f, b, d, off + wide, main + 1);
            eye(f, b, d, s < 1.3 ? 0 : 1, top);
            if (s > 0.9) eye(f, b, d, off + wide + 1, main - 1);
        }
    }

    private static final int NONE = Integer.MIN_VALUE;

    private void eye(Part f, int[] b, int side, int x, int y) {
        int at = side == 0 ? x : -1 - x, z = face(f, b, at, y);
        if (z != NONE) eyes.add(key(at, y, z));
    }

    private int face(Part f, int[] b, int x, int y) {
        for (Part o : parts)
            if (o.name.startsWith("fang"))
                for (int z = b[5] + 4; z > 0; z--) if (o.vox.containsKey(key(x, y, z))) return NONE;
        for (int z = b[5]; z > 0.5 * scale; z--) if (f.vox.containsKey(key(x, y, z))) return z;
        return NONE;
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (q.name.equals("front") && eyes.contains(key(bx, by, bz))) return skin.eye.pick(0);
        if (layer == NECK) return q.name.startsWith("leg_") ? skin.leg.pick(u) : null;
        for (Spike k : spikes)
            if (k.on == q && y > k.from && Math.hypot(x - k.x, z - k.z) < k.wide + 1 / s) {
                if (skin.tip.isEmpty()) return skin.core.pick(u);
                int sides = 0;
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    if (q.vox.containsKey(key(bx + d[0], by, bz + d[1]))) sides++;
                boolean over = q.vox.containsKey(key(bx, by + 1, bz)),
                        over2 = q.vox.containsKey(key(bx, by + 2, bz));
                if (sides == 0 && !over2) return skin.tip.names.get(0);
                if (!over && sides <= 1)
                    return skin.tip.names.get(skin.tip.names.size() > 1 ? 1 : 0);
                return skin.core.pick(u);
            }
        if (layer == CORE) return null;
        if (q.name.startsWith("fang_"))
            return y < BODY - 4.9 ? skin.beak.pick(0) : skin.leg.pick(u);
        if (q.name.startsWith("leg_")) {
            V[] b = bent.get(q.name.substring(0, q.name.indexOf('_', 4)));
            int i = q.name.endsWith("_upper") ? 0 : q.name.endsWith("_lower") ? 1 : 2;
            V a = b[i], e = b[i + 1], d = e.sub(a);
            double t = new V(x, y, z).sub(a).dot(d) / d.dot(d), l = d.len();
            if (i == 2) return t > 0.8 ? skin.beak.pick(0) : skin.leg.pick(u);
            return i == 0 && (1 - t) * l < 2 || i == 1 && (1 - t) * l < 2
                    ? skin.band.pick(u)
                    : skin.leg.pick(u);
        }
        if (q.name.equals("front"))
            return y > BODY + 1.8 && Math.abs(x) < 2.6 - 0.16 * Math.abs(z) && z < 4
                    ? null
                    : skin.leg.pick(u);
        double v = (rearZ + rearL * 0.75 - z) / (rearL * 1.6), ax = Math.abs(x);
        if (y > rearY + rearH * 0.1 && v > 0 && v < 0.62) {
            double row = v * 4.2, in = row - Math.floor(row), wide = rearW * (0.62 - 0.34 * v);
            if (Math.abs(ax - wide * (0.35 + 0.65 * in)) < 1.15 && in > 0.12)
                return skin.spots.pick(u);
        }
        if (y < rearY - rearH * 0.55) return skin.leg.pick(u);
        if (glows
                && !plain(q, bx, by, bz)
                && Math.abs(
                                noise.fbm(
                                        bx * 0.16 / s * 0.6 + 70,
                                        by * 0.16 / s * 0.6,
                                        bz * 0.16 / s * 0.6 - 30,
                                        2))
                        < 0.085) return skin.accent.pick(u);
        return null;
    }
}
