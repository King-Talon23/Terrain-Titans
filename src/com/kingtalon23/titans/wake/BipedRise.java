package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.ArchShape;
import com.kingtalon23.titans.shape.RedwoodShape;
import com.kingtalon23.titans.shape.RexShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

public final class BipedRise extends TitanRiseSequence {
    final BipedalWalker body;
    private final Vector3d rest;
    private final double standing;
    private final Map<Limb, Vector3d> asleep = new HashMap<>();
    private final Bone head, jaw;
    private final Bone[] tail = new Bone[4];
    private final Limb legL, legR, armL, armR;
    private final double bodyMaxZ, bodyHalfW;
    private final boolean proneSleep;
    private final double sleepPitchDeg;

    public BipedRise(TitanShape g, double hill) {
        super(g);
        body = (BipedalWalker) g.kind.live().of(g, bones::get, g.seed);
        head = bones.get("head");
        jaw = bones.get("jaw");
        for (int i = 0; i < 4; i++) tail[i] = bones.get("tail" + (i + 1));

        legL = body.legL;
        legR = body.legR;
        armL = body.armL;
        armR = body.armR;
        proneSleep = g instanceof RedwoodShape;
        sleepPitchDeg = proneSleep ? 76.0 : (g instanceof RexShape ? 10.0 : 0.0);

        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z());
        standing = rest.y;

        Quaterniond sq = new Quaterniond().rotateX(Math.toRadians(sleepPitchDeg));
        Vector3d tmp = new Vector3d();
        int top = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE, maxX = 0;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet()) {
            if (e.getValue() == TitanShape.COVER || e.getValue() == TitanShape.VINE) continue;
            long q = e.getKey();
            tmp.set(
                    TitanShape.kx(q) + 0.5 - rest.x,
                    TitanShape.ky(q) + 0.5 - rest.y,
                    TitanShape.kz(q) + 0.5 - rest.z);
            sq.transform(tmp).add(rest);
            top = Math.max(top, (int) Math.ceil(tmp.y));
            maxZ = Math.max(maxZ, (int) Math.ceil(tmp.z));
            maxX = Math.max(maxX, (int) Math.ceil(Math.abs(tmp.x)));
        }
        crest = top;
        bodyMaxZ = maxZ;
        bodyHalfW = maxX;

        double h = KinematicRig.clamp(Math.min(hill, Math.max(5.5, (crest / s) * 0.25)), 5.0, 9.5);
        level = crest - (int) Math.round(h * s);

        for (Limb l : new Limb[] {legL, legR}) {
            Vector3d sh = sleepShoulder(l);
            if (proneSleep) {
                asleep.put(
                        l,
                        new Vector3d(
                                sh.x + side(l) * 1.2 * s,
                                Math.min(sh.y - 0.55 * l.len, level - 8.0 * s),
                                sh.z - 0.35 * l.len));
            } else if (g instanceof RexShape) {
                asleep.put(
                        l,
                        new Vector3d(
                                sh.x + side(l) * 1.2 * s,
                                sh.y - 0.72 * l.len,
                                sh.z - 0.18 * l.len));
            } else {
                asleep.put(
                        l,
                        new Vector3d(
                                sh.x + side(l) * 1.0 * s,
                                sh.y - 0.48 * l.len,
                                sh.z + 0.28 * l.len));
            }
        }
        for (Limb l : new Limb[] {armL, armR}) {
            Vector3d sh = sleepShoulder(l);
            asleep.put(
                    l,
                    new Vector3d(
                            sh.x + side(l) * 0.8 * s,
                            Math.min(sh.y - 0.45 * l.len, level - 4.0 * s),
                            sh.z + 0.2 * l.len));
        }
        sleep();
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

    private Vector3d sleepShoulder(Limb l) {
        return new Quaterniond()
                .rotateX(Math.toRadians(sleepPitchDeg))
                .transform(new Vector3d(l.upper.offset))
                .add(rest);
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

    @Override
    void sleep() {
        body.root.rot.identity().rotateX(Math.toRadians(sleepPitchDeg));
        body.root.pos.set(rest);
        for (Map.Entry<Limb, Vector3d> e : asleep.entrySet()) {
            hold(e.getKey(), e.getValue(), new Quaterniond());
            for (int i = 0; i < 12; i++) e.getKey().solve(new Quaterniond(), 0, 1);
        }
        if (head != null) {
            if (g instanceof RexShape) head.local.identity().rotateX(Math.toRadians(62));
            else if (proneSleep) head.local.identity().rotateX(Math.toRadians(42));
            else head.local.identity();
        }
        if (jaw != null) jaw.local.identity();
        for (Bone tb : tail) if (tb != null) tb.local.identity().rotateX(Math.toRadians(-16));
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
        for (double dz : new double[] {0, 2, 4, -2, 6}) {
            for (double dx : new double[] {0, 1.5, -1.5, 3, -3}) {
                double sx = x + dx * s, sz = z + dz * s;
                double y = base.top(sx, sz, level);
                if (Double.isNaN(y) || Math.abs(y - level) > (rough == 0 ? 6 : 10) * s) continue;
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
        Random r = new Random(g.seed * 7919 + 37);
        double c = k * Math.max(7.6, seconds * 0.82) / 8.8, gy = level;
        boolean left = r.nextBoolean();
        Limb l1 = left ? legL : legR, l2 = left ? legR : legL;
        double sd = side(l1);

        double rimZ = frontRim();
        double padZ = g instanceof ArchShape ? 16.0 * s : (proneSleep ? 10.0 * s : 8.0 * s);
        double targetZ = Math.min(rimZ + padZ, shoulder(legL).z + 75 * s);
        double stepZ = Math.max(12 * s, targetZ - shoulder(legL).z);
        boolean twoPhase = stepZ > 24 * s;
        double midZ = stepZ * 0.52;

        Map<Limb, Vector3d> grab1 = new HashMap<>(),
                grabMid = new HashMap<>(),
                at = new HashMap<>();
        for (Limb l : new Limb[] {l1, l2}) {
            Vector3d sh = shoulder(l);
            double s1 =
                    twoPhase
                            ? Math.min(0.65 * l.len, stepZ * 0.35)
                            : Math.min(0.75 * l.len, stepZ * 0.55);
            Vector3d g1 = findSpot(base, sh.x + side(l) * 2.0 * s, sh.z + s1);
            g1.y += 0.5;
            grab1.put(l, g1);
            if (twoPhase) {
                Vector3d gm = findSpot(base, sh.x + side(l) * 1.5 * s, sh.z + midZ);
                gm.y += 0.5;
                grabMid.put(l, gm);
            }
            Vector3d fin = findSpot(base, sh.x, sh.z + stepZ);
            at.put(l, fin);
        }

        double gyFin = 0.5 * (at.get(legL).y + at.get(legR).y);
        double standY = gyFin + standing;
        double standZ = rest.z + stepZ;

        Track t1 = new Track(l1, asleep.get(l1)), t2 = new Track(l2, asleep.get(l2));
        t1.move(0.9 * c, 2.2 * c, gy + 5.5 * s, true, () -> grab1.get(l1), Quaterniond::new).outX =
                side(l1) * 3.0 * s;
        t2.move(1.8 * c, 3.1 * c, gy + 5.5 * s, true, () -> grab1.get(l2), Quaterniond::new).outX =
                side(l2) * 3.0 * s;

        double endStep;
        if (twoPhase) {
            t1.move(3.4 * c, 4.5 * c, gy + 6.0 * s, true, () -> grabMid.get(l1), Quaterniond::new)
                            .outX =
                    side(l1) * 2.0 * s;
            t2.move(4.2 * c, 5.3 * c, gy + 6.0 * s, true, () -> grabMid.get(l2), Quaterniond::new)
                            .outX =
                    side(l2) * 2.0 * s;
            t1.move(5.5 * c, 6.6 * c, gyFin + 6.0 * s, true, () -> at.get(l1), Quaterniond::new)
                            .outX =
                    side(l1) * 1.5 * s;
            t2.move(6.2 * c, 7.3 * c, gyFin + 6.0 * s, true, () -> at.get(l2), Quaterniond::new)
                            .outX =
                    side(l2) * 1.5 * s;
            endStep = 7.4 * c;
        } else {
            t1.move(4.0 * c, 5.3 * c, gyFin + 6.5 * s, true, () -> at.get(l1), Quaterniond::new)
                            .outX =
                    side(l1) * 1.8 * s;
            t2.move(4.9 * c, 6.2 * c, gyFin + 6.5 * s, true, () -> at.get(l2), Quaterniond::new)
                            .outX =
                    side(l2) * 1.8 * s;
            endStep = 6.4 * c;
        }
        double total = endStep + 2.3 * c;
        int N = Math.max(10, (int) Math.round(total * TPS));

        Keys kz = new Keys(), ky = new Keys(), kx = new Keys(), kp = new Keys(), kr = new Keys();
        kz.key(0, rest.z);
        kz.key(2.0 * c, rest.z + 1.5 * s);
        ky.key(0, rest.y);
        ky.key(1.4 * c, rest.y + 1.5 * s);
        ky.key(2.8 * c, gy + standing * 0.65);
        kp.key(0, Math.toRadians(sleepPitchDeg));
        kp.key(1.6 * c, Math.toRadians(sleepPitchDeg * 0.72));
        kx.key(0, 0);
        kx.key(1.2 * c, -sd * 1.5 * s);
        kx.key(2.4 * c, sd * 1.5 * s);
        kr.key(0, 0);
        kr.key(1.2 * c, -sd * 0.06);
        kr.key(2.4 * c, sd * 0.06);
        if (twoPhase) {
            kz.key(4.3 * c, rest.z + midZ * 0.85);
            kz.key(6.3 * c, standZ - 2.0 * s);
            ky.key(4.5 * c, gyFin + standing * 0.90);
            kp.key(4.0 * c, Math.toRadians(12));
        } else {
            kz.key(4.2 * c, rest.z + stepZ * 0.55);
            ky.key(4.4 * c, gyFin + standing * 0.92);
            kp.key(3.8 * c, Math.toRadians(10));
        }
        kz.key(endStep + 0.3 * c, standZ);
        kz.key(total, standZ);
        ky.key(endStep + 0.3 * c, standY);
        ky.key(total, standY);
        kx.key(endStep, 0);
        kx.key(total, 0);
        kp.key(endStep, 0);
        kp.key(total, 0);
        kr.key(endStep, 0);
        kr.key(total, 0);

        double[] pz = kz.curve(N, 0.75 * c), py = ky.curve(N, 0.75 * c), px = kx.curve(N, 0.65 * c);
        double[] pitch = kp.curve(N, 0.75 * c), roll = kr.curve(N, 0.65 * c);

        double shakeAt = endStep + 0.45 * c, shakeDur = 1.25 * c;
        out.shakeAt = (int) Math.round(shakeAt * TPS);
        for (int i = 0; i < N; i++) {
            double t = i / (double) TPS;
            if (t >= shakeAt && t <= shakeAt + shakeDur) {
                double u = (t - shakeAt) / shakeDur;
                double env = Math.sin(u * Math.PI);
                double sh = Math.sin(u * 3.5 * 2 * Math.PI) * env;
                roll[i] += sh * 0.10;
                px[i] += sh * 0.75 * s;
            }
        }

        for (Track tr : new Track[] {t1, t2}) {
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
                        new Plant(footName(l), local, (int) Math.ceil(from * TPS), N - 1, where));
        }

        sleep();
        out.frames = new double[N][];
        Vector3d fp = new Vector3d();
        Quaterniond fq = new Quaterniond();
        for (int i = 0; i < N; i++) {
            double t = i / (double) TPS;
            body.root.pos.set(px[i], py[i], pz[i]);
            body.root.rot.identity().rotateY(0).rotateX(pitch[i]).rotateZ(roll[i]);

            for (Track tr : new Track[] {t1, t2}) {
                tr.at(t, fp, fq);
                hold(tr.limb, fp, fq);
                for (int it = 0; it < 12; it++)
                    tr.limb.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
                if (tr.carries(t) > 0) out.stretch = Math.max(out.stretch, tr.limb.stretch);
            }
            double armU = KinematicRig.ease((t - 2.6 * c) / (2.8 * c));
            for (Limb al : new Limb[] {armL, armR}) {
                Vector3d aSleep = asleep.get(al);
                Vector3d aStand =
                        new Vector3d(al.upper.offset).add(0, -0.82 * al.len, 0.18 * al.len);
                body.root.rot.transform(aStand).add(body.root.pos);
                fp.set(aSleep).lerp(aStand, armU);
                hold(al, fp, new Quaterniond());
                for (int it = 0; it < 8; it++)
                    al.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
            }

            double headU = KinematicRig.ease((t - 2.8 * c) / (2.6 * c));
            if (head != null) {
                double hs = g instanceof RexShape ? 62 : (proneSleep ? 42 : 0);
                head.local.identity().rotateX(Math.toRadians(hs * (1.0 - headU)));
            }
            if (jaw != null) {
                double roar =
                        (t >= shakeAt && t <= shakeAt + shakeDur)
                                ? Math.sin(((t - shakeAt) / shakeDur) * Math.PI)
                                : 0;
                jaw.local.identity().rotateX(Math.toRadians(roar * 24));
            }
            double tailU = KinematicRig.ease((t - 2.2 * c) / (3.0 * c));
            for (Bone tb : tail)
                if (tb != null) tb.local.identity().rotateX(Math.toRadians(-16 * (1.0 - tailU)));

            for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
            out.frames[i] = write();
        }

        out.stirEnds = (int) Math.round(0.9 * c * TPS);
        out.crackEnds = (int) Math.round(1.7 * c * TPS);
        out.beats.add(new Beat("burst", (int) Math.round(1.0 * c * TPS), grab1.get(l1), 0.9));
        out.beats.add(new Beat("burst", (int) Math.round(2.0 * c * TPS), grab1.get(l2), 0.9));
        out.beats.add(
                new Beat(
                        "push",
                        (int) Math.round(3.4 * c * TPS),
                        new Vector3d(rest.x, gy, rest.z),
                        0.85));
        out.beats.add(new Beat("roar", out.shakeAt, new Vector3d(0, standY, standZ), 1.0));
        out.beats.add(new Beat("step", N - 2, new Vector3d(0, gyFin, standZ), 0.8));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        return out;
    }

    public static double digs(double x, double z, double hill) {
        double w = 24, back = 22, ahead = 28;
        if (Math.abs(x) > w || z < -back || z > ahead) return 0;
        double rx = x / w, rz = z < 0 ? z / back : z / ahead;
        double d = Math.hypot(rx, rz);
        return d >= 1 ? 0 : Math.max(0, (1 - d * d) * 28);
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(Math.max(30 * s, bodyHalfW + 22 * s));
        int down = (int) Math.ceil(Math.max(28 * s, standing + 12 * s));
        int upBox = (int) Math.ceil(Math.max(32 * s, g.height - crest + 20 * s));
        int back = (int) Math.ceil(Math.max(36 * s, 42 * s));
        int front = (int) Math.ceil(Math.max(84 * s, bodyMaxZ + 80 * s));
        return new Box(-a, level - down, -back, a, crest + upBox, front);
    }
}
