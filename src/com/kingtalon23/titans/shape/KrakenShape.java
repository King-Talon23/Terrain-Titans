package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.core.TitanSpecies;
import com.kingtalon23.titans.wake.UndergroundChamber;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class KrakenShape extends TitanShape {
    public static final double WATER = 30;
    public static final int ARMS = 6, ARM = 2, CLUB = 1;
    public final double ring, bend, hubY, turn;
    final double[] at = new double[ARMS];
    private final Map<String, List<double[]>> lines = new HashMap<>();
    private final double[][][] spoke = new double[ARMS][][];
    private final double eyeA, eyeR, eyeY;
    final V[] eyes = new V[2];

    public KrakenShape(TitanSkin skin, long seed, double scale, String cls) {
        super(TitanSpecies.KRAKEN, skin, seed, scale, cls == null ? "primordial" : cls);
        final double s = scale;
        Random r = new Random(seed * 0x5DEECE66DL + 191);
        Random rv = new Random(seed * 0x9E3779B97F4A7C15L + 5212);
        double bendMore = lerp(rv, 0.6, 1.5);
        ring = lerp(r, 31, 35);
        bend = lerp(r, 3.6, 4.6) * bendMore;
        turn = r.nextBoolean() ? 1 : -1;
        variety = String.format("arms bend %.1f onto the ring", bend);
        hubY = WATER - 11;
        double stepA = 2 * Math.PI / ARMS;
        double a0 = lerp(r, 0, stepA);
        for (int i = 0; i < ARMS; i++) at[i] = a0 + i * stepA + lerp(r, -0.05, 0.05);
        int p1 = r.nextInt(ARMS), p2 = (p1 + 2 + r.nextInt(2)) % ARMS;
        eyeA = a0 + stepA / 2;
        eyeR = 6.2;
        eyeY = hubY + 5.6;

        Part hub = part("head", null, new V(0, hubY, 0), null, 0, 0, 0, 0.2, false);
        hub.ell(p(0, hubY + 1.2, 0), 14.8, 8.8, 14.8);
        hub.ell(p(0, hubY + 4.8, 0), 11.4, 5.4, 11.4);
        for (int j = 0; j < 4; j++) {
            double b = lerp(r, 0, 6.28), dd = lerp(r, 5, 9);
            hub.ell(
                    p(Math.sin(b) * dd, hubY + lerp(r, 3.0, 4.4), Math.cos(b) * dd),
                    lerp(r, 5, 8),
                    3.8,
                    lerp(r, 5, 8));
        }
        for (int d = 0; d < 2; d++) {
            double a = eyeA + (d == 0 ? 0.72 : -0.72);
            eyes[d] = new V(Math.sin(a) * (eyeR + 3.2), eyeY + 1.6, Math.cos(a) * (eyeR + 3.2));
            hub.ell(eyes[d], 5.2, 3.6, 5.2);
            hub.ell(eyes[d].add(new V(0, 2.2, 0)), 4.6, 1.8, 4.6);
        }
        V fr = new V(Math.sin(eyeA), 0, Math.cos(eyeA));
        V bj = fr.mul(4).add(new V(0, hubY - 5.5, 0));
        hub.cap(
                p(bj.add(new V(0, -0.6, 0))),
                p(bj.add(new V(0, -5.6, 0)).add(fr.mul(1.2))),
                3.4,
                1.0);
        V back = fr.mul(-1), sideV = new V(-back.z(), 0, back.x());
        V mj = back.mul(4.5).add(new V(0, hubY + 1.5, 0)),
                md = new V(back.x(), 0.28, back.z()).norm();
        Part mantle = part("mantle", hub, mj, md, 5.2, 1.2, 5.8, 0.25, false);
        mantle.ell(back.mul(12.5).add(new V(0, hubY + 3.5, 0)), 11.8, 9.2, 12.2);
        mantle.cap(
                p(back.mul(12).add(new V(0, hubY + 3.5, 0))),
                p(back.mul(32).add(new V(0, hubY + 8.5, 0))),
                9.8,
                2.6);
        for (int sd = -1; sd <= 1; sd += 2) {
            V f0 = back.mul(22).add(new V(0, hubY + 6.0, 0)).add(sideV.mul(sd * 5.2));
            V f1 = back.mul(29).add(new V(0, hubY + 8.0, 0)).add(sideV.mul(sd * 13.5));
            V f2 = back.mul(33).add(new V(0, hubY + 9.0, 0)).add(sideV.mul(sd * 3.0));
            mantle.cap(p(f0), p(f1), 2.4, 1.1);
            mantle.cap(p(f1), p(f2), 1.4, 0.9);
            mantle.ell(
                    p(back.mul(27).add(new V(0, hubY + 7.2, 0)).add(sideV.mul(sd * 8.2))),
                    4.5,
                    1.6,
                    6.0);
        }

        for (int i = 0; i < ARMS; i++) arm(hub, i, i == p1 || i == p2);
        for (int d = 0; d < 2; d++) club(hub, d);

        proportions =
                String.format(
                        "ring %.0f across, lagoon %.0f across, the shoal (its head) %.0f across,"
                                + " passes at arms %d and %d, %s",
                        2 * (ring + 5) * s,
                        2 * (ring - 5) * s,
                        31 * s,
                        p1 + 1,
                        p2 + 1,
                        turn > 0 ? "arms lie round to the left" : "arms lie round to the right");
        for (Part q : parts)
            q.holds =
                    q.parent == null
                            ? "head"
                            : q.name.startsWith("arm")
                                    ? "arms"
                                    : q.name.startsWith("club") ? "arms" : "back";
        grow(hub, (int) Math.floor((hubY + 2) * s), (int) Math.ceil((hubY - 5) * s));
    }

    private void arm(Part hub, int i, boolean pass) {
        double a = at[i], ra = 14.4, rb = ring - bend;
        List<double[]> pts = new ArrayList<>();
        V d = new V(Math.sin(a), 0, Math.cos(a)), t = new V(Math.cos(a), 0, -Math.sin(a)).mul(turn);
        double step = 0.7;
        double deep = WATER - 9 - 0.8 * noise.u(i, 41, 3),
                wig = (noise.u(i, 42, 5) - 0.5) * 3,
                ph = noise.u(i, 43, 7) * 6.28;
        for (double u = ra; u < rb; u += step) {
            double k = (u - ra) / (rb - ra),
                    m =
                            wig * Math.sin(Math.PI * k)
                                    + 0.6 * Math.sin(ph + 9 * k) * Math.sin(Math.PI * k);
            pts.add(
                    pt(
                            d.mul(u).add(t.mul(m)),
                            KinematicRig.lerp(
                                    deep, WATER - 3.8, KinematicRig.ease((k - 0.5) / 0.5)),
                            KinematicRig.lerp(4.4, 4.6, k)));
        }
        {
            List<double[]> sp = new ArrayList<>();
            for (double[] q : pts)
                sp.add(new double[] {Math.hypot(q[0], q[2]), Math.atan2(q[0], q[2]), q[3]});
            spoke[i] = sp.toArray(new double[0][]);
        }
        V c = d.mul(rb).add(t.mul(bend));
        for (double f = 0; f < Math.PI / 2; f += step / bend) {
            V q = c.sub(t.mul(bend * Math.cos(f))).add(d.mul(bend * Math.sin(f)));
            pts.add(pt(q, KinematicRig.lerp(WATER - 3.8, WATER - 2.2, Math.sin(f)), 4.6));
        }
        double stepA = 2 * Math.PI / ARMS;
        double rho = Math.hypot(ring, bend),
                th0 = a + turn * Math.atan2(bend, ring),
                past = Math.atan2(bend, ring) + 0.1,
                th1 = a + turn * (stepA + past);
        double arc = Math.abs(th1 - th0) * rho, out = 8.2;
        for (double l = 0; l < arc; l += step) {
            double k = l / arc,
                    th = th0 + turn * l / rho,
                    side =
                            Math.abs(th - (a + turn * stepA))
                                    * Math.signum(turn * (th - (a + turn * stepA)));
            double w =
                    KinematicRig.ease(
                            (turn * (th - a) - (stepA - Math.atan2(bend, ring) - 0.3)) / 0.2);
            double rr = rho + out * w;
            V q = new V(Math.sin(th) * rr, 0, Math.cos(th) * rr);
            double dune = 0.9 * noise.fbm(q.x() * 0.12 + i * 7, 3.3, q.z() * 0.12, 2),
                    low = pass ? 5.5 : 1.8;
            pts.add(
                    pt(
                            q,
                            WATER - 2.2 + dune * (1 - w) - low * w,
                            4.6 * Math.pow(1 - 0.66 * k, 0.9)));
        }
        links(hub, "arm" + (i + 1), ARM, pts, false);
    }

    static final double WEB = WATER - 6.2;

    private void web(Part hub, int i) {
        double a = at[i] + KinematicRig.wrap(at[(i + 1) % ARMS] - at[i]) / 2,
                r1 = ring - 2.5,
                th = 1.8,
                s = scale;
        boolean hole = false;
        double r0 = hole ? 22 : 14.5;
        V dir = new V(Math.sin(a), 0, Math.cos(a)),
                j = dir.mul(14.5).add(new V(0, WEB - th / 2, 0));
        Part q = part("web" + (i + 1), hub, j, dir, 1.6, 0.4, 1.8, 0.05, false);
        q.rootLen = 0.4;
        q.rootR = 0.2;
        q.seat = 0.2;
        double mid = (r0 + r1) / 2;
        q.prims.add(
                Prim.form(
                        dir.mul(mid * s).add(new V(0, (WEB - th / 2) * s, 0)),
                        new V((r1 + 2) * s / 2 + 8 * s, (th + 2) * s, (r1 + 2) * s / 2 + 8 * s),
                        (x, y, z) -> {
                            double X = x / s,
                                    Y = y / s,
                                    Z = z / s,
                                    r = Math.hypot(X, Z),
                                    an = KinematicRig.wrap(Math.atan2(X, Z) - a);
                            double
                                    lo =
                                            KinematicRig.wrap(along(i, r) - a)
                                                    + (side(i, r) + 0.9) / Math.max(r, 1),
                                    hi =
                                            KinematicRig.wrap(along((i + 1) % ARMS, r) - a)
                                                    - (side((i + 1) % ARMS, r) + 0.9)
                                                            / Math.max(r, 1);
                            double wob = 0.5 * noise.fbm(X * 0.2, 4.4, Z * 0.2, 2);
                            double d =
                                    Math.max(
                                            Math.max(
                                                    Math.abs(Y - (WEB - th / 2)) - th / 2,
                                                    Math.max(lo - an, an - hi) * r),
                                            Math.max(r0 - r, r - (r1 + wob)));
                            return d * s;
                        }));
        lines.put(
                q.name,
                List.of(new double[] {dir.x() * mid, WEB - th / 2, dir.z() * mid, th, th / 2}));
    }

    private double along(int i, double r) {
        double[][] p = spoke[i];
        if (r <= p[0][0]) return p[0][1];
        for (int k = 1; k < p.length; k++)
            if (p[k][0] >= r) {
                double f = (r - p[k - 1][0]) / Math.max(1e-6, p[k][0] - p[k - 1][0]);
                return p[k - 1][1] + KinematicRig.wrap(p[k][1] - p[k - 1][1]) * f;
            }
        return p[p.length - 1][1];
    }

    private double side(int i, double r) {
        double[][] p = spoke[i];
        for (double[] q : p) if (q[0] >= r) return q[2];
        return p[p.length - 1][2];
    }

    private void club(Part hub, int d) {
        double a = at[d] + (d == 0 ? -0.06 : 0.06), ra = 11.5, rb = ring + 12;
        V dir = new V(Math.sin(a), 0, Math.cos(a));
        List<double[]> pts = new ArrayList<>();
        for (double u = ra; u < rb; u += 0.7) {
            double k = (u - ra) / (rb - ra);
            pts.add(pt(dir.mul(u), hubY - 8 - 3 * k, KinematicRig.lerp(2.8, 1.9, k)));
        }
        Part last = links(hub, "club_" + (d == 0 ? "l" : "r"), CLUB, pts, false);
        V e = dir.mul(rb);
        last.ell(new V(e.x(), hubY - 11, e.z()).add(dir.mul(2.2)), 3.3, 1.7, 3.3);
    }

    private static double[] pt(V p, double y, double rad) {
        return new double[] {p.x(), y, p.z(), rad, rad * 0.74};
    }

    private Part links(Part hub, String name, int n, List<double[]> pts, boolean props) {
        double[] len = new double[pts.size()];
        for (int k = 1; k < pts.size(); k++)
            len[k] =
                    len[k - 1]
                            + Math.hypot(
                                    Math.hypot(
                                            pts.get(k)[0] - pts.get(k - 1)[0],
                                            pts.get(k)[1] - pts.get(k - 1)[1]),
                                    pts.get(k)[2] - pts.get(k - 1)[2]);
        double total = len[pts.size() - 1];
        Part prev = hub;
        int k = 0;
        for (int j = 0; j < n; j++) {
            double from = total * j / n, to = total * (j + 1) / n;
            while (k < pts.size() - 1 && len[k + 1] <= from) k++;
            double[] a = pts.get(k);
            int e = k;
            while (e < pts.size() - 1 && len[e] < to) e++;
            double[] b = pts.get(e);
            V ja = new V(a[0], a[1], a[2]),
                    ax = new V(b[0] - a[0], b[1] - a[1], b[2] - a[2]).norm();
            Part q =
                    part(
                            name + "_" + (j + 1),
                            prev,
                            ja,
                            ax,
                            a[3] * 0.78,
                            0.5,
                            a[3] * 0.92,
                            0.1,
                            props);
            q.rootLen = 0.5;
            q.rootR = 0.25;
            q.seat = 0.3;
            List<double[]> mine = new ArrayList<>();
            for (int m = k; m <= Math.min(e + 1, pts.size() - 1); m++) {
                double[] c = pts.get(m);
                q.ell(new V(c[0], c[1], c[2]), c[3], c[4], c[3]);
                mine.add(c);
            }
            lines.put(q.name, mine);
            prev = q;
            k = e;
        }
        return prev;
    }

    double line() {
        return WATER * scale;
    }

    @Override
    public boolean land(Part q) {
        return q.parent == null || q.name.startsWith("arm") || q.name.startsWith("web");
    }

    public V[] chain(String name) {
        List<V> l = new ArrayList<>();
        Part last = null;
        for (Part q : parts)
            if (q.name.startsWith(name + "_")) {
                l.add(joint(q));
                last = q;
            }
        List<double[]> c = lines.get(last.name);
        double[] e = c.get(c.size() - 1);
        l.add(new V(e[0] * scale, e[1] * scale + yShift, e[2] * scale));
        return l.toArray(new V[0]);
    }

    public double thick(String link) {
        List<double[]> c = lines.get(link);
        return c == null ? 0 : c.get(0)[3] * scale;
    }

    public double front() {
        return eyeA;
    }

    public V eye(int i) {
        return new V(eyes[i].x() * scale, eyes[i].y() * scale + yShift, eyes[i].z() * scale);
    }

    double eyeR() {
        return 4.9 * scale;
    }

    public Map<Long, String> lids(double open) {
        Map<Long, String> out = new HashMap<>();
        if (open <= 0) return out;
        Part head = parts.get(0);
        double s = scale, ro = (1.2 + 2.6 * open) * s;
        for (int i = 0; i < 2; i++) {
            V e = eye(i);
            double fx = Math.sin(eyeA), fz = Math.cos(eyeA);
            for (long k : head.blocks.keySet()) {
                double x = kx(k) + 0.5 - e.x(), y = ky(k) + 0.5 - e.y(), z = kz(k) + 0.5 - e.z();
                if (y < -1.5 * s || Math.hypot(x, z) > eyeR() + s) continue;
                double across = x * fx + z * fz,
                        along = x * fz - z * fx,
                        el = Math.hypot(along / (ro * 1.25), across / ro);
                if (el < 1)
                    out.put(
                            k,
                            Math.abs(across) < (0.35 + 0.25 * open) * s
                                            && Math.abs(along) < ro * 0.95
                                    ? skin.eye.pick(0)
                                    : skin.iris.isEmpty()
                                            ? skin.band.pick(0.5)
                                            : skin.iris.pick(noise.u(kx(k), ky(k), kz(k))));
                else if (el < 1 + 1.3 * s / ro)
                    out.put(k, skin.band.pick(noise.u(kx(k), 3, kz(k))));
            }
        }
        return out;
    }

    @Override
    public double keel() {
        return yShift;
    }

    @Override
    public double afloat() {
        return line() + keel();
    }

    @Override
    public List<UndergroundChamber.Way> ways() {
        return List.of(new UndergroundChamber.Way("under its head", 0, -1, 0));
    }

    @Override
    String ledges() {
        return "up the sand of the ring, from a boat";
    }

    private int far;

    @Override
    public int reach() {
        if (far == 0)
            for (Part q : parts)
                for (long k : q.vox.keySet())
                    far = Math.max(far, (int) Math.hypot(kx(k), kz(k)) + 8);
        return far;
    }

    @Override
    boolean plain(Part q, int x, int y, int z) {
        if (q.parent == null)
            for (V e : eyes)
                if (Math.hypot((x + 0.5) / scale - e.x(), (z + 0.5) / scale - e.z()) < 5.5)
                    return true;
        return (y - yShift + 0.5) / scale > WATER - 7.5;
    }

    @Override
    boolean stands(Part q, int x, int y, int z) {
        return false;
    }

    private double grove(double x, double z) {
        return noise.fbm(x * 0.085 + 31, 4.5, z * 0.085, 2);
    }

    @Override
    String grows(Part q, int x, int y, int z, String plant) {
        return null;
    }

    @Override
    public double[] leans(int[] at) {
        double x = at[0] + 0.5,
                z = at[2] + 0.5,
                l = Math.max(1e-6, Math.hypot(x, z)),
                u = noise.u(at[0], 7, at[2]) * 6.2832;
        return new double[] {x / l + 0.2 * Math.sin(u), z / l + 0.2 * Math.cos(u)};
    }

    private double[] near(Part q, double x, double y, double z) {
        List<double[]> l = lines.get(q.name);
        if (l == null) return null;
        double[] best = null;
        double bd = 1e18;
        for (double[] c : l) {
            double dd = (c[0] - x) * (c[0] - x) + (c[1] - y) * (c[1] - y) + (c[2] - z) * (c[2] - z);
            if (dd < bd) {
                bd = dd;
                best = c;
            }
        }
        return best;
    }

    @Override
    String paint(Part q, byte layer, int bx, int by, int bz, double u) {
        double s = scale, x = (bx + 0.5) / s, y = (by - yShift + 0.5) / s, z = (bz + 0.5) / s;
        if (layer == CORE) return null;
        boolean dry = y > WATER - 0.5, wet = y > WATER - 1.8;
        if (q.name.equals("beak")) return "Rock_Basalt";
        if (q.name.startsWith("web")) return layer == SUB ? null : "Rock_Slate";
        if (q.name.equals("mantle")) {
            if (layer == SUB) return null;
            double sp = noise.fbm(x * 0.20, y * 0.20, z * 0.20, 2);
            return sp > 0.14 ? "Rock_Sandstone_Red" : sp > -0.15 ? "Rock_Volcanic" : "Rock_Basalt";
        }
        if (q.parent == null) {
            if (y < hubY - 5.5) return "Rock_Basalt";
            for (V e : eyes) {
                double ex = x - e.x(), ey = y - e.y(), ez = z - e.z();
                double h = Math.hypot(ex, ez),
                        across = Math.abs(ex * Math.sin(eyeA) + ez * Math.cos(eyeA));
                if (h < 4.9 && ey > -1.8)
                    return across < 0.65 && h < 4.4
                            ? "Rock_Basalt"
                            : h < 4.1 ? "Rock_Crystal_Yellow_Block" : "Rock_Sandstone_Red";
            }
            if (layer == SUB) return null;
            return noise.fbm(x * 0.22, y * 0.22, z * 0.22, 2) > 0.15
                    ? "Rock_Sandstone_Red"
                    : "Rock_Volcanic";
        }
        double[] c = near(q, x, y, z);
        if (c == null) return null;
        double up = (y - c[1]) / c[4];
        if (q.name.startsWith("club")) {
            if (q.name.endsWith("_" + CLUB) && up < 0.1 && noise.u(bx, by + 3, bz) < 0.22)
                return "Rock_Chalk";
            return up < -0.35 ? suckers(bx, by, bz, u) : "Rock_Sandstone_Red";
        }
        if (layer == SUB) return null;
        if (up < -0.35) return suckers(bx, by, bz, u);
        return noise.fbm(bx * 0.18, by * 0.18, bz * 0.18, 2) > 0.12
                ? "Rock_Sandstone_Red"
                : "Rock_Volcanic";
    }

    private String suckers(int bx, int by, int bz, double u) {
        double f = 0.42 / Math.max(1, scale * 0.8), n = noise.value(bx * f + 31, by * f, bz * f);
        return n > 0.25 ? "Rock_Chalk" : n > 0.10 ? "Rock_Sandstone" : "Rock_Volcanic";
    }
}
