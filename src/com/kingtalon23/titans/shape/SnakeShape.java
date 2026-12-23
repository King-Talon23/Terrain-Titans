package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanHealthConfig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

public final class SnakeShape extends SerpentineShape {
    static final int TAIL = 4;
    static final double HEAD = 21;

    private record Ring(double z, double wide, double high, double ball) {}

    private record Hill(double mid, double wide, double high, double lean) {}

    private final List<Ring> rings = new ArrayList<>();
    private final List<Hill> hills = new ArrayList<>();
    private final double front, muzzle, skull, brow, period, marks;
    static final String[] FAMILIES = {"long", "short", "broken"};
    final int family;
    private int broken = -1;
    private double cleft, cleftLean, split;
    private final List<V> rubble = new ArrayList<>();
    private Part headPart, jawPart, tonguePart;
    public static final double TONGUE = 8.5;

    final boolean centipede;

    public SnakeShape(TitanSkin skin, long seed, double scale, String cls) {
        this(TitanSpecies.SNAKE, skin, seed, scale, cls);
    }

    static SnakeShape centipede(TitanSkin skin, long seed, double scale, String cls) {
        return new SnakeShape(TitanSpecies.CENTIPEDE, skin, seed, scale, cls);
    }

    public static SnakeShape lavaeel(TitanSkin skin, long seed, double scale, String cls) {
        return new SnakeShape(TitanSpecies.of("lavaeel"), skin, seed, scale, cls);
    }

    private SnakeShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(
                kind,
                skin,
                seed,
                scale,
                cls == null
                        ? TitanHealthConfig.classFor(
                                (kind == TitanSpecies.CENTIPEDE || kind.id().equals("lavaeel")
                                                ? 36
                                                : 48)
                                        * scale)
                        : cls);
        this.centipede = kind == TitanSpecies.CENTIPEDE;
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 41);
        int n = 7 + r.nextInt(4);
        double girth = lerp(r, 0.94, 1.08),
                rolls = lerp(r, 0.75, 1.3),
                longer = lerp(r, 0.95, 1.08);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 4303);
        double humps = lerp(rv, 0.6, 1.75),
                stout = lerp(rv, 0.88, 1.16),
                browMore = lerp(rv, 0.85, 1.3),
                lean = lerp(rv, 0.4, 1.8);
        girth *= stout;
        Random rf = new Random(seed * 0x2545F4914F6CDD1DL + 977);
        family = rf.nextInt(3);
        if (family == 0) {
            n = 11 + rf.nextInt(3);
            girth *= 0.76;
            humps = 0.6 + 0.35 * (humps - 0.6) / 1.15;
            longer *= 1.06;
        } else if (family == 1) {
            n = 3 + rf.nextInt(2);
            girth *= 1.6;
            humps = 2.6 + 0.6 * (humps - 0.6) / 1.15;
            longer *= 0.9;
            rolls = Math.max(rolls, 1.0);
        }
        muzzle = lerp(r, 0.9, 1.15);
        skull = lerp(r, 0.95, 1.1);
        brow = lerp(r, 0.8, 1.25) * browMore;
        period = lerp(r, 8.5, 11.5);
        marks = lerp(r, 0.85, 1.15);
        double z = 0;
        rings.add(new Ring(z, 5.6, 9.6, 4.5));
        int all = 1 + n + TAIL, twin;
        heart = 2 + r.nextInt(Math.max(1, Math.min(3, n - 3)));
        if (family == 2) {
            do broken = 2 + rf.nextInt(n - 2);
            while (broken == heart);
            cleft = 0.86 + 0.06 * rf.nextDouble();
            split = 0.22 + 0.08 * rf.nextDouble();
            cleftLean = rf.nextDouble() - 0.5;
        }
        twin = n - heart - 1 > 0 ? heart + 2 + r.nextInt(n - heart - 1) : 1;
        for (int i = 0; i < all; i++) {
            boolean neck = i == 0, tail = i > n;
            double out = tail ? (i - n) / (double) TAIL : 0,
                    thin = tail ? 1 - 0.83 * Math.pow(out, 0.85) : 1,
                    along = Math.min(1, 0.72 + 0.1 * i),
                    late = i > n - 2 && !tail ? 0.94 : 1;
            boolean big = i == heart || i == twin;
            double
                    l =
                            (neck
                                            ? 10.5
                                            : tail
                                                    ? 11
                                                    : big ? lerp(r, 18.5, 20) : lerp(r, 11.2, 14.6))
                                    * longer
                                    * (family != 1 ? 1 : tail ? 0.55 : neck ? 0.8 : 1.3),
                    wide = (centipede ? 7.6 : 6.5) * girth * along * thin * late,
                    high =
                            (centipede ? 8.2 : 11.8)
                                    * girth
                                    * Math.min(1, 0.84 + 0.06 * i)
                                    * thin
                                    * late
                                    * (family == 1 && !tail && !neck ? 1.25 : 1);
            double
                    up =
                            neck
                                    ? 0.5
                                    : tail
                                            ? 0.7 * (1 - out)
                                            : centipede
                                                    ? 1.1
                                                    : big
                                                            ? lerp(r, 4.2, 5.4)
                                                            : lerp(r, 1.4, 4.4) * rolls * humps,
                    side =
                            neck
                                    ? 0.3
                                    : tail ? 0.6 * (1 - out) : lerp(r, 1.2, 2.7) + (big ? 0.6 : 0);
            double pw = rings.get(i).wide, ph = rings.get(i).high;
            hills.add(
                    new Hill(
                            z - l * lerp(r, 0.42, 0.58),
                            (pw + wide) / 2 + side,
                            (ph + high) / 2 + up,
                            neck || tail || centipede ? 0 : lerp(r, -1.2, 1.2) * lean));
            z -= l;
            rings.add(
                    new Ring(
                            z,
                            Math.max(1.0, wide),
                            Math.max(2.0, high),
                            Math.max(0.8, Math.min(wide - 0.4, high / 2 - 0.35))));
        }
        variety =
                String.format(
                        "%s, hills %.2f high, girth %.2f, hills lean %.2f, brow %.2f%s",
                        FAMILIES[family],
                        humps,
                        stout,
                        lean,
                        brow,
                        broken < 0 ? "" : ", hill " + broken + " broken");
        double half = (HEAD + z) / 2;
        front = -half;
        names = new String[all];
        for (int i = 0; i < all; i++)
            names[i] = i == 0 ? "neck" : i <= n ? "hill_" + i : "tail_" + (i - n);
        proportions =
                String.format(
                        "%d hills, %.0f long, %.0f to %.0f high, heart in %s",
                        n,
                        (HEAD - z) * s,
                        hills.stream().skip(1).limit(n).mapToDouble(Hill::high).min().orElse(0) * s,
                        hills.stream().mapToDouble(Hill::high).max().orElse(0) * s,
                        names[heart]);

        Part[] seg = new Part[all];
        Hill h = hills.get(heart);
        seg[heart] =
                part(
                        names[heart],
                        null,
                        new V(0, 0.45 * h.high, front + h.mid),
                        null,
                        0,
                        0,
                        0,
                        0.9,
                        true);
        for (int i = heart - 1; i >= 0; i--) seg[i] = link(seg[i + 1], i, i + 1, 1);
        Ring r0 = rings.get(0);
        Part head =
                headPart =
                        part(
                                "head",
                                seg[0],
                                new V(0, r0.high / 2, front),
                                new V(0, 0, 1),
                                r0.ball,
                                1 / s,
                                0,
                                0.55,
                                false);
        head.rootLen = 2;
        head.rootR = 0.1;
        head.seat = -0.3;
        Part jaw =
                jawPart =
                        part(
                                "jaw",
                                head,
                                new V(0, 4.3, front + 4.6),
                                new V(0, 0, 1),
                                2.1,
                                1 / s,
                                0,
                                0.3,
                                false);
        jaw.rootLen = 1.5;
        jaw.rootR = 0.2;
        jaw.seat = 0.2;
        for (int i = heart + 1; i < all; i++) seg[i] = link(seg[i - 1], i, i, -1);
        for (Part q : seg) if (q.parent == seg[heart]) q.deep = 0.62 * q.neckR;
        for (int i = 0; i < all; i++) {
            Part q = seg[i];
            Ring a = rings.get(i), b = rings.get(i + 1);
            double len = a.z - b.z, w = hills.get(i).wide + 2, t = hills.get(i).high;
            q.prims.add(
                    0,
                    Prim.form(
                            new V(0, t / 2 * s, (front + (a.z + b.z) / 2) * s),
                            new V((w + 1) * s, (t / 2 + 2) * s, (len / 2 + 2) * s),
                            this::body));
            final int me = i, root = heart;
            q.only =
                    (x, y, zz) -> {
                        if (me == broken && cleft(x, y, zz)) return false;
                        double f = (front + a.z) * s - zz, e = zz - (front + b.z) * s;
                        if (me <= root && f < 0 && !lip(a, x, y, -f) || me > root && f < 0)
                            return false;
                        return e >= 0
                                || (centipede && me == all - 1)
                                || me >= root && lip(b, x, y, -e);
                    };
            if (i == broken) {
                for (int k = 0; k < 7; k++) {
                    double side = k % 2 == 0 ? 1 : -1,
                            rz = front + hills.get(i).mid + lerp(rf, -7, 7),
                            rad = lerp(rf, 1.1, 2.2);
                    V c =
                            new V(
                                    side * (hills.get(i).wide * lerp(rf, 0.75, 1.0)),
                                    lerp(rf, 1.0, 4.5),
                                    rz);
                    rubble.add(c);
                    q.ell(c, rad, rad * 0.8, rad);
                }
            }
            if (centipede && i <= n + 1) {
                Hill hl = hills.get(i);
                double legScale = i == 0 ? 0.78 : i > n ? 0.72 : 1.0;
                double[] dzs = (i == 0 || i > n) ? new double[] {0.0} : new double[] {-3.0, 3.0};
                for (int d = -1; d <= 1; d += 2) {
                    for (double dz : dzs) {
                        double zPos = front + hl.mid + dz;
                        V hip = new V(d * hl.wide * 0.72, hl.high * 0.45, zPos);
                        V knee = new V(d * (hl.wide + 9.2 * legScale), hl.high * 1.08, zPos);
                        V ankle = new V(d * (hl.wide + 13.8 * legScale), hl.high * 0.52, zPos);
                        V foot = new V(d * (hl.wide + 15.2 * legScale), 0.7, zPos);
                        q.cap(hip, knee, 2.1 * legScale, 1.75 * legScale);
                        q.cap(knee, ankle, 1.75 * legScale, 1.35 * legScale);
                        q.cap(ankle, foot, 1.35 * legScale, 0.95 * legScale);
                    }
                }
            }
            if (centipede && i == all - 1) {
                Hill hl = hills.get(i);
                for (int d = -1; d <= 1; d += 2) {
                    V pb = new V(d * 2.2, 3.2, front + b.z + 1.5);
                    V pm = new V(d * 7.8, 5.4, front + b.z - 6.5);
                    V pt = new V(d * 4.5, 4.2, front + b.z - 12.5);
                    q.cap(pb, pm, 1.8, 1.35);
                    q.cap(pm, pt, 1.35, 0.75);
                }
            }
            q.tallest =
                    i == 0
                            ? 4
                            : i > n
                                    ? (int) Math.round((6 - (i - n)) * Math.sqrt(s))
                                    : (int) Math.round(17 * Math.sqrt(s));
            q.holds = i == 0 ? "head" : i > n ? "legs" : "back";
        }
        head.holds = jaw.holds = "head";
        V mid = new V(0, 6 * s, (front + HEAD / 2) * s),
                size = new V(13 * s, 10 * s, (HEAD / 2 + 3) * s);
        head.prims.add(0, Prim.form(mid, size, this::headForm));
        jaw.prims.add(0, Prim.form(mid, size, this::headForm));
        for (int d = -1; d <= 1; d += 2) {
            V e = eye(d);
            head.ell(e, 1.2, 1.35, 1.5);
            head.cap(
                    new V(e.x() - d * 1.5, e.y() + 2.0 * brow, e.z() + 2.6),
                    new V(e.x() - d * 0.5, e.y() + 2.4 * brow, e.z() - 3.2),
                    0.95,
                    1.5);
            head.ell(new V(d * 1.9 * muzzle, upper(0.9) - 0.5, front + 0.9 * HEAD), 1.1, 0.9, 1.3);
            head.ell(new V(d * 7.2 * skull, 5.4, front + 0.25 * HEAD), 3.2, 3.9, 4.8);
            for (int k = 0; k < 3; k++) {
                double u = 0.90 - 0.15 * k, big = k == 0 ? 1 : 0.62;
                V f = new V(d * 0.6 * width(u), lipline(u) + 0.6, front + u * HEAD);
                head.cap(
                        f, f.add(new V(0, -3.1 * big, -1.2 * big)), 0.85 * Math.max(0.8, big), 0.4);
                fangs.add(new V[] {f, f.add(new V(0, -3.1 * big, -1.2 * big))});
            }
            if (centipede) {
                V mb = new V(d * 5.2, 4.4, front + 0.82 * HEAD);
                V mm = new V(d * 10.2, 4.2, front + 1.24 * HEAD);
                V mt = new V(d * 4.8, 3.6, front + 1.62 * HEAD);
                head.cap(mb, mm, 2.0, 1.5);
                head.cap(mm, mt, 1.5, 0.75);
                V ab = new V(d * 3.8, 8.2, front + 0.78 * HEAD);
                V am = new V(d * 9.5, 12.2, front + 1.18 * HEAD);
                V at = new V(d * 14.5, 10.6, front + 1.55 * HEAD);
                head.cap(ab, am, 1.25, 0.95);
                head.cap(am, at, 0.95, 0.65);
            }
        }
        for (int i = 0; i < 4; i++) {
            double u = lerp(r, 0.1, 0.62),
                    x = lerp(r, -0.55, 0.55) * width(u),
                    b = lerp(r, 1.3, 2.4);
            head.ell(new V(x, upper(u) - 0.35 * b, front + u * HEAD), b, b * 0.75, b * 1.1);
        }
        double ty = TONGUE_Y;
        Part tongue =
                tonguePart =
                        part(
                                "tongue",
                                jaw,
                                new V(0, ty, front + 0.46 * HEAD),
                                new V(0, 0, 1),
                                0.8,
                                1 / s,
                                0,
                                0,
                                false);
        tongue.rootLen = 1;
        tongue.rootR = -0.2;
        tongue.seat = 0;
        tongue.spare = true;
        tongue.prims.add(
                0,
                Prim.form(
                        new V(0, ty * s, (front + 0.66 * HEAD) * s),
                        new V(4 * s, 2 * s, 6 * s),
                        this::fork));
        head.only = (x, y, zz) -> !mouth(x / s, y / s, zz / s) || fang(x / s, y / s, zz / s, 0.1);
        jaw.only = (x, y, zz) -> mouth(x / s, y / s, zz / s) && !fang(x / s, y / s, zz / s, 0.15);
        grow(seg[heart], (int) Math.ceil(h.high * s), 0);
    }

    private final List<V[]> fangs = new ArrayList<>();

    private Part link(Part up, int i, int ring, int way) {
        Ring j = rings.get(ring);
        Part q =
                part(
                        names[i],
                        up,
                        new V(0, j.high / 2, front + j.z),
                        new V(0, 0, way),
                        j.ball,
                        1 / scale,
                        0,
                        i > names.length - 1 - TAIL ? 0.45 : i == 0 ? 0.6 : 0.9,
                        true);
        q.rootLen = 2;
        q.rootR = 0.1;
        q.seat = -0.3;
        return q;
    }

    private boolean lip(Ring j, double x, double y, double over) {
        double yy = y - j.high / 2 * scale;
        return over < 1 && x * x + yy * yy > j.ball * j.ball * scale * scale;
    }

    @Override
    public V[] spine() {
        V[] v = new V[rings.size() + 1];
        double s = scale;
        v[0] = new V(0, rings.get(0).high / 2 * s + yShift, (front + 0.72 * HEAD) * s);
        for (int i = 0; i < rings.size(); i++)
            v[i + 1] = new V(0, rings.get(i).high / 2 * s + yShift, (front + rings.get(i).z) * s);
        return v;
    }

    @Override
    public double back(int i) {
        return (i == 0 ? 8 : rings.get(i - 1).high) * scale;
    }

    @Override
    public List<Jaw> jaws() {
        return List.of(new Jaw("jaw", -90, 34));
    }

    @Override
    public double broad() {
        return 0.8;
    }

    @Override
    public double deep() {
        return 36;
    }

    @Override
    public double longest() {
        return (HEAD - rings.get(rings.size() - 1).z) * scale;
    }

    private double body(double bx, double by, double bz) {
        double s = scale, x = bx / s, y = by / s, z = bz / s - front;
        int i = 0;
        while (i < hills.size() - 1 && z < rings.get(i + 1).z) i++;
        Ring a = rings.get(i), b = rings.get(i + 1);
        Hill h = hills.get(i);
        if (i == broken) z -= Math.signum(z - h.mid) * split * Math.max(0, y - 2);
        double u =
                z > h.mid
                        ? KinematicRig.clamp((z - h.mid) / (a.z - h.mid), 0, 1)
                        : KinematicRig.clamp((h.mid - z) / (h.mid - b.z), 0, 1);
        double c = 0.5 + 0.5 * Math.cos(Math.PI * u),
                along = KinematicRig.clamp((a.z - z) / (a.z - b.z), 0, 1),
                t = z > h.mid ? a.high : b.high,
                w = z > h.mid ? a.wide : b.wide;
        double high = t + (h.high - t) * c,
                wide = w + (h.wide - w) * c,
                past = Math.max(0, rings.get(rings.size() - 1).z - z);
        if (past > 0) {
            double k = Math.sqrt(Math.max(0, 1 - past * past / 2.2));
            high *= k;
            wide *= k;
        }
        x -= h.lean * c * KinematicRig.clamp(y / high, 0, 1);
        double flat = 2.1 + 1.1 * Math.min(1, 2 * c),
                yc = 0.44 * high,
                v = y > yc ? (y - yc) / (high - yc) : (yc - y) / yc,
                side = Math.abs(x) / wide;
        double q =
                y > yc
                        ? Math.pow(Math.pow(side, 2.1) + Math.pow(v, 2.1), 1 / 2.1)
                        : Math.pow(Math.pow(side, flat) + Math.pow(v, flat), 1 / flat);
        return (q - 1) * Math.min(wide, high - yc) * s;
    }

    private boolean cleft(double bx, double by, double bz) {
        if (broken < 0) return false;
        double s = scale, x = bx / s, y = by / s, z = bz / s - front;
        Hill h = hills.get(broken);
        double low = (1 - cleft) * h.high,
                cz = z - h.mid - cleftLean * x,
                jag = 0.7 * noise.fbm(x * 0.5, y * 0.35, 3, 2);
        return y > low && Math.abs(cz) < 2.0 + jag + (split + 0.12) * (y - low);
    }

    private static final double TONGUE_Y = 2.95;

    private double fork(double bx, double by, double bz) {
        double s = scale,
                z = bz / s - front - 0.46 * HEAD,
                y = by / s - TONGUE_Y,
                half = Math.max(0.75, 0.9 / s),
                x = Math.abs(bx / s);
        if (z < 0 || z > 8.6 || Math.abs(y) > Math.max(0.45, 0.5 / s)) return 9 * s;
        double mid = Math.max(0, z - 4.6) * 0.42;
        return (z < 4.6 ? x < half : x < mid + half && x > mid - half * 0.8) ? -s : 9 * s;
    }

    private static double table(double u, double... p) {
        for (int i = 2; i < p.length; i += 2)
            if (u <= p[i]) {
                double k = KinematicRig.clamp((u - p[i - 2]) / (p[i] - p[i - 2]), 0, 1);
                k = k * k * (3 - 2 * k);
                return p[i - 1] + (p[i + 1] - p[i - 1]) * k;
            }
        return p[p.length - 1];
    }

    private double width(double u) {
        return u > 0.66
                ? table(u, 0.66, 5.7 * muzzle, 0.88, 4.2 * muzzle, 1, 3.7 * muzzle)
                : table(u, 0, 5.6, 0.27, 9.6 * skull, 0.46, 8.2 * skull, 0.66, 5.7 * muzzle);
    }

    private double upper(double u) {
        return table(u, 0, 9.5, 0.25, 10.6 * skull, 0.46, 10.1 * skull, 0.7, 7.6, 0.9, 6.5, 1, 6.1);
    }

    private double lower(double u) {
        return table(u, 0, 0.2, 0.6, 0.2, 1, 1.0);
    }

    private double lipline(double u) {
        return table(u, 0.16, 7.2, 0.34, 5.6, 0.6, 4.1, 0.82, 3.4, 1, 3.5);
    }

    private static double snout(double u) {
        double d = KinematicRig.clamp((u - 0.8) / 0.2, 0, 1);
        return Math.sqrt(Math.max(0.02, 1 - 0.93 * d * d));
    }

    private double headForm(double bx, double by, double bz) {
        double s = scale, x = bx / s, y = by / s, u = (bz / s - front) / HEAD;
        double end = Math.max(u - 1, -u) * HEAD;
        u = KinematicRig.clamp(u, 0, 1);
        double r = snout(u),
                yc = lipline(u),
                w = width(u) * r,
                t = yc + (upper(u) - yc) * (0.35 + 0.65 * r),
                b = yc + (lower(u) - yc) * (0.3 + 0.7 * r),
                v = y > yc ? (y - yc) / (t - yc) : (yc - y) / (yc - b),
                side = Math.abs(x) / w,
                p = y > yc ? 2.4 : 3;
        double q = (Math.pow(Math.pow(side, p) + Math.pow(v, p), 1 / p) - 1) * Math.min(w, t - yc);
        return Math.max(q, end) * s;
    }

    private boolean mouth(double x, double y, double z) {
        double u = (z - front) / HEAD;
        if (z < front + 4.65 + 1 / scale) return false;
        return y < lipline(u);
    }

    private boolean fang(double x, double y, double z, double more) {
        for (V[] f : fangs) {
            V d = f[1].sub(f[0]), o = new V(x, y, z).sub(f[0]);
            double t = o.dot(d) / d.dot(d);
            if (t > -0.1
                    && t < 1.15
                    && o.sub(d.mul(KinematicRig.clamp(t, 0, 1))).len() < 1.0 + more) return true;
        }
        return false;
    }

    private V eye(int side) {
        double u = 0.6;
        return new V(side * (width(u) - 0.35), 6.9, front + u * HEAD);
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(
                new UndergroundChamber.Way("top of the hill", 0, 1, 0.05),
                new UndergroundChamber.Way("left flank", 1, 0.35, 0),
                new UndergroundChamber.Way("right flank", -1, 0.35, 0));
    }

    @Override
    void planned() {
        if (room == null) return;
        for (long k : room.thin)
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    for (int y = 1; y < 24 * scale; y++)
                        clear.add(key(kx(k) + dx, ky(k) + y, kz(k) + dz));
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        return q == headPart || q == jawPart || q == tonguePart;
    }

    @Override
    @Nullable
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (q == tonguePart) return skin.eye.pick(0);
        if (q == headPart || q == jawPart) return head(q, layer, x, y, z, u, bx, by, bz);
        int i = 0;
        double zz = z - front;
        while (i < hills.size() - 1 && zz < rings.get(i + 1).z) i++;
        double high = hills.get(i).high;
        if (layer == NECK) {
            Ring j = rings.get(zz > hills.get(i).mid ? i : i + 1);
            double yy = y - j.high / 2;
            if (Math.hypot(Math.hypot(x, yy), zz - j.z) < j.ball - 1.3) return null;
            return yy > 0.45 * j.ball
                    ? skin.top.pick(0.5 + 0.5 * noise.fbm(bx * 0.14, 50, bz * 0.14, 2))
                    : yy > -0.3 * j.ball ? skin.sub.pick(u) : skin.scute.pick(0.1);
        }
        if (layer != TOP && layer != SIDE) return null;
        if (centipede && Math.abs(x) > hills.get(i).wide * 0.96) {
            if (y > hills.get(i).high * 0.82 && Math.abs(x) < hills.get(i).wide + 11.0)
                return skin.eye.pick(0);
            return y < 3.0
                    ? skin.beak.pick(0.9)
                    : skin.scute.pick(Math.abs(x) > hills.get(i).wide + 9.0 ? 0.9 : 0.1);
        }
        if (i == broken)
            for (V c : rubble)
                if (Math.hypot(Math.hypot(x - c.x(), y - c.y()), z - c.z()) < 2.6)
                    return skin.side.pick(u);
        if (i == broken && layer == SIDE) {
            double px = bx + 0.5, py = by + 0.5, pz = bz + 0.5;
            if (cleft(px, py, pz + 1.5) || cleft(px, py, pz - 1.5) || cleft(px, py + 1.5, pz))
                return skin.side.pick(u);
        }
        boolean turf =
                layer == SIDE
                        && skin.terrace <= 0
                        && y > (0.40 + 0.16 * noise.fbm(x * 0.2, 13, zz * 0.2, 2)) * high;
        if (y < 3.4 + 0.5 * noise.fbm(zz * 0.3, 2, 5, 1) && y < 0.34 * high)
            return skin.scute.pick(
                    Math.floorMod((int) Math.floor((zz + 500) / 1.55), 2) == 0 ? 0.1 : 0.9);
        if (skin.spots.isEmpty()) return turf ? skin.top.pick(u) : null;
        double k = (zz + 500) / period,
                f = k - Math.floor(k) - 0.5,
                wave = 0.5 * noise.fbm(x * 0.25, 7, zz * 0.25, 2),
                taper = Math.min(1, high / 12);
        double saddle =
                Math.hypot(f * period / (3.1 * marks), x / (4.6 * marks * taper)) + 0.35 * wave;
        if (saddle < 1)
            return saddle > 0.72 || layer == SIDE ? skin.spots.pick(0.9) : skin.spots.pick(0.1);
        double g = f < 0 ? f + 0.5 : f - 0.5,
                flank = Math.hypot(g * period / 2.3, (y - 0.5 * high) / (0.2 * high)) + 0.35 * wave;
        return Math.abs(x) > 0.55 * hills.get(i).wide * taper && flank < 1
                ? skin.spots.pick(0.9)
                : turf ? skin.top.pick(u) : null;
    }

    @Nullable
    private String head(
            Part q, byte layer, double x, double y, double z, double u, int bx, int by, int bz) {
        double at = (z - front) / HEAD, lip = lipline(at);
        if (q == headPart && fang(x, y, z, 0) && y < lip - 0.1) return skin.beak.pick(u);
        if (layer == CORE || layer == SUB) return skin.skull.pick(0.3);
        if (layer == NECK && q == jawPart) return skin.maw.pick(u);
        boolean deep = Math.abs(x) < width(at) * snout(at) - 1.5 && at > 0.2 && at < 0.88;
        if (q == jawPart
                ? y > lip - 1.25 / scale - 0.2 && deep
                : y < lip + 1.25 / scale && y > lip - 0.6 && deep) return skin.maw.pick(u);
        for (int d = -1; d <= 1 && q == headPart; d += 2) {
            V e = eye(d);
            double ey = y - e.y(), ez = z - e.z();
            if (x * d > e.x() * d - 1.2 && Math.hypot(ey, ez) < Math.max(1.5, 1.2 / scale))
                return Math.abs(ez) < Math.max(0.42, 0.51 / scale)
                        ? skin.eye.pick(0)
                        : skin.iris.pick(0);
            if (x * d > e.x() * d - 1.5
                    && Math.hypot(ey, ez) < 2.0
                    && ey > -1.6
                    && ey < 1.2
                    && layer != TOP) return skin.eye.pick(0);
            V n = new V(d * 1.9 * muzzle, upper(0.9) - 0.5, front + 0.9 * HEAD);
            if (Math.hypot(
                            Math.hypot(x - n.x() - d * 0.6, y - n.y() - 0.2),
                            0.7 * (z - n.z() - 1.1))
                    < Math.max(0.75, 0.6 / scale)) return skin.eye.pick(0);
        }
        if (at > 0.2 && y > lip - 1 / scale && q == jawPart) return skin.eye.pick(0);
        if (q == jawPart)
            return y < lip - 1.5 / scale - 0.9 || y < 1.4
                    ? skin.scute.pick(0.1)
                    : skin.scute.pick(0.9);
        if (at > 0.3 && y < lip + Math.max(1.25, 1 / scale))
            return at > 0.66
                            && at < 0.96
                            && Math.floorMod((int) Math.floor((z - front) / 1.2), 3) == 0
                            && y > lip + 0.3
                    ? skin.eye.pick(0)
                    : skin.scute.pick(0.1);
        double band = lip + 1.6 + 1.9 * Math.max(0, 0.62 - at) + 0.4 * noise.fbm(z * 0.4, 3, 9, 2);
        if (!skin.spots.isEmpty()
                && at > 0.12
                && at < 0.8
                && Math.abs(x) > 0.62 * width(at)
                && y > band - 0.2
                && y < band + 1.9 + (at < 0.5 ? 0.9 : 0)) return skin.spots.pick(0.9);
        double moss =
                noise.fbm(x * 0.22 + 60, y * 0.1, z * 0.22, 2)
                        + (layer == TOP ? 0.3 - 2.2 * Math.max(0, at - 0.4) : -0.85);
        if (moss > 0.12) return skin.top.pick(u);
        return skin.skull.pick(0.5 + 0.5 * noise.fbm(x * 0.16, y * 0.16 + 20, z * 0.16, 2));
    }
}
