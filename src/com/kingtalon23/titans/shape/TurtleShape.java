package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.List;
import java.util.Random;

public final class TurtleShape extends TitanShape {
    static final double WATER = 13, HIP = 6.4;
    private final double half, wide0, fat, fore;
    private final double[][] hills;
    private final double lagoon, beach;
    private final double headL, headW, headH, plate;
    private final V head0;
    final V wreck;
    private final double eyeY, eyeZ;
    private final boolean ship;
    private final double woods, tone, legTone;

    public TurtleShape(TitanSkin skin, long seed, double scale, String cls) {
        super(
                TitanSpecies.TURTLE,
                skin,
                seed,
                scale,
                cls == null ? TitanHealthConfig.classFor(48 * scale) : cls);
        final double s = scale;
        long m = (seed + 83) * 0x9E3779B97F4A7C15L;
        m = (m ^ (m >>> 30)) * 0xBF58476D1CE4E5B9L;
        m = (m ^ (m >>> 27)) * 0x94D049BB133111EBL;
        Random r = new Random(m ^ (m >>> 31));
        half = lerp(r, 34, 44);
        wide0 = half * lerp(r, 0.74, 0.93);
        fat = lerp(r, 1.9, 2.7);
        fore = lerp(r, 2, 8);
        lagoon = lerp(r, 0.2, 0.6);
        beach = lerp(r, 0.11, 0.3);
        plate = lerp(r, 8.5, 13.5);
        int side = r.nextBoolean() ? 1 : -1;
        double at = side * half * lerp(r, 0.44, 0.52);
        wreck = new V(lerp(r, -0.12, 0.12) * wide0, WATER + 2.4, at);
        int n = r.nextInt(4);
        double tall = lerp(r, 0.6, 1.35);
        hills = new double[n][];
        for (int i = 0; i < n; i++) {
            double a = lerp(r, 0, 2 * Math.PI),
                    d = i == 0 ? lerp(r, 0, 0.14) : lerp(r, 0.26, 0.42),
                    z =
                            -side * half * (i == 0 ? lerp(r, 0.14, 0.3) : 0.16)
                                    + Math.cos(a) * d * half;
            hills[i] =
                    new double[] {
                        Math.sin(a) * d * wide0,
                        side * z > 0.12 * half ? side * 0.12 * half : z,
                        (i == 0 ? lerp(r, 11, 19) : lerp(r, 6.5, 12)),
                        tall * (i == 0 ? lerp(r, 8.5, 13) : lerp(r, 4, 7))
                    };
        }
        headL = lerp(r, 7.6, 10.2);
        headW = lerp(r, 5.2, 7);
        headH = lerp(r, 4.6, 6);
        double reach = lerp(r, 0.85, 1.15), neck = lerp(r, 0.85, 1.15);
        ship = r.nextDouble() < 0.45;
        woods = lerp(r, -0.18, 0.22);
        tone = lerp(r, -0.3, 0.3);
        legTone = lerp(r, -0.35, 0.35);

        Part shell = part("shell", null, new V(0, HIP, 0), null, 0, 0, 0, 0.25, true);
        shell.prims.add(
                Prim.form(
                        new V(0, (WATER + 8) / 2 * s, 0),
                        new V((wide0 + 3) * s, (WATER + 24) / 2 * s, (half + 3) * s),
                        this::body));

        V a1 = new V(0, HIP - 1.4, half - 2.5),
                ahead = new V(0, 0, 1),
                a2 = a1.add(ahead.mul(10.5 * neck)),
                a3 = a2.add(ahead.mul(8.5 * neck));
        Part n1 = part("neck_1", shell, a1, ahead, 3.5, 1.5, 5.6, 0.3, false);
        n1.cap(p(a1.add(ahead.mul(2.4))), p(a2), 4.7, 4.5);
        Part n2 = part("neck_2", n1, a2, ahead, 3.3, 1.4, 5.4, 0.3, false);
        n2.cap(p(a2.add(ahead.mul(2.2))), p(a3), 4.5, 4.2);
        Part hd = part("head", n2, a3, ahead, 3.1, 1.3, 5.2, 0.22, false);
        head0 = a3.add(ahead.mul(1.6));
        double hy = head0.y(), hz = head0.z();
        hd.ell(p(0, hy + 0.5, hz + headL * 0.62), headW, headH, headL * 0.86);
        hd.ell(p(0, hy + 1.0, hz + headL * 1.15), headW * 0.74, headH * 0.72, headL * 0.62);
        hd.cap(
                p(0, hy + 0.9, hz + headL * 1.35),
                p(0, hy - 1.1, hz + headL * 1.82),
                headW * 0.5,
                headW * 0.22);
        eyeY = hy + headH * 0.34;
        eyeZ = hz + headL * 1.0;
        for (int d = -1; d <= 1; d += 2)
            hd.ell(p(d * headW * 0.74, eyeY + 1.0, eyeZ), 1.7, 1.9, 2.6);
        final double cut = hy - 0.9;
        hd.only = (x, y, z) -> z < (hz + headL * 0.62) * s || y > cut * s;
        Part jaw =
                part(
                        "jaw",
                        hd,
                        new V(0, hy - 1.9, hz + headL * 0.42),
                        ahead,
                        1.9,
                        0.8,
                        2.4,
                        0.15,
                        false);
        jaw.rootLen = 0.8;
        jaw.rootR = 0.3;
        jaw.seat = 0.4;
        jaw.cap(
                p(0, hy - 2.5, hz + headL * 0.75),
                p(0, hy - 2.3, hz + headL * 1.4),
                headW * 0.5,
                headW * 0.3);
        jaw.only = (x, y, z) -> y < (cut - 0.25) * s;

        for (int d = -1; d <= 1; d += 2) {
            String n0 = d > 0 ? "l" : "r";
            V hip = new V(d * rim(half * 0.5) * 0.8, HIP, half * 0.5),
                    out = new V(d * 0.86, -0.06, 0.5).norm(),
                    elbow = hip.add(out.mul(18.5 * reach)),
                    back = new V(d * 0.84, -0.1, -0.53).norm(),
                    tip = elbow.add(back.mul(29 * reach));
            flipper("front_" + n0, shell, hip, out, elbow, back, tip, 4.4, 7.4, 2.4, d);
            V hip2 = new V(d * rim(-half * 0.66) * 0.74, HIP, -half * 0.66),
                    out2 = new V(d * 0.74, -0.06, -0.67).norm(),
                    knee = hip2.add(out2.mul(12.5)),
                    back2 = new V(d * 0.62, -0.1, -0.78).norm(),
                    end = knee.add(back2.mul(14.5 * reach));
            flipper("rear_" + n0, shell, hip2, out2, knee, back2, end, 3.8, 6.2, 2.1, d);
        }
        V t = new V(0, HIP - 0.6, -half + 4), rear = new V(0, -0.12, -1).norm();
        Part tail = part("tail", shell, t, rear, 2.6, 1.3, 4.0, 0.2, false);
        tail.cap(p(t.add(rear.mul(2))), p(t.add(rear.mul(15))), 3.2, 0.9);

        proportions =
                String.format(
                        "shell %.0f long and %.0f wide, %d hill(s) up to %.0f over the water,"
                            + " %.0f%% sand, %s, trees %.2f, front flippers %.2f, neck %.2f, head"
                            + " %.0f long",
                        2 * half * scale,
                        2 * wide0 * scale,
                        n,
                        (n == 0 ? 3 : hills[0][3] + 3) * scale,
                        100 * beach,
                        ship
                                ? String.format(
                                        "the ship %.0f blocks %s the middle",
                                        Math.abs(at) * scale, side > 0 ? "ahead of" : "behind")
                                : "no ship",
                        woods,
                        reach,
                        neck,
                        headL * 2 * scale);
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "back"
                            : q.name.startsWith("front_")
                                    ? "arms"
                                    : q.name.startsWith("rear_") ? "legs" : "head";
        grow(shell, (int) Math.floor((WATER - 2) * s), (int) Math.ceil(5 * s));
    }

    private void flipper(
            String n,
            Part shell,
            V hip,
            V out,
            V mid,
            V way,
            V tip,
            double thick,
            double broad,
            double thin,
            int d) {
        Part up = part(n + "_upper", shell, hip, out, thick * 0.72, 1.5, thick + 1.3, 0.25, false);
        up.cap(p(hip.add(out.mul(2.2))), p(mid), thick, thick * 0.8);
        Part lo = part(n + "_lower", up, mid, way, thick * 0.6, 1.3, thick + 0.5, 0.2, false);
        lo.rootLen = 1.6;
        lo.rootR = 0.6;
        double s = scale, l = tip.sub(mid).len();
        V across = new V(way.z(), 0, -way.x()).norm(), c = mid.add(tip).mul(0.5);
        lo.prims.add(
                Prim.form(
                        c.mul(s),
                        new V(
                                (Math.abs(way.x()) * l / 2 + broad + 1) * s,
                                (Math.abs(way.y()) * l / 2 + thin + 1) * s,
                                (Math.abs(way.z()) * l / 2 + broad + 1) * s),
                        (x, y, z) -> {
                            V v = new V(x / s, y / s, z / s).sub(mid);
                            double u = v.dot(way) / l,
                                    w = v.dot(across),
                                    h = v.sub(way.mul(u * l)).sub(across.mul(w)).len();
                            if (u < -0.05 || u > 1.02) return 3 * s;
                            double
                                    b =
                                            broad
                                                    * (0.62
                                                            + 0.5
                                                                    * Math.sin(
                                                                            Math.PI
                                                                                    * Math.min(
                                                                                            1,
                                                                                            u * 1.35
                                                                                                    + 0.1)))
                                                    * Math.sqrt(
                                                            Math.max(
                                                                    0.03,
                                                                    1
                                                                            - Math.pow(
                                                                                    Math.max(0, u),
                                                                                    3.2)))
                                                    * 0.86,
                                    off = w - (-0.18 * broad * u * u) * Math.signum(d);
                            double t = Math.max(0.72 / s, thin * (1 - 0.62 * Math.max(0, u))),
                                    e = Math.abs(off) / b;
                            return e >= 1
                                    ? (Math.hypot((e - 1) * b, h) + 0.6) * s
                                    : (h - t * Math.sqrt(1 - e * e * 0.92)) * s;
                        }));
        blades.put(n, new V[] {hip, mid, tip});
    }

    private final java.util.Map<String, V[]> blades = new java.util.HashMap<>();

    public V[] bent(String n) {
        V[] b = blades.get(n), o = new V[3];
        for (int i = 0; i < 3; i++)
            o[i] = new V(b[i].x() * scale, b[i].y() * scale + yShift, b[i].z() * scale);
        return o;
    }

    public double line() {
        return WATER * scale;
    }

    @Override
    public double keel() {
        return yShift;
    }

    public double halfLong() {
        return half * scale;
    }

    public double halfWide() {
        return wide0 * scale;
    }

    private double rim(double z) {
        return wide0
                * Math.pow(
                        Math.max(
                                0,
                                1
                                        - Math.pow(
                                                Math.abs(z - fore)
                                                        / (z > fore ? half - fore : half + fore),
                                                fat)),
                        1 / fat)
                * (z < fore ? 1 - 0.1 * (fore - z) / (half + fore) : 1);
    }

    private double around(double x, double z) {
        double zz = z - fore,
                l = zz > 0 ? half - fore : half + fore,
                w = wide0 * (zz < 0 ? 1 + 0.1 * zz / l : 1);
        return Math.pow(Math.pow(Math.abs(x) / w, fat) + Math.pow(Math.abs(zz) / l, fat), 1 / fat);
    }

    private double inland(double x, double z) {
        double o = around(x, z),
                a = Math.atan2(x / wide0, z / half),
                c =
                        0.85
                                + lagoon
                                        * noise.fbm(
                                                Math.sin(a) * 1.5 + 20,
                                                5.5,
                                                Math.cos(a) * 1.5 + 20,
                                                3);
        return Math.min(0.955, c) - o;
    }

    private double top(double x, double z) {
        double in = inland(x, z), y;
        if (in < 0) y = WATER - 0.35 + 9.5 * in;
        else {
            double up = Math.min(1, in / beach);
            y = WATER - 0.35 + 2.9 * up * (0.55 + 0.45 * up);
            double land = KinematicRig.ease((in - beach * 0.75) / 0.22);
            double h = 0;
            for (double[] m : hills) {
                double d =
                        Math.hypot(x - m[0], (z - m[1]) * 0.92)
                                / (m[2]
                                        * (1
                                                + 0.28
                                                        * noise.fbm(
                                                                x * 0.07 + 8 * m[2],
                                                                2.5,
                                                                z * 0.07,
                                                                2)));
                h = Math.max(h, m[3] * (d < 1 ? Math.pow(1 - d * d, 1.35) : 0) + 0.001);
            }
            y += land * (0.9 + h + (0.7 + 0.1 * h) * noise.fbm(x * 0.11 + 3, 7.7, z * 0.11, 3));
        }
        double k = 1.2 / Math.max(0.6, scale),
                bx = Math.abs(x - wreck.x()) / (17 * k * 0.95),
                bz = Math.abs(z - wreck.z()) / (7.6 * k * 0.95),
                b = Math.hypot(bx, bz);
        if (ship && in > 0 && b < 1.7)
            y =
                    KinematicRig.lerp(
                            y,
                            Math.min(Math.max(y, WATER + 1.2), wreck.y()),
                            1 - KinematicRig.ease((b - 1) / 0.7));
        return y;
    }

    private double body(double bx, double by, double bz) {
        double s = scale, x = bx / s, y = by / s, z = bz / s, o = around(x, z);
        double low = y < WATER - 3 ? 9.6 * Math.pow(Math.min(1.1, o), 3.4) : 0,
                out = (o - 1) * Math.max(14, Math.hypot(x, z) * 0.9);
        double rim = out + 0.35 * noise.fbm(x * 0.2, y * 0.2 + 9, z * 0.2, 2);
        return Math.max(rim, Math.max(0.85 * (y - top(x, z)), 0.9 * (low - y))) * s;
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("belly", 0, -1, 0),
                new UndergroundChamber.Way("under the rim on the left", 1, -0.5, 0),
                new UndergroundChamber.Way("under the rim on the right", -1, -0.5, 0));
    }

    @Override
    String ledges() {
        return "up the beach, all round";
    }

    @Override
    public double afloat() {
        return line() + keel();
    }

    @Override
    public boolean land(Part q) {
        return q.parent == null;
    }

    private int far;

    @Override
    public int reach() {
        if (far == 0)
            for (Part q : parts)
                if (q.parent != null)
                    for (long k : q.vox.keySet())
                        far = Math.max(far, (int) Math.hypot(kx(k), kz(k)) + 8);
        return Math.max(far, (int) (half * 1.1 * scale) + 8);
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q.parent == null && (y - yShift) / scale > WATER - 2.2;
    }

    @Override
    public boolean signs() {
        return ship;
    }

    @Override
    public int[] landmark() {
        int x = (int) Math.floor(wreck.x() * scale), z = (int) Math.floor(wreck.z() * scale);
        Part q = parts.get(0);
        for (int y = height + 2; y > 0; y--)
            if (q.vox.containsKey(key(x, y, z)) && q.vox.get(key(x, y, z)) != COVER)
                return new int[] {x, y, z};
        return null;
    }

    private int zone(int bx, int bz) {
        double in = inland((bx + 0.5) / scale, (bz + 0.5) / scale);
        return in < 0.012
                ? 0
                : in < beach * (0.8 + 0.9 * noise.fbm(bx * 0.045, 1.5, bz * 0.045, 2)) ? 1 : 2;
    }

    @Override
    public double[] leans(int[] at) {
        double x = at[0] + 0.5,
                z = at[2] + 0.5,
                u = noise.u(at[0], 7, at[2]) * 6.2832,
                k = inland(x / scale, z / scale) < beach * 1.6 ? 1 : 0;
        double ox = x / (wide0 * wide0),
                oz = z / (half * half),
                o = Math.max(1e-6, Math.hypot(ox, oz));
        return new double[] {k * ox / o + 0.35 * Math.sin(u), k * oz / o + 0.35 * Math.cos(u)};
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        if (q.parent != null) return false;
        double k = 1 / scale,
                dx = Math.abs(x - wreck.x() * scale),
                dz = Math.abs(z - wreck.z() * scale);
        if (ship && dx < 24 && dz < 10 && scale >= 1) return false;
        int what = zone(x, z);
        if (what == 0) return false;
        double wood = noise.fbm(x * 0.05 * k * 1.5 + 60, 9.5, z * 0.05 * k * 1.5, 2),
                u = noise.u(x, 3, z);
        return what == 2
                ? wood > woods || u < 0.07
                : inland((x + 0.5) * k, (z + 0.5) * k) > beach * 0.45
                        && u < (wood > 0.1 ? 0.25 : 0.05);
    }

    @Override
    String grows(Part q, int x, int y, int z, String plant) {
        if (q.parent != null) return null;
        double u = noise.u(x + 77, y, z);
        return switch (zone(x, z)) {
            case 0 ->
                    skin.reef.isEmpty() || (y - yShift + 1) / scale > WATER - 1.1
                            ? null
                            : skin.reef.pick(u);
            case 1 -> skin.drift.isEmpty() || u > 0.1 ? null : skin.drift.pick(u * 10);
            default -> plant;
        };
    }

    private double[] plates(double x, double z, double size, int salt) {
        int ix = (int) Math.floor(x / size), iz = (int) Math.floor(z / size);
        double a = 1e9, b = 1e9;
        int id = 0;
        for (int i = -1; i <= 1; i++)
            for (int j = -1; j <= 1; j++) {
                double
                        px =
                                (ix
                                                + i
                                                + 0.5
                                                + 0.55 * (noise.u(ix + i, salt, iz + j) - 0.5)
                                                + (Math.floorMod(iz + j, 2) == 0 ? 0.25 : -0.25))
                                        * size,
                        pz =
                                (iz + j + 0.5 + 0.55 * (noise.u(ix + i, salt + 1, iz + j) - 0.5))
                                        * size,
                        d = Math.hypot(x - px, z - pz);
                if (d < a) {
                    b = a;
                    a = d;
                    id = (ix + i) * 31 + iz + j;
                } else if (d < b) b = d;
            }
        return new double[] {id, (b - a) / size};
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (layer == CORE) return null;
        if (q.parent == null) {
            double t = top(x, z), under = t - y;
            if (under < 3.2 && y > WATER - 4.6 && around(x, z) < 0.965) {
                int what = zone(bx, bz);
                if (layer == TOP) return what < 2 ? skin.beach.pick(u) : null;
                if (what < 2) return under < 2.2 ? skin.beach.pick(u) : null;
                return layer == SIDE ? steep(q, bx, by, bz) ? null : skin.sub.pick(u) : null;
            }
            if (layer == NECK) return null;
            double o = around(x, z);
            if (o > 0.8 && y > 7.4) {
                double a = Math.atan2(x / wide0, z / half) / (2 * Math.PI) * 26,
                        in = Math.abs(a - Math.floor(a) - 0.5);
                return in > 0.44
                        ? skin.scute.pick(0.95)
                        : reefy(bx, by, bz)
                                ? skin.accent.pick(u)
                                : skin.scute.pick(
                                        shade(noise.u((int) Math.floor(a), 6, 2) * 0.8, tone));
            }
            if (layer == SUB) return null;
            double[] p = plates(x, z, plate, 4);
            return p[1] < 0.09
                    ? skin.scute.pick(0.95)
                    : o > 0.62 && reefy(bx, by, bz) ? skin.accent.pick(u) : skin.belly.pick(u);
        }
        if (layer == SUB) return null;
        if (q.name.equals("head") || q.name.equals("jaw")) {
            double ex = Math.abs(x) - headW * 0.86,
                    ey = y - eyeY,
                    ez = z - eyeZ,
                    e = Math.sqrt(ex * ex * 0.4 + ey * ey + ez * ez);
            if (q.name.equals("head") && Math.abs(x) > headW * 0.45 && e < 1.75)
                return e < 1.0
                        ? skin.eye.pick(0)
                        : skin.iris.isEmpty() ? skin.belly.pick(0) : skin.iris.pick(0);
            if (z > head0.z() + headL * 1.42
                    || q.name.equals("jaw") && z > head0.z() + headL * 1.05)
                return skin.beak.pick(u);
        }
        boolean blade = q.name.endsWith("_lower");
        double under = blade || q.name.endsWith("_upper") ? HIP - 1.2 : HIP - 2;
        if (y < under - (blade ? 1.6 : 0) && !q.vox.containsKey(key(bx, by - 1, bz)))
            return skin.belly.pick(u);
        double[] p = plates(x + 0.4 * y, z + 0.3 * y, q.name.startsWith("head") ? 3.1 : 3.7, 9);
        return p[1] < 0.15
                ? skin.band.pick(u)
                : skin.leg.pick(shade(noise.u((int) p[0], 12, 1), legTone));
    }

    private static double shade(double u, double by) {
        return KinematicRig.clamp(u + by, 0, 0.999);
    }

    private boolean reefy(int x, int y, int z) {
        double f = 0.16 / Math.max(1, scale * 0.7);
        return !skin.accent.isEmpty() && noise.fbm(x * f + 50, y * f, z * f - 9, 2) > 0.34;
    }

    private static boolean steep(Part q, int x, int y, int z) {
        return q.vox.containsKey(key(x, y + 1, z)) || q.vox.containsKey(key(x, y + 2, z));
    }
}
