package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.wake.TitanLairBuilder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import javax.annotation.Nullable;

public final class CaveShape {
    public static final byte OUT = 0,
            MOUTH = 1,
            THROAT = 2,
            HALL = 3,
            GULLET = 4,
            STOMACH = 5,
            NECK = 6,
            HEART = 7;
    public static final String[] ZONE = {
        "outside", "mouth", "throat", "hall", "gullet", "stomach", "neck", "heart chamber"
    };
    private static final int[][] N6 = {
        {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };
    private static final int[] GROWS = {5, 7, 0, 8, 4, 6};

    public interface Ground {
        double top(int x, int z);
    }

    public static final class Tooth {
        public final boolean upper;
        public final int dy;
        public final List<long[]> cells = new ArrayList<>();
        public final List<String> names = new ArrayList<>();
        final List<Long> root = new ArrayList<>();
        double x;

        Tooth(boolean upper, int dy) {
            this.upper = upper;
            this.dy = dy;
        }

        void add(long k, String n) {
            cells.add(new long[] {k, names.size()});
            names.add(n);
        }
    }

    public record Bone(String name, Set<Long> cells) {}

    public static final class Plan {
        public final Map<Long, String> set = new LinkedHashMap<>();
        public final Map<Long, Integer> turned = new HashMap<>();
        public final Map<Long, String> fluid = new LinkedHashMap<>();
        public final Map<Long, Byte> zone = new HashMap<>();
        public final Map<Long, Integer> far = new HashMap<>();
        public final List<Long> breath = new ArrayList<>();
        public final List<Tooth> teeth = new ArrayList<>();
        public final Set<Long> gum = new HashSet<>();
        public final List<Bone> bones = new ArrayList<>();
        public final List<Set<Long>> growths = new ArrayList<>();
        public final Set<Long> heart = new HashSet<>();
        final Map<String, Integer> treasure = new LinkedHashMap<>();
        public double face;
        public int mx, my, mz;
        double s;
        public double[] teethAt;
        public double[] inside, heartAt, poolAt;
        public final Map<Byte, double[]> centre = new HashMap<>();
        public int hollow, walls, lengthIn, deepest, gumFar;
        @Nullable public String no;

        double[] world(double x, double y, double z) {
            double c = Math.cos(face), sn = Math.sin(face);
            return new double[] {mx + 0.5 - z * c - x * sn, my + y, mz + 0.5 - z * sn + x * c};
        }
    }

    private record Prim(
            byte zone,
            boolean room,
            double[] a,
            double[] b,
            double w,
            double h,
            double l,
            double yaw,
            double low) {}

    public static int reach(double s) {
        return (int) Math.ceil(105 * s + 12);
    }

    public static Plan fit(
            CaveSkin sk, long seed, double s, int fx, int fy, int fz, double face, Ground ground) {
        Plan last = null;
        for (int tries = 0; tries < 3; tries++)
            for (int in = 0; in <= 16; in += 2) {
                Plan p =
                        plan(
                                sk,
                                seed + tries * 7919L,
                                s,
                                (int) Math.floor(fx + 0.5 - Math.cos(face) * in),
                                fy,
                                (int) Math.floor(fz + 0.5 - Math.sin(face) * in),
                                face,
                                ground);
                if (p.no == null) return p;
                last = p;
                if (!p.no.startsWith("the hill is too thin")) break;
            }
        return last;
    }

    static Plan plan(
            CaveSkin sk, long seed, double s, int mx, int my, int mz, double face, Ground ground) {
        Plan p = new Plan();
        p.face = face;
        p.mx = mx;
        p.my = my;
        p.mz = mz;
        p.s = s;
        Random r = new Random(seed * 1_000_003L + 11);
        TitanShape.Noise n = new TitanShape.Noise(seed * 131 + 7);
        List<Prim> prims = new ArrayList<>();
        double yaw = 0, x = 0, y = 0, z = 0;
        double mw = (6 + 1.0 * r.nextDouble()) * s,
                mh = (9 + 1.5 * r.nextDouble()) * s,
                lip = Double.NaN;
        for (double lz = -12 * s; lz <= 8 * s; lz += 0.5) {
            double[] w = p.world(0, 1.05 * mh + 0.5, lz);
            double t = ground.top((int) Math.floor(w[0]), (int) Math.floor(w[2]));
            if (t > w[1] + 1.5) {
                lip = lz;
                break;
            }
        }
        if (Double.isNaN(lip)) {
            p.no = "the hill is too thin over its mouth";
            return p;
        }
        prims.add(
                new Prim(
                        MOUTH,
                        false,
                        new double[] {0, 0.45 * mh, lip - 14 * s},
                        new double[] {0, 0.45 * mh, lip + 5 * s},
                        mw,
                        0.6 * mh,
                        0,
                        0,
                        0.45 * mh));
        z = lip + 5 * s;
        double tz = lip + 0.7 * s;
        p.teethAt = p.world(0, 0, tz);
        double tl = (17 + 7 * r.nextDouble()) * s,
                drop = Math.tan(Math.toRadians(8 + 6 * r.nextDouble())),
                bend = (r.nextBoolean() ? 1 : -1) * (0.35 + 0.35 * r.nextDouble());
        double tw = (3.3 + 0.5 * r.nextDouble()) * s, th = (4.0 + 0.6 * r.nextDouble()) * s;
        int steps = Math.max(3, (int) Math.round(tl / (6 * s)));
        for (int i = 0; i < steps; i++) {
            double turn = bend * Math.sin(Math.PI * 2 * (i + 0.5) / steps) * 1.4 / steps;
            double[] a = {x, y + 0.72 * th, z};
            yaw += turn;
            double len = tl / steps;
            x += Math.sin(yaw) * len;
            z += Math.cos(yaw) * len;
            y -= drop * len;
            double ww = tw * (1 - 0.15 * Math.sin(Math.PI * i / steps)),
                    hh = th * (1 - 0.1 * Math.sin(Math.PI * i / steps));
            prims.add(
                    new Prim(
                            THROAT,
                            false,
                            a,
                            new double[] {x, y + 0.72 * hh, z},
                            ww,
                            hh,
                            0,
                            0,
                            0.72 * hh));
        }
        double hw = (13 + 3 * r.nextDouble()) * s,
                hh = (7.5 + 1.5 * r.nextDouble()) * s,
                hl = (10 + 2.5 * r.nextDouble()) * s;
        yaw += (r.nextDouble() - 0.5) * 0.5;
        p.centre.put(THROAT, p.world(x, y + 1.6, z));
        p.centre.put(MOUTH, p.world(0, 0, 0));
        double[] hall = {
            x + Math.sin(yaw) * hl * 0.85, y + 0.62 * hh, z + Math.cos(yaw) * hl * 0.85
        };
        p.centre.put(HALL, p.world(hall[0], hall[1], hall[2]));
        prims.add(new Prim(HALL, true, hall, hall, hw, hh, hl, yaw, 0.62 * hh));
        double hallYaw = yaw;
        double side = r.nextBoolean() ? 1 : -1;
        x = hall[0] + Math.sin(yaw) * hl * 0.8 + Math.cos(yaw) * side * hw * 0.25;
        z = hall[2] + Math.cos(yaw) * hl * 0.8 - Math.sin(yaw) * side * hw * 0.25;
        y = hall[1] - 0.62 * hh;
        yaw += side * (0.4 + 0.5 * r.nextDouble());
        double gl = (7 + 3 * r.nextDouble()) * s,
                gw = 2.8 * s,
                gh = 3.4 * s,
                gd = (4 + 2 * r.nextDouble()) * s;
        double[] ga = {x, y + 0.72 * gh, z};
        x += Math.sin(yaw) * gl;
        z += Math.cos(yaw) * gl;
        y -= gd;
        prims.add(
                new Prim(
                        GULLET,
                        false,
                        ga,
                        new double[] {x, y + 0.72 * gh, z},
                        gw,
                        gh,
                        0,
                        0,
                        0.72 * gh));
        double sw = (9 + 2 * r.nextDouble()) * s,
                sh = (6 + 1.2 * r.nextDouble()) * s,
                sl = (9 + 2.5 * r.nextDouble()) * s;
        double[] stom = {
            x + Math.sin(yaw) * sl * 0.85, y + 0.5 * sh, z + Math.cos(yaw) * sl * 0.85
        };
        p.centre.put(STOMACH, p.world(stom[0], stom[1], stom[2]));
        prims.add(new Prim(STOMACH, true, stom, stom, sw, sh, sl, yaw, 0.5 * sh));
        side = -side * (r.nextDouble() < 0.7 ? 1 : -1);
        x = stom[0] + Math.sin(yaw) * sl * 0.75 + Math.cos(yaw) * side * sw * 0.3;
        z = stom[2] + Math.cos(yaw) * sl * 0.75 - Math.sin(yaw) * side * sw * 0.3;
        y = stom[1] - 0.2 * sh;
        yaw += side * (0.3 + 0.5 * r.nextDouble());
        double nl = (6 + 2 * r.nextDouble()) * s,
                nw = 2.4 * s,
                nh = 3.1 * s,
                rise = (3 + 2 * r.nextDouble()) * s;
        double[] na = {x, y + 0.72 * nh, z};
        x += Math.sin(yaw) * nl;
        z += Math.cos(yaw) * nl;
        y += rise;
        prims.add(
                new Prim(
                        NECK,
                        false,
                        na,
                        new double[] {x, y + 0.72 * nh, z},
                        nw,
                        nh,
                        0,
                        0,
                        0.72 * nh));
        double cw = 7 * s, ch = 6 * s, cl = 8 * s;
        double[] heart = {
            x + Math.sin(yaw) * cl * 0.85, y + 0.7 * ch, z + Math.cos(yaw) * cl * 0.85
        };
        p.centre.put(HEART, p.world(heart[0], heart[1], heart[2]));
        prims.add(new Prim(HEART, true, heart, heart, cw, ch, cl, yaw, 0.7 * ch));
        double lx = 1e9, lz = 1e9, hx = -1e9, hz = -1e9, ly = 1e9, hy = -1e9;
        for (Prim q : prims)
            for (double[] c : new double[][] {q.a, q.b}) {
                double e = Math.max(q.w, Math.max(q.h, q.l)) + 3;
                lx = Math.min(lx, c[0] - e);
                hx = Math.max(hx, c[0] + e);
                lz = Math.min(lz, c[2] - e);
                hz = Math.max(hz, c[2] + e);
                ly = Math.min(ly, c[1] - e);
                hy = Math.max(hy, c[1] + e);
            }
        double cf = Math.cos(face), sf = Math.sin(face);
        int wx0 = Integer.MAX_VALUE,
                wx1 = Integer.MIN_VALUE,
                wz0 = Integer.MAX_VALUE,
                wz1 = Integer.MIN_VALUE;
        for (double[] c : new double[][] {{lx, lz}, {lx, hz}, {hx, lz}, {hx, hz}}) {
            double[] w = p.world(c[0], 0, c[1]);
            wx0 = Math.min(wx0, (int) Math.floor(w[0]));
            wx1 = Math.max(wx1, (int) Math.ceil(w[0]));
            wz0 = Math.min(wz0, (int) Math.floor(w[2]));
            wz1 = Math.max(wz1, (int) Math.ceil(w[2]));
        }
        int y0 = (int) Math.floor(my + ly), y1 = (int) Math.ceil(my + hy);
        if (y0 < 8) {
            p.no = "the world is not deep enough here";
            return p;
        }
        Set<Long> air = new HashSet<>();
        for (int wx = wx0; wx <= wx1; wx++)
            for (int wz = wz0; wz <= wz1; wz++) {
                double dx = wx + 0.5 - (mx + 0.5), dz = wz + 0.5 - (mz + 0.5);
                double lxx = -dx * sf + dz * cf, lzz = -dx * cf - dz * sf;
                double top = ground.top(wx, wz);
                for (int wy = y0; wy <= y1; wy++) {
                    double lyy = wy + 0.5 - my, wild = n.fbm(wx / 7.0, wy / 6.0, wz / 7.0, 2);
                    byte best = OUT;
                    double bd = 1e9;
                    for (Prim q : prims) {
                        double[] d = dist(q, lxx, lyy, lzz);
                        if (d[0] + 0.13 * wild < 1 && lyy >= d[1] && d[0] < bd) {
                            bd = d[0];
                            best = q.zone;
                        }
                    }
                    if (best == OUT) continue;
                    if (Double.isNaN(top)) {
                        p.no = "the ground over it is not known";
                        return p;
                    }
                    if (wy > top) continue;
                    if (best != MOUTH
                            && wy + 0.5
                                    > top - (best == THROAT && lzz < lip + 14 * s ? 2.5 : 9 * s)) {
                        p.no =
                                "the hill is too thin over its "
                                        + ZONE[best]
                                        + " at "
                                        + wx
                                        + " "
                                        + wy
                                        + " "
                                        + wz;
                        return p;
                    }
                    long k = TitanLairBuilder.key(wx, wy, wz);
                    air.add(k);
                    p.zone.put(k, best);
                }
            }
        long start = -1;
        double sd = 1e9;
        for (long k : air) {
            double[] w = p.world(0, 1, 6 * s);
            double d =
                    Math.abs(TitanLairBuilder.kx(k) + 0.5 - w[0])
                            + Math.abs(TitanLairBuilder.ky(k) + 0.5 - w[1])
                            + Math.abs(TitanLairBuilder.kz(k) + 0.5 - w[2]);
            if (d < sd) {
                sd = d;
                start = k;
            }
        }
        if (sd >= 1e9) {
            p.no = "nothing to hollow out";
            return p;
        }
        ArrayDeque<Long> qu = new ArrayDeque<>(List.of(start));
        p.far.put(start, 0);
        while (!qu.isEmpty()) {
            long k = qu.poll();
            int f = p.far.get(k);
            for (int[] d : N6) {
                long o =
                        TitanLairBuilder.key(
                                TitanLairBuilder.kx(k) + d[0],
                                TitanLairBuilder.ky(k) + d[1],
                                TitanLairBuilder.kz(k) + d[2]);
                if (air.contains(o) && !p.far.containsKey(o)) {
                    p.far.put(o, f + 1);
                    qu.add(o);
                }
            }
        }
        air.retainAll(p.far.keySet());
        p.zone.keySet().retainAll(air);
        for (byte zz = MOUTH; zz <= HEART; zz++) {
            byte q = zz;
            if (p.zone.values().stream().noneMatch(v -> v == q)) {
                p.no = "its " + ZONE[zz] + " is cut off";
                return p;
            }
        }
        int ups = 6 + r.nextInt(4), lows = 3 + r.nextInt(3);
        String tooth = sk.tooth.pick(0.3);
        Set<Long> teethCells = new HashSet<>();
        for (int i = 0; i < ups + lows; i++) {
            boolean up = i < ups;
            int cnt = up ? ups : lows, j = up ? i : i - ups;
            double tx =
                    up
                            ? -mw * 0.82
                                    + 1.64 * mw * (j + 0.5) / cnt
                                    + 0.25 * (r.nextDouble() - 0.5)
                            : (j % 2 == 0 ? -1 : 1)
                                    * mw
                                    * (0.45 + 0.4 * (j / 2 + 0.5) / Math.ceil(cnt / 2.0));
            double roof = archTop(prims.get(0), tx),
                    len =
                            up
                                    ? Math.min((4.6 + 1.2 * r.nextDouble()) * s, roof - 3.2)
                                    : (2.6 + 1.0 * r.nextDouble()) * s,
                    rad = (1.7 + 0.5 * r.nextDouble()) * Math.sqrt(s);
            if (len < 1.5) continue;
            int dy =
                    up
                            ? -(int) Math.floor(roof - len - 0.3)
                            : (int) Math.floor(Math.min(roof - 1, mh - 1) - len - 0.5);
            if (!up) dy = Math.max(1, Math.min(dy, (int) Math.round(len)));
            Tooth t = new Tooth(up, dy);
            t.x = tx;
            for (int q = (up ? -Math.abs(dy) - 2 : -dy - 2); q <= len; q++) {
                double rr = q <= 0 ? rad : rad * (1 - 0.75 * q / len);
                for (int a = -2; a <= 2; a++)
                    for (int b = -2; b <= 2; b++) {
                        if (Math.hypot(a, b) > rr) continue;
                        double ly2 = up ? roof - q : q + 1;
                        double[] w = p.world(tx + a, ly2 - 0.5, tz + b);
                        long k =
                                TitanLairBuilder.key(
                                        (int) Math.floor(w[0]),
                                        (int) Math.floor(w[1]),
                                        (int) Math.floor(w[2]));
                        if (teethCells.contains(k)) continue;
                        if (q < 0) {
                            if (!air.contains(k)) t.root.add(k);
                            continue;
                        }
                        if (!air.contains(k)) continue;
                        teethCells.add(k);
                        String nm = q >= len - 1 && Math.hypot(a, b) < 0.5 ? sk.tip : tooth;
                        t.add(k, nm);
                    }
            }
            if (System.getProperty("cavedbg") != null)
                System.out.printf(
                        "tooth %s x %.1f roof %.1f len %.1f dy %d tz %.1f cells %d root %d%n",
                        up, tx, roof, len, dy, tz, t.cells.size(), t.root.size());
            if (!t.cells.isEmpty()) p.teeth.add(t);
        }
        for (Tooth t : p.teeth)
            for (long[] c : t.cells) {
                air.remove(c[0]);
                p.set.put(c[0], t.names.get((int) c[1]));
                if (t.names.get((int) c[1]).contains("Stalactite"))
                    p.turned.put(c[0], t.upper ? 8 : 0);
            }
        int f0 = Integer.MAX_VALUE;
        for (long k : air) {
            byte zn = p.zone.get(k);
            if ((zn == MOUTH || zn == THROAT) && local(p, k)[2] >= lip + 14 * s)
                f0 = Math.min(f0, p.far.get(k));
        }
        for (long k : air) {
            byte zn = p.zone.get(k);
            int f = p.far.get(k);
            if ((zn == MOUTH || zn == THROAT) && f >= f0 && f < f0 + 6) p.gum.add(k);
        }
        p.gumFar = f0;
        Prim hp = prims.stream().filter(q -> q.zone == HALL).findFirst().get();
        int ribs = 5 + r.nextInt(3), throatRibs = 2 + r.nextInt(2);
        for (int i = 0; i < ribs + throatRibs; i++) {
            Set<Long> rib = new HashSet<>();
            boolean inHall = i < ribs;
            double at =
                    inHall
                            ? -0.7 + 1.4 * (i + 0.5) / ribs + 0.06 * (r.nextDouble() - 0.5)
                            : 0.3 + 0.5 * (i - ribs + 0.5) / throatRibs;
            for (long k : air) {
                byte zn = p.zone.get(k);
                double[] l = local(p, k);
                if (inHall) {
                    if (zn != HALL) continue;
                    double
                            u =
                                    (l[0] - hp.a[0]) * Math.sin(hallYaw)
                                            + (l[2] - hp.a[2]) * Math.cos(hallYaw),
                            v =
                                    (l[0] - hp.a[0]) * Math.cos(hallYaw)
                                            - (l[2] - hp.a[2]) * Math.sin(hallYaw),
                            h = l[1] - hp.a[1];
                    double rad =
                            Math.sqrt(
                                    u * u / hp.l / hp.l
                                            + v * v / hp.w / hp.w
                                            + h * h / hp.h / hp.h);
                    if (Math.abs(u - at * hp.l) < 0.95 * s && rad > 0.8 && h > -hp.low + 1.5)
                        rib.add(k);
                } else {
                    if (zn != THROAT) continue;
                    int f = p.far.get(k), throatLen = (int) (tl + 4 * s);
                    if (Math.abs(f - at * throatLen) < 0.8 * s
                            && wallNext(air, k, 2)
                            && TitanLairBuilder.ky(k) - lowest(air, k) >= 2) rib.add(k);
                }
            }
            if (rib.isEmpty()) continue;
            air.removeAll(rib);
            String bone = sk.rib.pick(r.nextDouble());
            for (long k : rib) p.set.put(k, bone);
            p.bones.add(
                    new Bone(
                            (inHall ? "rib " : "throat ring ") + (inHall ? i + 1 : i - ribs + 1),
                            rib));
        }
        for (int i = 0; i < 2; i++) {
            double u = (i == 0 ? -0.35 : 0.3) * hp.l,
                    v = (i == 0 ? 1 : -1) * (0.38 + 0.12 * r.nextDouble()) * hp.w,
                    rad = (1.5 + 0.4 * r.nextDouble()) * s;
            double cxl = hp.a[0] + u * Math.sin(hallYaw) + v * Math.cos(hallYaw),
                    czl = hp.a[2] + u * Math.cos(hallYaw) - v * Math.sin(hallYaw);
            Set<Long> pil = new HashSet<>();
            for (long k : air) {
                if (p.zone.get(k) != HALL) continue;
                double[] l = local(p, k);
                double hgt = Math.abs((l[1] - hp.a[1]) / hp.h);
                if (Math.hypot(l[0] - cxl, l[2] - czl) < rad * (1 + 1.6 * Math.pow(hgt, 3)))
                    pil.add(k);
            }
            if (pil.isEmpty()) continue;
            air.removeAll(pil);
            String bone = sk.rib.pick(r.nextDouble());
            for (long k : pil) p.set.put(k, bone);
            p.bones.add(new Bone("pillar " + (i + 1), pil));
        }
        Prim cp = prims.get(prims.size() - 1);
        double[] hw0 = p.world(cp.a[0], cp.a[1], cp.a[2]);
        p.heartAt = hw0;
        int core = 5,
                hx0 = (int) Math.floor(hw0[0]) - core / 2,
                hy0 = (int) Math.floor(hw0[1]) - core / 2,
                hz0 = (int) Math.floor(hw0[2]) - core / 2;
        for (int a = 0; a < core; a++)
            for (int b = 0; b < core; b++)
                for (int c = 0; c < core; c++) {
                    boolean corner =
                            (a == 0 || a == core - 1)
                                    && (b == 0 || b == core - 1)
                                    && (c == 0 || c == core - 1);
                    if (corner) continue;
                    long k = TitanLairBuilder.key(hx0 + a, hy0 + b, hz0 + c);
                    air.remove(k);
                    p.set.put(k, "Titan_Core_Colossus");
                    p.heart.add(k);
                }
        String strand = sk.flesh.pick(0.9);
        for (int sgn : new int[] {1, -1})
            for (int a = 1; a < core - 1; a += 2) {
                int wx = hx0 + a, wz = hz0 + core / 2 + (a == 1 ? -1 : 1);
                for (int wy = sgn > 0 ? hy0 + core : hy0 - 1;
                        air.contains(TitanLairBuilder.key(wx, wy, wz));
                        wy += sgn)
                    for (int e = 0; e < 2; e++) {
                        long k = TitanLairBuilder.key(wx + e, wy, wz);
                        if (air.remove(k)) p.set.put(k, strand);
                    }
            }
        double[] in = p.world(0, 2, (tl * 0.75 + 4 * s));
        p.inside = in;
        Map<Long, Byte> wallZone = new HashMap<>();
        for (long k : air) {
            int wx = TitanLairBuilder.kx(k),
                    wy = TitanLairBuilder.ky(k),
                    wz = TitanLairBuilder.kz(k);
            for (int[] d : N6) {
                long o = TitanLairBuilder.key(wx + d[0], wy + d[1], wz + d[2]);
                if (air.contains(o) || p.set.containsKey(o)) continue;
                if (wy + d[1] > ground.top(wx + d[0], wz + d[2])) continue;
                wallZone.merge(o, p.zone.get(k), (u, v) -> (byte) Math.max(u, v));
            }
        }
        for (var e : wallZone.entrySet()) {
            long k = e.getKey();
            int wx = TitanLairBuilder.kx(k),
                    wy = TitanLairBuilder.ky(k),
                    wz = TitanLairBuilder.kz(k);
            byte zn = e.getValue();
            double u = 0.5 + 0.55 * n.fbm(wx / 5.0, wy / 4.0, wz / 5.0, 2);
            boolean floor = air.contains(TitanLairBuilder.key(wx, wy + 1, wz));
            String b =
                    switch (zn) {
                        case MOUTH -> floor ? sk.wet.pick(u) : sk.rock.pick(u);
                        case THROAT ->
                                floor
                                        ? sk.wet.pick(u)
                                        : u
                                                        < 0.25
                                                                + 0.5
                                                                        * Math.min(
                                                                                1,
                                                                                p.far.getOrDefault(
                                                                                                TitanLairBuilder
                                                                                                        .key(
                                                                                                                wx,
                                                                                                                wy
                                                                                                                        + 1,
                                                                                                                wz),
                                                                                                20)
                                                                                        / 40.0)
                                                ? sk.deep.pick(u)
                                                : sk.rock.pick(u);
                        case HALL, GULLET -> u > 0.82 ? sk.flesh.pick(u) : sk.deep.pick(u);
                        default -> sk.flesh.pick(u);
                    };
            p.set.put(k, b);
        }
        p.walls = wallZone.size();
        List<Long> faces = new ArrayList<>();
        for (long k : wallZone.keySet()) {
            byte zn = wallZone.get(k);
            if ((zn == HALL || zn == STOMACH || zn == GULLET)
                    && !air.contains(
                            TitanLairBuilder.key(
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k) + 1,
                                    TitanLairBuilder.kz(k)))
                    && hasAir(air, k)) faces.add(k);
        }
        java.util.Collections.sort(faces);
        int grows = 8 + r.nextInt(5);
        for (int i = 0; i < grows && !faces.isEmpty(); i++) {
            long c = faces.get(r.nextInt(faces.size()));
            double rad = (1.3 + 0.7 * r.nextDouble()) * s;
            boolean near = false;
            for (Set<Long> g : p.growths)
                for (long k : g)
                    if (Math.abs(TitanLairBuilder.kx(k) - TitanLairBuilder.kx(c))
                                    + Math.abs(TitanLairBuilder.ky(k) - TitanLairBuilder.ky(c))
                                    + Math.abs(TitanLairBuilder.kz(k) - TitanLairBuilder.kz(c))
                            < 7 * s) near = true;
            if (near) {
                i--;
                grows--;
                continue;
            }
            Set<Long> g = new HashSet<>();
            for (int a = -3; a <= 3; a++)
                for (int b = -3; b <= 3; b++)
                    for (int d = -3; d <= 3; d++) {
                        long k =
                                TitanLairBuilder.key(
                                        TitanLairBuilder.kx(c) + a,
                                        TitanLairBuilder.ky(c) + b,
                                        TitanLairBuilder.kz(c) + d);
                        if (Math.sqrt(a * a + b * b + d * d) > rad
                                || !wallZone.containsKey(k)
                                || !hasAir(air, k)) continue;
                        p.set.put(k, sk.growth.pick(r.nextDouble()));
                        g.add(k);
                        for (int f = 0; f < 6; f++) {
                            long o =
                                    TitanLairBuilder.key(
                                            TitanLairBuilder.kx(k) + N6[f][0],
                                            TitanLairBuilder.ky(k) + N6[f][1],
                                            TitanLairBuilder.kz(k) + N6[f][2]);
                            if (air.contains(o) && r.nextDouble() < 0.45 && !sk.sprout.isEmpty()) {
                                air.remove(o);
                                p.set.put(o, sk.sprout.pick(r.nextDouble()));
                                p.turned.put(o, GROWS[f]);
                                g.add(o);
                            }
                        }
                    }
            if (!g.isEmpty()) p.growths.add(g);
        }
        int low = Integer.MAX_VALUE;
        for (long k : air)
            if (p.zone.get(k) == STOMACH
                    && !air.contains(
                            TitanLairBuilder.key(
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k) - 1,
                                    TitanLairBuilder.kz(k))))
                low = Math.min(low, TitanLairBuilder.ky(k));
        double px = 0, py = 0, pz = 0;
        Set<Long> top = new HashSet<>();
        for (long k : air)
            if (p.zone.get(k) == STOMACH && TitanLairBuilder.ky(k) == low) top.add(k);
        for (long k : top) {
            p.fluid.put(k, sk.pool);
            px += TitanLairBuilder.kx(k);
            py += TitanLairBuilder.ky(k);
            pz += TitanLairBuilder.kz(k);
            boolean mid = true;
            for (int a = -2; a <= 2 && mid; a++)
                for (int b = -2; b <= 2 && mid; b++)
                    if (Math.abs(a) + Math.abs(b) <= 2
                            && !top.contains(
                                    TitanLairBuilder.key(
                                            TitanLairBuilder.kx(k) + a,
                                            low,
                                            TitanLairBuilder.kz(k) + b))) mid = false;
            long under =
                    TitanLairBuilder.key(TitanLairBuilder.kx(k), low - 1, TitanLairBuilder.kz(k));
            if (mid && !air.contains(under)) {
                p.set.put(under, "");
                p.fluid.put(under, sk.pool);
                under =
                        TitanLairBuilder.key(
                                TitanLairBuilder.kx(k), low - 2, TitanLairBuilder.kz(k));
            }
            if (!air.contains(under) && !sk.bed.isEmpty())
                p.set.put(under, sk.bed.pick(r.nextDouble()));
        }
        if (p.fluid.isEmpty()) {
            p.no = "its stomach has no floor for a pool";
            return p;
        }
        p.poolAt = new double[] {px / top.size() + 0.5, low + 1, pz / top.size() + 0.5};
        List<Long> cw0 = new ArrayList<>();
        for (var e : wallZone.entrySet())
            if (e.getValue() == HEART
                    && p.set.get(e.getKey()) != null
                    && !p.heart.contains(e.getKey())) cw0.add(e.getKey());
        java.util.Collections.sort(cw0);
        java.util.Collections.shuffle(cw0, r);
        String[] metals =
                switch (sk.zone) {
                    case "2" -> new String[] {"Iron", "Thorium"};
                    case "3" -> new String[] {"Thorium", "Cobalt"};
                    case "4" -> new String[] {"Cobalt", "Adamantite"};
                    default -> new String[] {"Copper", "Iron"};
                };
        String gem =
                switch (sk.zone) {
                    case "2" -> "Topaz";
                    case "3" -> "Sapphire";
                    case "4" -> "Ruby";
                    default -> "Emerald";
                };
        int oreN = (int) Math.round(140 * s * s),
                gems = 8,
                mith = 12,
                gold = (int) Math.round(oreN * 0.35),
                better = oreN - gold,
                i0 = 0;
        String host = sk.rock.pick(0.1);
        Object[][] want = {
            {OreDistribution.host("Mithril", host), mith},
            {"Rock_Gem_" + gem, gems},
            {OreDistribution.host("Gold", host), gold},
            {OreDistribution.host(metals[1], host), better}
        };
        for (Object[] wnt : want) {
            int c = 0;
            for (; c < (int) wnt[1] && i0 < cw0.size(); c++)
                p.set.put(cw0.get(i0++), (String) wnt[0]);
            p.treasure.put((String) wnt[0], c);
        }
        int lower = (int) Math.round(60 * s * s), got = 0;
        List<Long> hw1 = new ArrayList<>();
        for (var e : wallZone.entrySet())
            if (e.getValue() == HALL && !p.growths.stream().anyMatch(g -> g.contains(e.getKey())))
                hw1.add(e.getKey());
        java.util.Collections.sort(hw1);
        for (int v = 0; v < 12 && got < lower && !hw1.isEmpty(); v++) {
            long k = hw1.get(r.nextInt(hw1.size()));
            for (int j = 0; j < 10 && got < lower; j++) {
                k =
                        TitanLairBuilder.key(
                                TitanLairBuilder.kx(k) + r.nextInt(3) - 1,
                                TitanLairBuilder.ky(k) + r.nextInt(3) - 1,
                                TitanLairBuilder.kz(k) + r.nextInt(3) - 1);
                if (wallZone.get(k) != null
                        && p.set.get(k) != null
                        && !p.set.get(k).startsWith("Ore")
                        && !p.set.get(k).startsWith("Rock_Crystal")) {
                    p.set.put(k, OreDistribution.host(metals[0], host));
                    got++;
                }
            }
        }
        p.treasure.put(OreDistribution.host(metals[0], host), got);
        List<Long> cair = new ArrayList<>();
        for (long k : air) if (p.zone.get(k) == HEART && !hasAir6(air, k)) cair.add(k);
        java.util.Collections.sort(cair);
        java.util.Collections.shuffle(cair, r);
        int crystals = 0;
        for (long k : cair) {
            if (crystals >= 26) break;
            for (int f = 0; f < 6; f++) {
                long o =
                        TitanLairBuilder.key(
                                TitanLairBuilder.kx(k) - N6[f][0],
                                TitanLairBuilder.ky(k) - N6[f][1],
                                TitanLairBuilder.kz(k) - N6[f][2]);
                if (!air.contains(o) && !p.heart.contains(o) && p.set.get(o) != null) {
                    air.remove(k);
                    p.set.put(
                            k,
                            crystals % 3 == 0
                                    ? "Rock_Crystal_Red_Large"
                                    : "Rock_Crystal_Red_Medium");
                    p.turned.put(k, GROWS[f]);
                    crystals++;
                    break;
                }
            }
        }
        p.treasure.put("Rock_Crystal_Red (class crystals)", crystals);
        for (long k : new ArrayList<>(air)) {
            if (air.contains(
                            TitanLairBuilder.key(
                                    TitanLairBuilder.kx(k),
                                    TitanLairBuilder.ky(k) - 1,
                                    TitanLairBuilder.kz(k)))
                    || p.fluid.containsKey(k)
                    || p.gum.contains(k)) continue;
            byte zn = p.zone.get(k);
            double u = r.nextDouble();
            if (zn >= HALL && zn != HEART && u < 0.025 && !sk.glow.isEmpty()) {
                air.remove(k);
                p.set.put(k, sk.glow.pick(r.nextDouble()));
            } else if (zn >= THROAT && u < sk.coverChance && !sk.cover.isEmpty()) {
                air.remove(k);
                p.set.put(k, sk.cover.pick(r.nextDouble()));
            }
        }
        for (long k : air) {
            if (p.zone.get(k) == MOUTH || p.fluid.containsKey(k)) continue;
            if (!air.contains(
                    TitanLairBuilder.key(
                            TitanLairBuilder.kx(k),
                            TitanLairBuilder.ky(k) - 1,
                            TitanLairBuilder.kz(k)))) continue;
            boolean wall = false;
            for (int[] d : N6)
                if (d[1] >= 0
                        && !air.contains(
                                TitanLairBuilder.key(
                                        TitanLairBuilder.kx(k) + d[0],
                                        TitanLairBuilder.ky(k) + d[1],
                                        TitanLairBuilder.kz(k) + d[2]))
                        && !p.heart.contains(
                                TitanLairBuilder.key(
                                        TitanLairBuilder.kx(k) + d[0],
                                        TitanLairBuilder.ky(k) + d[1],
                                        TitanLairBuilder.kz(k) + d[2]))) wall = true;
            if (wall) p.breath.add(k);
        }
        for (long k : air) p.set.put(k, "");
        p.hollow = air.size();
        for (long k : air) {
            p.lengthIn = Math.max(p.lengthIn, p.far.getOrDefault(k, 0));
            p.deepest = Math.max(p.deepest, my - TitanLairBuilder.ky(k));
        }
        return p;
    }

    private static double[] dist(Prim q, double x, double y, double z) {
        if (q.room) {
            double dx = x - q.a[0],
                    dz = z - q.a[2],
                    u = dx * Math.sin(q.yaw) + dz * Math.cos(q.yaw),
                    v = dx * Math.cos(q.yaw) - dz * Math.sin(q.yaw),
                    h = y - q.a[1];
            double flat = Math.hypot(u / q.l, v / q.w);
            return new double[] {
                Math.sqrt(u * u / q.l / q.l + v * v / q.w / q.w + h * h / q.h / q.h),
                q.a[1] - q.low + 2.2 * Math.pow(Math.max(0, flat - 0.55) / 0.45, 2)
            };
        }
        double[] d = {q.b[0] - q.a[0], q.b[1] - q.a[1], q.b[2] - q.a[2]};
        double l2 = d[0] * d[0] + d[2] * d[2],
                t =
                        l2 == 0
                                ? 0
                                : Math.max(
                                        0,
                                        Math.min(
                                                1,
                                                ((x - q.a[0]) * d[0] + (z - q.a[2]) * d[2]) / l2));
        double cx = q.a[0] + t * d[0], cy = q.a[1] + t * d[1], cz = q.a[2] + t * d[2];
        double hx = x - cx,
                hz = z - cz,
                along = l2 == 0 ? 0 : (hx * d[0] + hz * d[2]) / Math.sqrt(l2),
                across = Math.sqrt(Math.max(0, hx * hx + hz * hz - along * along));
        double e =
                Math.sqrt(
                        across * across / q.w / q.w
                                + along * along / q.w / q.w
                                + (y - cy) * (y - cy) / q.h / q.h);
        return new double[] {e, cy - q.low};
    }

    private static double archTop(Prim m, double x) {
        double f = 1 - x * x / m.w / m.w;
        return f <= 0 ? 0 : m.a[1] + m.h * Math.sqrt(f);
    }

    static double[] local(Plan p, long k) {
        double dx = TitanLairBuilder.kx(k) + 0.5 - (p.mx + 0.5),
                dz = TitanLairBuilder.kz(k) + 0.5 - (p.mz + 0.5),
                c = Math.cos(p.face),
                sn = Math.sin(p.face);
        return new double[] {
            -dx * sn + dz * c, TitanLairBuilder.ky(k) + 0.5 - p.my, -dx * c - dz * sn
        };
    }

    private static int lowest(Set<Long> air, long k) {
        int y = TitanLairBuilder.ky(k);
        while (air.contains(
                TitanLairBuilder.key(TitanLairBuilder.kx(k), y - 1, TitanLairBuilder.kz(k)))) y--;
        return y;
    }

    private static boolean wallNext(Set<Long> air, long k, int within) {
        for (int[] d : N6) {
            if (d[1] != 0) continue;
            for (int i = 1; i <= within; i++)
                if (!air.contains(
                        TitanLairBuilder.key(
                                TitanLairBuilder.kx(k) + d[0] * i,
                                TitanLairBuilder.ky(k),
                                TitanLairBuilder.kz(k) + d[2] * i))) return true;
        }
        return !air.contains(
                TitanLairBuilder.key(
                        TitanLairBuilder.kx(k),
                        TitanLairBuilder.ky(k) + 1,
                        TitanLairBuilder.kz(k)));
    }

    private static boolean hasAir(Set<Long> air, long k) {
        for (int[] d : N6)
            if (air.contains(
                    TitanLairBuilder.key(
                            TitanLairBuilder.kx(k) + d[0],
                            TitanLairBuilder.ky(k) + d[1],
                            TitanLairBuilder.kz(k) + d[2]))) return true;
        return false;
    }

    private static boolean hasAir6(Set<Long> air, long k) {
        for (int[] d : N6)
            if (!air.contains(
                    TitanLairBuilder.key(
                            TitanLairBuilder.kx(k) + d[0],
                            TitanLairBuilder.ky(k) + d[1],
                            TitanLairBuilder.kz(k) + d[2]))) return false;
        return true;
    }
}
