package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

public final class QuadRise extends TitanRiseSequence {
    final TitanBody body;
    private final Vector3d rest;
    private final double standing;
    private final Map<Limb, Vector3d> asleep = new HashMap<>();
    private final Bone neck, head, jaw;
    private final Limb fl, fr, bl, br;
    private final double bodyMaxZ, bodyMinZ, bodyHalfW;

    private static final double NECK_FOLD = 18;
    private static final double HEAD_FOLD = 14;
    private double solvedNeckSleep = NECK_FOLD;
    private double solvedHeadSleep = HEAD_FOLD;

    public QuadRise(TitanShape g, double hill) {
        super(g);
        body = g.kind.live().of(g, bones::get, g.seed);
        neck = bones.get("neck");
        head = bones.get("head");
        jaw = bones.get("jaw");

        List<Limb> all = new ArrayList<>(body.limbs());
        List<Limb> front = new ArrayList<>(), back = new ArrayList<>();
        for (Limb l : all) {
            if (l.upper.offset.z >= -0.01) front.add(l);
            else back.add(l);
        }
        if (front.size() < 2 || back.size() < 2) {
            all.sort((a, b) -> Double.compare(b.upper.offset.z, a.upper.offset.z));
            front = new ArrayList<>(all.subList(0, 2));
            back = new ArrayList<>(all.subList(2, 4));
        }
        front.sort((a, b) -> Double.compare(b.upper.offset.x, a.upper.offset.x));
        back.sort((a, b) -> Double.compare(b.upper.offset.x, a.upper.offset.x));
        fl = front.get(0);
        fr = front.get(1);
        bl = back.get(0);
        br = back.get(1);

        int top = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxX = 0;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet()) {
            if (e.getValue() == TitanShape.COVER || e.getValue() == TitanShape.VINE) continue;
            long q = e.getKey();
            top = Math.max(top, TitanShape.ky(q) + 1);
            maxZ = Math.max(maxZ, TitanShape.kz(q));
            minZ = Math.min(minZ, TitanShape.kz(q));
            maxX = Math.max(maxX, Math.abs(TitanShape.kx(q)));
        }
        crest = top;
        bodyMaxZ = maxZ;
        bodyMinZ = minZ;
        bodyHalfW = maxX;

        double h = KinematicRig.clamp(Math.min(hill, Math.max(5.5, (crest / s) * 0.34)), 4.5, 9.5);
        level = crest - (int) Math.round(h * s);

        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z());
        standing = rest.y;

        for (Limb l : new Limb[] {fl, fr}) {
            Vector3d sh = shoulder(l);
            asleep.put(
                    l,
                    new Vector3d(
                            sh.x + side(l) * 0.5 * s, sh.y - 0.55 * l.len, sh.z + 0.25 * l.len));
        }
        for (Limb l : new Limb[] {bl, br}) {
            Vector3d sh = shoulder(l);
            asleep.put(
                    l,
                    new Vector3d(
                            sh.x + side(l) * 0.5 * s, sh.y - 0.55 * l.len, sh.z - 0.12 * l.len));
        }
        solveHeadSleep();
        sleep();
    }

    private void solveHeadSleep() {
        List<TitanShape.Part> chain = new ArrayList<>();
        for (TitanShape.Part p : g.parts) {
            if (p.parent == null || p.name.startsWith("leg_") || p.name.startsWith("tail"))
                continue;
            chain.add(p);
        }
        if (chain.isEmpty()) return;
        double lo = 0.0, hi = 1.0;
        solvedNeckSleep = NECK_FOLD;
        solvedHeadSleep = HEAD_FOLD;
        if (maxChainY(chain) <= crest) return;
        for (int it = 0; it < 16; it++) {
            double mid = 0.5 * (lo + hi);
            solvedNeckSleep = KinematicRig.lerp(NECK_FOLD, 105.0, mid);
            solvedHeadSleep = KinematicRig.lerp(HEAD_FOLD, 82.0, mid);
            if (maxChainY(chain) <= crest) hi = mid;
            else lo = mid;
        }
        solvedNeckSleep = KinematicRig.lerp(NECK_FOLD, 105.0, hi);
        solvedHeadSleep = KinematicRig.lerp(HEAD_FOLD, 82.0, hi);
    }

    private double maxChainY(List<TitanShape.Part> chain) {
        sleep();
        double maxY = -1e9;
        Vector3d v = new Vector3d();
        for (TitanShape.Part p : chain) {
            Bone b = bones.get(p.name);
            if (b == null) continue;
            TitanShape.V j = g.joint(p);
            for (long q : p.vox.keySet()) {
                b.rot.transform(
                                v.set(
                                        TitanShape.kx(q) + 0.5 - j.x(),
                                        TitanShape.ky(q) + 0.5 - j.y(),
                                        TitanShape.kz(q) + 0.5 - j.z()))
                        .add(b.pos);
                if (v.y > maxY) maxY = v.y;
            }
        }
        return maxY;
    }

    @Override
    TitanBody body() {
        return body;
    }

    @Override
    Vector3d middle() {
        return rest;
    }

    @Override
    boolean needs(String part) {
        return part.startsWith("leg_");
    }

    @Override
    boolean elsewhere(Map<String, Double> held) {
        return false;
    }

    @Override
    boolean rougher() {
        if (rough >= 2) return false;
        rough++;
        return true;
    }

    private static double side(Limb l) {
        return Math.signum(l.upper.offset.x);
    }

    private Vector3d shoulder(Limb l) {
        return new Vector3d(rest).add(l.upper.offset);
    }

    private void hold(Limb l, Vector3d at, Quaterniond foot) {
        l.swinging = l.loose = l.reaching = false;
        l.contact = true;
        l.at.set(at);
        l.footRot.set(foot);
    }

    private static String footName(Limb l) {
        return (l.end != null ? l.end : l.lower).name;
    }

    private double neckSleep() {
        return solvedNeckSleep;
    }

    private double headSleep() {
        return solvedHeadSleep;
    }

    @Override
    void sleep() {
        body.root.rot.identity();
        body.root.pos.set(rest);
        for (Map.Entry<Limb, Vector3d> e : asleep.entrySet()) {
            hold(e.getKey(), e.getValue(), new Quaterniond());
            for (int i = 0; i < 12; i++) e.getKey().solve(new Quaterniond(), 0, 1);
        }
        if (neck != null) neck.local.identity().rotateX(Math.toRadians(neckSleep()));
        if (head != null) head.local.identity().rotateX(Math.toRadians(headSleep()));
        if (jaw != null) jaw.local.identity();
        for (int ti = 1; ti <= 4; ti++) {
            Bone tb = bones.get("trunk" + ti);
            if (tb != null) tb.local.identity();
        }
        for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
    }

    private static final class Move {
        double t0,
                t1,
                apex = Double.NaN,
                upBy = 0.5,
                overFrom = 0.25,
                overTo = 0.92,
                downFrom = 0.56,
                outX,
                outZ;
        Supplier<Vector3d> to;
        Supplier<Quaterniond> rot;
        boolean plant;
    }

    private static final class Track {
        final Limb limb;
        final Vector3d start;
        final List<Move> moves = new ArrayList<>();

        Track(Limb l, Vector3d start) {
            limb = l;
            this.start = start;
        }

        Move move(
                double t0,
                double t1,
                double apex,
                boolean plant,
                Supplier<Vector3d> to,
                Supplier<Quaterniond> rot) {
            Move m = new Move();
            m.t0 = t0;
            m.t1 = t1;
            m.apex = apex;
            m.plant = plant;
            m.to = to;
            m.rot = rot;
            moves.add(m);
            return m;
        }

        void at(double t, Vector3d p, Quaterniond q) {
            p.set(start);
            q.identity();
            for (Move m : moves) {
                if (t <= m.t0) break;
                double u = Math.min(1, (t - m.t0) / (m.t1 - m.t0));
                Vector3d b = m.to.get();
                if (Double.isNaN(m.apex)) p.lerp(b, KinematicRig.ease(u));
                else {
                    double h = KinematicRig.ease((u - m.overFrom) / (m.overTo - m.overFrom)),
                            top = Math.max(m.apex, Math.max(p.y, b.y));
                    double y =
                            u < (m.upBy + m.downFrom) / 2
                                    ? KinematicRig.lerp(p.y, top, KinematicRig.ease(u / m.upBy))
                                    : KinematicRig.lerp(
                                            top,
                                            b.y,
                                            KinematicRig.ease((u - m.downFrom) / (1 - m.downFrom)));
                    double sw =
                            KinematicRig.ease(u / 0.32) * (1 - KinematicRig.ease((u - 0.42) / 0.5));
                    p.set(
                            KinematicRig.lerp(p.x, b.x, h) + m.outX * sw,
                            y,
                            KinematicRig.lerp(p.z, b.z, h) + m.outZ * sw);
                }
                q.slerp(m.rot.get(), KinematicRig.ease(u));
            }
        }

        double carries(double t) {
            double c = 1;
            for (Move m : moves) {
                if (t <= m.t0) break;
                if (t >= m.t1) c = m.plant ? 1 : 0;
                else c = 0;
            }
            return c;
        }
    }

    private static final class Keys {
        final List<double[]> keys = new ArrayList<>();

        void key(double t, double v) {
            keys.add(new double[] {t, v});
        }

        double[] curve(int n, double soft) {
            double[] v = new double[n];
            int i = 0;
            for (int f = 0; f < n; f++) {
                double t = f / (double) TPS;
                while (i < keys.size() - 2 && t > keys.get(i + 1)[0]) i++;
                double[] a = keys.get(i), b = keys.get(Math.min(i + 1, keys.size() - 1));
                v[f] =
                        t <= a[0] || b == a
                                ? a[1]
                                : t >= b[0]
                                        ? b[1]
                                        : KinematicRig.lerp(a[1], b[1], (t - a[0]) / (b[0] - a[0]));
            }
            return smooth(v, (int) Math.round(soft * TPS / 2));
        }
    }

    private static double[] smooth(double[] v, int r) {
        int n = v.length;
        if (r < 1) return v;
        for (int pass = 0; pass < 3; pass++) {
            double[] o = new double[n];
            double sum = 0;
            for (int i = -r; i <= r; i++) sum += v[Math.max(0, Math.min(n - 1, i))];
            for (int i = 0; i < n; i++) {
                o[i] = sum / (2 * r + 1);
                sum += v[Math.min(n - 1, i + r + 1)] - v[Math.max(0, i - r)];
            }
            v = o;
        }
        return v;
    }

    private double frontRim() {
        double z = bodyMaxZ;
        Vector3d v = new Vector3d();
        sleep();
        for (TitanShape.Part q : g.parts) {
            Bone b = bones.get(q.name);
            TitanShape.V j = g.joint(q);
            for (Map.Entry<Long, Byte> e : q.vox.entrySet()) {
                if (e.getValue() == TitanShape.COVER || e.getValue() == TitanShape.VINE) continue;
                long c = e.getKey();
                b.rot.transform(
                                v.set(
                                        TitanShape.kx(c) + 0.5 - j.x(),
                                        TitanShape.ky(c) + 0.5 - j.y(),
                                        TitanShape.kz(c) + 0.5 - j.z()))
                        .add(b.pos);
                if (v.y < level + 0.5) z = Math.max(z, v.z + 0.5);
            }
        }
        return z;
    }

    private Vector3d findSpot(Ground base, double x, double z) {
        double bestY = Double.NaN, bestX = x, bestZ = z, bestCost = 1e9;
        for (double dz : new double[] {0, 1.5, 3, -1.5, 4.5}) {
            for (double dx : new double[] {0, 1.2, -1.2, 2.4, -2.4}) {
                double sx = x + dx * s, sz = z + dz * s;
                double y = base.top(sx, sz, level);
                if (Double.isNaN(y) || Math.abs(y - level) > (rough == 0 ? 5 : 8) * s) continue;
                double c = Math.abs(dx) * 0.5 + Math.abs(dz) * 0.35 + Math.abs(y - level) * 0.5 / s;
                if (c < bestCost) {
                    bestCost = c;
                    bestX = sx;
                    bestZ = sz;
                    bestY = y;
                }
            }
        }
        if (Double.isNaN(bestY)) bestY = level;
        return new Vector3d(bestX, bestY, bestZ);
    }

    @Override
    Plan plan(Ground base) {
        Plan out = new Plan();
        Random r = new Random(g.seed * 6151 + 23);
        double c = k * Math.max(7.2, seconds * 0.78) / 8.8, gy = level;
        boolean left = r.nextBoolean();
        Limb h1 = left ? fl : fr, h2 = left ? fr : fl;
        Limb f1 = left ? br : bl, f2 = left ? bl : br;
        double sd = side(h1);

        double rimZ = frontRim();
        double padZ =
                bones.containsKey("trunk1") ? 22.0 * s : bodyHalfW > 14 * s ? 14.0 * s : 7.5 * s;
        double hindZ = Math.min(rimZ + padZ, shoulder(bl).z + 72 * s);
        double crawlZ = Math.max(12 * s, hindZ - shoulder(bl).z);
        boolean twoPhase = crawlZ > 22 * s;
        double s1Off =
                twoPhase
                        ? Math.min(0.85 * fl.len, crawlZ * 0.28)
                        : Math.min(0.75 * fl.len, 7.0 * s);
        double step1Z = shoulder(fl).z + s1Off;
        double midStepZ = crawlZ * 0.56;

        Map<Limb, Vector3d> grab1 = new HashMap<>();
        Map<Limb, Vector3d> grabMid = new HashMap<>();
        Map<Limb, Vector3d> at = new HashMap<>();
        for (Limb l : new Limb[] {h1, h2}) {
            Vector3d sh = shoulder(l);
            double pad = footClearance(l);
            Vector3d g1 = findSpot(base, sh.x + side(l) * 2.8 * s, step1Z);
            g1.y += pad;
            grab1.put(l, g1);
            if (twoPhase) {
                Vector3d gm = findSpot(base, sh.x + side(l) * 2.8 * s, sh.z + midStepZ);
                gm.y += pad;
                grabMid.put(l, gm);
            }
            Vector3d pFin = findSpot(base, sh.x + side(l) * 0.6 * s, sh.z + crawlZ);
            pFin.y += pad;
            at.put(l, pFin);
        }
        for (Limb l : new Limb[] {f1, f2}) {
            double pad = footClearance(l);
            if (twoPhase) {
                Vector3d gm =
                        findSpot(base, shoulder(l).x + side(l) * 2.4 * s, shoulder(l).z + midStepZ);
                gm.y += pad;
                grabMid.put(l, gm);
            }
            Vector3d pFin =
                    findSpot(base, shoulder(l).x + side(l) * 0.6 * s, shoulder(l).z + crawlZ);
            pFin.y += pad;
            at.put(l, pFin);
        }
        for (Map.Entry<Limb, Vector3d> e : at.entrySet())
            out.stands.put(footName(e.getKey()), new Vector3d(e.getValue()));

        double feetY = (at.get(h1).y + at.get(h2).y + at.get(f1).y + at.get(f2).y) / 4.0;
        double y0 = rest.y, z0 = rest.z, up = feetY + standing;
        double midZ = z0 + crawlZ;
        double extra = twoPhase ? 1.4 : 0.0;

        Keys x = new Keys(),
                y = new Keys(),
                z = new Keys(),
                pitch = new Keys(),
                roll = new Keys(),
                twist = new Keys();
        Keys neckK = new Keys(), headK = new Keys(), jawK = new Keys(), trunkK = new Keys();
        boolean lowShell = bodyHalfW > 14 * s && standing < bodyHalfW * 1.1;
        double pScale = lowShell ? 0.35 : 1.0;
        double[][] path =
                twoPhase
                        ? new double[][] {
                            {0.0, 0.0, y0, z0, 0, 0, 0},
                            {1.3, 0.0, y0, z0, 0, 0, 0},
                            {
                                1.9,
                                -0.8,
                                KinematicRig.lerp(y0, up, 0.12),
                                z0 + 1.0 * s,
                                -6 * pScale,
                                -5,
                                -6
                            },
                            {
                                2.6,
                                1.2,
                                KinematicRig.lerp(y0, up, 0.26),
                                z0 + 2.5 * s,
                                -14 * pScale,
                                6,
                                5
                            },
                            {
                                3.4,
                                -1.0,
                                KinematicRig.lerp(y0, up, 0.44),
                                z0 + s1Off * 0.55,
                                -22 * pScale,
                                -6,
                                -5
                            },
                            {
                                4.4,
                                0.5,
                                KinematicRig.lerp(y0, up, 0.62),
                                z0 + s1Off,
                                -16 * pScale,
                                3,
                                2
                            },
                            {
                                5.5,
                                1.0,
                                KinematicRig.lerp(y0, up, 0.88),
                                z0 + midStepZ,
                                -8 * pScale,
                                4,
                                3
                            },
                            {
                                6.7,
                                -0.9,
                                up + (lowShell ? 2.0 * s : 0),
                                z0 + KinematicRig.lerp(midStepZ, crawlZ, 0.65),
                                -3 * pScale,
                                -4,
                                -3
                            },
                            {7.7, -0.4, up, midZ - 0.5 * s, -1 * pScale, -2, -1},
                            {8.4, 0.0, up, midZ, 0, 0, 0},
                        }
                        : new double[][] {
                            {0.0, 0.0, y0, z0, 0, 0, 0},
                            {1.3, 0.0, y0, z0, 0, 0, 0},
                            {1.9, -0.8, KinematicRig.lerp(y0, up, 0.12), z0 + 1.0 * s, -6, -5, -6},
                            {2.6, 1.2, KinematicRig.lerp(y0, up, 0.26), z0 + 2.5 * s, -14, 6, 5},
                            {3.4, -1.0, KinematicRig.lerp(y0, up, 0.44), z0 + 4.0 * s, -22, -6, -5},
                            {4.4, 0.4, KinematicRig.lerp(y0, up, 0.66), z0 + 7.5 * s, -14, 3, 2},
                            {
                                5.4,
                                1.0,
                                KinematicRig.lerp(y0, up, 0.92),
                                z0 + crawlZ * 0.65,
                                -6,
                                4,
                                3
                            },
                            {6.4, -0.8, up, midZ - 0.6 * s, -2, -3, -2},
                            {7.0, 0.0, up, midZ, 0, 0, 0},
                        };
        for (double[] q : path) {
            double t = q[0] * c;
            x.key(t, rest.x + q[1] * sd * s);
            y.key(t, q[2]);
            z.key(t, q[3]);
            pitch.key(t, q[4]);
            roll.key(t, -q[5] * sd);
            twist.key(t, q[6] * -sd);
        }

        double headStart =
                (bones.containsKey("antler_l") || bones.containsKey("horn_l") ? 1.05 : 1.5) * c;
        double headUp = (bones.containsKey("antler_l") ? 3.2 : 3.1) * c,
                shake = (7.3 + extra) * c,
                end = (8.4 + extra) * c;
        double ns = neckSleep(), hs = headSleep();
        neckK.key(0, ns);
        neckK.key(headStart, ns);
        neckK.key(headUp, -6);
        neckK.key((5.8 + extra) * c, -8);
        neckK.key(end, 0);
        headK.key(0, hs);
        headK.key(headStart + 0.15 * c, hs);
        headK.key(headUp + 0.25 * c, -6);
        headK.key((6.0 + extra) * c, -10);
        headK.key(end, 0);
        jawK.key(0, 0);
        jawK.key((6.4 + extra) * c, 0);
        jawK.key((6.85 + extra) * c, 24);
        jawK.key((7.4 + extra) * c, 0);
        jawK.key(end, 0);
        trunkK.key(0, 0);
        trunkK.key(1.8 * c, -18);
        trunkK.key((6.8 + extra) * c, -18);
        trunkK.key(end, 0);

        int n = (int) Math.ceil(end * TPS) + 1;
        double soft = 0.42 * c;
        double[] px = x.curve(n, soft), py = y.curve(n, soft), pz = z.curve(n, soft);
        double[] pp = pitch.curve(n, soft), pr = roll.curve(n, soft), pt = twist.curve(n, soft);
        double[] pn = neckK.curve(n, 0.3 * c),
                ph = headK.curve(n, 0.3 * c),
                pj = jawK.curve(n, 0.2 * c),
                ptr = trunkK.curve(n, 0.3 * c);

        double[] slamAt = {2.45 * c, 3.35 * c};
        for (int i = 0; i < n; i++) {
            double t = i / (double) TPS;
            for (double b : slamAt)
                py[i] -= 0.28 * s * KinematicRig.bump((t - b + 0.04 * c) / (0.4 * c));
            double strain = KinematicRig.bump((t - 3.5 * c) / (1.5 * c)), w = 2 * Math.PI / k;
            pr[i] += strain * 0.7 * Math.sin(w * 5.2 * t);
            double e =
                    KinematicRig.ease((t - shake) / (0.2 * c))
                            * (1
                                    - KinematicRig.ease(
                                            (t - shake - 0.25 * c)
                                                    / (end - 0.1 * c - shake - 0.25 * c)));
            pt[i] += e * 7.5 * Math.sin(w * 2.4 * (t - shake));
            pr[i] += e * 4.2 * Math.sin(w * 2.4 * (t - shake) - 0.8);
        }

        Supplier<Quaterniond> flat = Quaterniond::new;
        Map<Limb, Track> tracks = new LinkedHashMap<>();
        for (Limb l : new Limb[] {f1, f2, h1, h2}) tracks.put(l, new Track(l, asleep.get(l)));

        int i0 = 0;
        for (Limb l : new Limb[] {h1, h2}) {
            Vector3d g1 = grab1.get(l), pFin = at.get(l);
            double hit = slamAt[i0];
            Track t = tracks.get(l);
            Move m1 =
                    t.move(
                            hit - 1.0 * c,
                            hit,
                            Math.max(g1.y, gy) + 4.5 * s,
                            true,
                            () -> new Vector3d(g1),
                            flat);
            m1.upBy = 0.54;
            m1.downFrom = 0.60;
            m1.overFrom = 0.30;
            m1.overTo = 0.94;
            m1.outX = side(l) * 0.26 * l.len;
            if (twoPhase) {
                Vector3d gm = grabMid.get(l);
                double sm = (4.25 + i0 * 0.55) * c;
                Move mm =
                        t.move(
                                sm,
                                sm + 0.85 * c,
                                Math.max(gm.y, gy) + 3.4 * s,
                                true,
                                () -> new Vector3d(gm),
                                flat);
                mm.upBy = 0.50;
                mm.downFrom = 0.58;
                mm.overFrom = 0.20;
                mm.overTo = 0.92;
                mm.outX = side(l) * 0.18 * l.len;
                double s2 = (5.95 + i0 * 0.55) * c;
                Move m2 =
                        t.move(
                                s2,
                                s2 + 0.85 * c,
                                Math.max(pFin.y, gy) + 3.2 * s,
                                true,
                                () -> new Vector3d(pFin),
                                flat);
                m2.upBy = 0.50;
                m2.downFrom = 0.58;
                m2.overFrom = 0.20;
                m2.overTo = 0.92;
                m2.outX = side(l) * 0.16 * l.len;
            } else {
                double step2 = (4.25 + i0 * 0.55) * c;
                Move m2 =
                        t.move(
                                step2,
                                step2 + 0.85 * c,
                                Math.max(pFin.y, gy) + 3.2 * s,
                                true,
                                () -> new Vector3d(pFin),
                                flat);
                m2.upBy = 0.50;
                m2.downFrom = 0.58;
                m2.overFrom = 0.20;
                m2.overTo = 0.92;
                m2.outX = side(l) * 0.18 * l.len;
            }
            i0++;
        }
        for (Limb l : new Limb[] {f1, f2}) {
            Vector3d pFin = at.get(l);
            Track t = tracks.get(l);
            if (twoPhase) {
                Vector3d gm = grabMid.get(l);
                double go1 = (l == f1 ? 3.55 : 4.25) * c;
                Move m1 =
                        t.move(
                                go1,
                                go1 + 0.95 * c,
                                Math.max(gm.y, gy) + 4.8 * s,
                                true,
                                () -> new Vector3d(gm),
                                flat);
                m1.upBy = 0.38;
                m1.overFrom = 0.30;
                m1.overTo = 0.92;
                m1.downFrom = 0.66;
                m1.outX = side(l) * 0.28 * l.len;
                double go2 = (l == f1 ? 6.15 : 6.85) * c;
                Move m2 =
                        t.move(
                                go2,
                                go2 + 0.90 * c,
                                Math.max(pFin.y, gy) + 4.2 * s,
                                true,
                                () -> new Vector3d(pFin),
                                flat);
                m2.upBy = 0.42;
                m2.overFrom = 0.22;
                m2.overTo = 0.80;
                m2.downFrom = 0.72;
                m2.outX = side(l) * 0.20 * l.len;
            } else {
                double go = l == f1 ? 3.65 * c : 4.45 * c;
                Move m =
                        t.move(
                                go,
                                go + 1.05 * c,
                                Math.max(pFin.y, gy) + 4.8 * s,
                                true,
                                () -> new Vector3d(pFin),
                                flat);
                m.upBy = 0.38;
                m.overFrom = 0.30;
                m.overTo = 0.92;
                m.downFrom = 0.66;
                m.outX = side(l) * 0.28 * l.len;
            }
        }

        double[] ox = new double[n], oy = new double[n], oz = new double[n];
        Vector3d p = new Vector3d();
        Quaterniond q = new Quaterniond();
        int spread = Math.max(2, (int) Math.round(0.22 * c * TPS / 2));
        for (int pass = 0; pass < 60; pass++) {
            double[] dx = new double[n], dy = new double[n], dz = new double[n];
            double worst = 0;
            for (int i = 0; i < n; i++) {
                double t = i / (double) TPS;
                place(px[i] + ox[i], py[i] + oy[i], pz[i] + oz[i], pp[i], pr[i], pt[i]);
                for (Track tr : tracks.values()) {
                    Limb l = tr.limb;
                    boolean weight = tr.carries(t) > 0;
                    tr.at(t, p, q);
                    if (l.end != null) p.add(q.transform(new Vector3d(0, -l.soleY, 0)));
                    Vector3d
                            j =
                                    body.root
                                            .rot
                                            .transform(new Vector3d(l.upper.offset))
                                            .add(body.root.pos),
                            d = new Vector3d(p).sub(j);
                    double len = d.length(),
                            hi = (weight ? 0.955 : 0.985) * l.len,
                            lo = (weight ? 0.36 : 0.42) * l.len;
                    double e = len > hi ? len - hi : len < lo ? len - lo : 0;
                    if (e == 0) continue;
                    if (weight) worst = Math.max(worst, Math.abs(e) / l.len);
                    d.mul(e / len * (weight ? 1 : 0.6));
                    dx[i] += d.x * 0.25;
                    dy[i] += d.y * 0.25;
                    dz[i] += d.z * 0.25;
                }
            }
            if (worst < 0.01) break;
            dx = smooth(dx, spread);
            dy = smooth(dy, spread);
            dz = smooth(dz, spread);
            double lim = 12 * s;
            for (int i = 0; i < n; i++) {
                ox[i] = KinematicRig.clamp(ox[i] + dx[i], -lim, lim);
                oy[i] = KinematicRig.clamp(oy[i] + dy[i], -lim, lim);
                oz[i] = KinematicRig.clamp(oz[i] + dz[i], -lim, lim);
            }
        }

        for (Track tr : tracks.values()) {
            Limb l = tr.limb;
            Vector3d local = l.end != null ? new Vector3d(0, l.soleY, 0) : new Vector3d(l.b),
                    where = tr.start;
            double from = 0;
            for (Move m : tr.moves) {
                if (where != null)
                    out.plants.add(
                            new Plant(
                                    footName(l),
                                    local,
                                    (int) Math.ceil(from * TPS),
                                    (int) Math.floor(m.t0 * TPS),
                                    where));
                where = m.plant ? m.to.get() : null;
                from = m.t1;
            }
            if (where != null)
                out.plants.add(
                        new Plant(footName(l), local, (int) Math.ceil(from * TPS), n - 1, where));
        }

        sleep();
        out.frames = new double[n][];
        for (int i = 0; i < n; i++) {
            double t = i / (double) TPS;
            place(px[i] + ox[i], py[i] + oy[i], pz[i] + oz[i], pp[i], pr[i], pt[i]);
            for (Track tr : tracks.values()) {
                tr.at(t, p, q);
                hold(tr.limb, p, q);
                tr.limb.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
                if (tr.carries(t) > 0) out.stretch = Math.max(out.stretch, tr.limb.stretch);
            }
            if (neck != null) neck.local.identity().rotateX(Math.toRadians(pn[i]));
            if (head != null) head.local.identity().rotateX(Math.toRadians(ph[i]));
            if (jaw != null) jaw.local.identity().rotateX(Math.toRadians(pj[i]));
            for (int ti = 1; ti <= 4; ti++) {
                Bone tb = bones.get("trunk" + ti);
                if (tb != null) tb.local.identity().rotateX(Math.toRadians(ptr[i]));
            }
            for (TitanShape.Part part : g.parts)
                if (part.parent != null) bones.get(part.name).follow();
            out.frames[i] = write();
        }

        out.stirEnds = tick(0.9 * c);
        out.crackEnds = tick(1.7 * c);
        out.shakeAt = tick(shake);
        out.beats.add(new Beat("stir", tick(0.15 * c), new Vector3d(rest.x, gy, rest.z), 0.35));
        out.beats.add(new Beat("stir", tick(0.90 * c), new Vector3d(rest.x, gy, rest.z), 0.45));
        for (Limb l : new Limb[] {h1, h2}) {
            Vector3d a = grab1.get(l);
            double hit = l == h1 ? slamAt[0] : slamAt[1];
            out.beats.add(
                    new Beat(
                            "burst",
                            tick(hit - 0.55 * c),
                            new Vector3d(asleep.get(l).x, gy, asleep.get(l).z),
                            0.65));
            out.beats.add(
                    new Beat("slam", tick(hit - 0.04 * c), new Vector3d(a.x, a.y, a.z), 0.95));
        }
        out.beats.add(new Beat("push", tick(3.5 * c), new Vector3d(rest.x, gy, rest.z), 0.85));
        for (Limb l : new Limb[] {f1, f2}) {
            Vector3d a = at.get(l);
            out.beats.add(
                    new Beat(
                            "step",
                            tick((l == f1 ? 6.0 : 6.7) * c),
                            new Vector3d(a.x, a.y, a.z),
                            0.8));
        }
        out.beats.add(
                new Beat("roar", tick(6.7 * c), new Vector3d(0, up + 8 * s, midZ + 12 * s), 0.6));
        out.beats.add(new Beat("shake", out.shakeAt, new Vector3d(0, up + 6 * s, midZ), 0.45));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        return out;
    }

    private static int tick(double t) {
        return (int) Math.round(t * TPS);
    }

    private void place(double x, double y, double z, double pitch, double roll, double twist) {
        body.root.rot.rotationYXZ(
                Math.toRadians(twist), Math.toRadians(pitch), Math.toRadians(roll));
        body.root.pos.set(x, y, z);
    }

    public static double digs(double x, double z, double hill) {
        if (Math.abs(x) <= 22 && z >= -26 && z <= 36) return 22;
        return 0;
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(Math.max(26 * s, bodyHalfW + 18 * s));
        int down = (int) Math.ceil(Math.max(24 * s, standing + 8 * s));
        int upBox = (int) Math.ceil(Math.max(24 * s, g.height - crest + 16 * s));
        int back = (int) Math.ceil(Math.max(28 * s, -bodyMinZ + 12 * s));
        int front = (int) Math.ceil(Math.max(80 * s, bodyMaxZ + 78 * s));
        return new Box(-a, level - down, -back, a, crest + upBox, front);
    }
}
