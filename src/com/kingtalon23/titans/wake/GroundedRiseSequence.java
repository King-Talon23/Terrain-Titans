package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.BipedalFallRecovery;
import com.kingtalon23.titans.body.BipedalWalker;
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

public final class GroundedRiseSequence extends TitanRiseSequence {
    final BipedalWalker body;
    private final Vector3d rest;
    private final double standing;
    private final Map<Limb, Vector3d> asleep = new HashMap<>();
    private final double[] ahead = {0, 0};

    GroundedRiseSequence(TitanShape g) {
        this(g, hillHeight);
    }

    public GroundedRiseSequence(TitanShape g, double hill) {
        super(g);
        body = new BipedalWalker(g, bones::get, g.seed);
        int top = Integer.MIN_VALUE;
        for (Map.Entry<Long, Byte> e : g.parts.get(0).vox.entrySet())
            if (e.getValue() != TitanShape.COVER)
                top = Math.max(top, TitanShape.ky(e.getKey()) + 1);
        crest = top;
        level = top - (int) Math.round(hill * s);
        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z()).add(body.pelvis);
        standing = body.restHeight;
        for (Limb l : new Limb[] {body.legL, body.legR})
            asleep.put(l, shoulder(l).add(side(l) * 0.8 * s, -0.46 * l.len + l.soleY, 1.5 * s));
        for (Limb l : new Limb[] {body.armL, body.armR}) {
            Vector3d j = shoulder(l);
            asleep.put(l, new Vector3d(j.x - side(l) * s, j.y - 0.62 * l.len, j.z + 0.26 * l.len));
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
        boolean more = false;
        for (int i = 0; i < 2; i++)
            if (held.getOrDefault(i == 0 ? "leg_l_foot" : "leg_r_foot", 1.0) < 0.7) {
                ahead[i] += 2;
                more = true;
            }
        return more;
    }

    static double side(Limb l) {
        return Math.signum(l.upper.offset.x);
    }

    private Vector3d shoulder(Limb l) {
        return new Vector3d(rest).sub(body.pelvis).add(l.upper.offset);
    }

    private void hold(Limb l, Vector3d at, Quaterniond foot) {
        l.swinging = l.loose = l.reaching = false;
        l.contact = true;
        l.at.set(at);
        l.footRot.set(foot);
    }

    @Override
    void sleep() {
        body.root.rot.identity();
        body.root.pos.set(rest).sub(body.pelvis);
        for (Map.Entry<Limb, Vector3d> e : asleep.entrySet()) {
            hold(e.getKey(), e.getValue(), new Quaterniond());
            for (int i = 0; i < 12; i++) e.getKey().solve(new Quaterniond(), swivel(e.getKey()), 1);
        }
        body.head.local.identity().rotateX(Math.toRadians(TUCK));
        body.head.follow();
    }

    private static final double TUCK = 24;

    private static double swivel(Limb l) {
        return l.end != null ? 0 : side(l) * Math.toRadians(25);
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
                    double side =
                            KinematicRig.ease(u / 0.32) * (1 - KinematicRig.ease((u - 0.42) / 0.5));
                    p.set(
                            KinematicRig.lerp(p.x, b.x, h) + m.outX * side,
                            y,
                            KinematicRig.lerp(p.z, b.z, h) + m.outZ * side);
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

    private double rim(double xFrom, double xTo, double sd) {
        double z = -1e9;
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
                if (v.y < level + 0.5 && v.x * sd >= xFrom && v.x * sd <= xTo)
                    z = Math.max(z, v.z + 0.5);
            }
        }
        return z < -1e8 ? 0 : z;
    }

    @Override
    boolean rougher() {
        if (rough >= 2) return false;
        rough++;
        ahead[0] = ahead[1] = 0;
        return true;
    }

    private BipedalFallRecovery.Spot spot(Ground base, Limb l, double x, double z) {
        BipedalFallRecovery.Spot best = null;
        double cost = 1e9;
        for (double dz :
                rough == 0
                        ? new double[] {0, 1.5, 3, 4.5}
                        : new double[] {0, 1.5, 3, 4.5, -1.5, -3, 6, 7.5})
            for (double dx :
                    rough == 0
                            ? new double[] {0, 1.2, -1.2, 2.4}
                            : new double[] {0, 1.2, -1.2, 2.4, -2.4, 3.6, 4.8}) {
                BipedalFallRecovery.Spot p =
                        body.footing(base, l, x + side(l) * dx * s, z + dz * s, 0, level);
                if (Double.isNaN(p.y) || Math.abs(p.y - level) > (rough == 0 ? 5 : 7) * s) continue;
                double c =
                        Math.abs(dx) * 0.5
                                + dz * 0.4
                                + p.rough * 0.8 / s
                                + Math.abs(p.y - level) * 0.5 / s;
                if (c < cost) {
                    cost = c;
                    best = p;
                }
            }
        if (best == null && rough == 2) {
            best = new BipedalFallRecovery.Spot();
            double sum = 0;
            int n = 0;
            for (int i = 0; i < 9; i++) {
                double y = base.top(x + (i % 3 - 1) * 2 * s, z + (i / 3 - 1) * 2 * s, level);
                if (!Double.isNaN(y)) {
                    sum += y;
                    n++;
                }
            }
            best.x = x;
            best.z = z;
            best.rot = new Quaterniond();
            best.y =
                    KinematicRig.clamp(
                            n == 0 ? level - 3 * s : sum / n, level - 3 * s, level + 4 * s);
        }
        return best;
    }

    @Override
    Plan plan(Ground base) {
        Plan out = new Plan();
        Random r = new Random(g.seed * 6151 + 3);
        double c = k * seconds / 11, gy = level;
        boolean left = r.nextBoolean();
        Limb h1 = left ? body.armL : body.armR,
                h2 = left ? body.armR : body.armL,
                f1 = left ? body.legR : body.legL,
                f2 = left ? body.legL : body.legR;
        double sd = side(h1);

        double hipX = Math.abs(f1.upper.offset.x), shX = Math.abs(h1.upper.offset.x);
        double rimF =
                Math.max(rim(hipX - 5 * s, hipX + 5 * s, 1), rim(hipX - 5 * s, hipX + 5 * s, -1));
        Map<Limb, BipedalFallRecovery.Spot> at = new HashMap<>();
        for (Limb l : new Limb[] {h1, h2})
            at.put(
                    l,
                    spot(
                            base,
                            l,
                            side(l) * (shX + 1.5 * s),
                            Math.max(
                                    rim(shX - 6 * s, shX + 8 * s, side(l)) + 6.5 * s,
                                    0.62 * l.len)));
        at.put(
                f1,
                spot(
                        base,
                        f1,
                        side(f1) * hipX * 1.15,
                        rimF - f1.heel + (5.5 + ahead[f1 == body.legL ? 0 : 1]) * s));
        at.put(
                f2,
                spot(
                        base,
                        f2,
                        side(f2) * hipX * 1.15,
                        rimF - f2.heel + (4 + ahead[f2 == body.legL ? 0 : 1]) * s));
        for (Limb l : at.keySet())
            if (at.get(l) == null) {
                out.problem =
                        "no even ground in front of it for its "
                                + (l.end != null ? l.end : l.lower).name;
                return out;
            }
        for (Map.Entry<Limb, BipedalFallRecovery.Spot> e : at.entrySet())
            out.stands.put(
                    (e.getKey().end != null ? e.getKey().end : e.getKey().lower).name,
                    new Vector3d(e.getValue().x, e.getValue().y, e.getValue().z));
        BipedalFallRecovery.Spot pf1 = at.get(f1), pf2 = at.get(f2);
        double feetY = Math.min(pf1.y, pf2.y) + 0.35 * Math.abs(pf1.y - pf2.y),
                midZ =
                        (pf1.z + pf2.z) / 2
                                + body.pelvis.z
                                + g.joint(g.parts.get(0)).z()
                                - (f1.upper.offset.z
                                        + f1.a.z
                                        + f1.b.z
                                        + g.joint(g.parts.get(0)).z());

        Keys x = new Keys(),
                y = new Keys(),
                z = new Keys(),
                pitch = new Keys(),
                roll = new Keys(),
                twist = new Keys(),
                head = new Keys();
        double y0 = rest.y, z0 = rest.z, up = feetY + standing * 0.985;
        double[][] path = {
            {0, 0, y0, z0, 0, 0, 0},
            {2.3, 0, y0, z0, 0, 0, 0},
            {3.0, -1.0, y0 + 0.6 * s, z0, -2, -4, -7},
            {3.7, 1.6, y0 + 2.2 * s, z0 + 0.6 * s, 8, 4, 6},
            {4.4, 1.2, y0 + 3 * s, z0 + 0.6 * s, 9, 3, 7},
            {5.0, -0.6, y0 + 3.6 * s, z0 + s, 13, -2, -3},
            {6.3, 0, gy + 7.5 * s, z0 + 2.5 * s, 27, 0, 0},
            {7.1, 1.4, gy + 10 * s, Math.max(z0 + 5 * s, pf1.z - 9 * s), 30, 3, 5},
            {7.9, -1.6, gy + 10.5 * s, pf1.z - 4.5 * s, 28, -3, -4},
            {8.7, -1.2, gy + 11.5 * s, midZ - 2 * s, 24, -2, -2},
            {9.6, 0, up - 1.6 * s, midZ - 0.2 * s, 7, 0, 0},
            {10.1, 0, up, midZ, 0, 0, 0}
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
        double headUp = 9.7 * c, shake = 10.2 * c, end = 11.4 * c;
        head.key(0, TUCK);
        head.key(6.2 * c, TUCK);
        head.key(7.2 * c, TUCK - 6);
        head.key(headUp, 14);
        head.key(headUp + 0.9 * c, -9);
        head.key(end - 0.3 * c, -2);
        head.key(end, -2);
        int n = (int) Math.ceil(end * TPS) + 1;
        double soft = 0.5 * c;
        double[] px = x.curve(n, soft),
                py = y.curve(n, soft),
                pz = z.curve(n, soft),
                pp = pitch.curve(n, soft),
                pr = roll.curve(n, soft),
                pt = twist.curve(n, soft),
                ph = head.curve(n, 0.35 * c);
        double[] slamAt = {3.5 * c, 4.75 * c};
        for (int i = 0; i < n; i++) {
            double t = i / (double) TPS;
            double stir =
                    1.1
                            * Math.sqrt(s)
                            * (0.7 * KinematicRig.bump((t - 0.1 * c) / (0.95 * c))
                                    + KinematicRig.bump((t - 1.0 * c) / (1.05 * c))
                                    + 0.5 * KinematicRig.bump((t - 2.0 * c) / (0.7 * c)));
            py[i] += stir;
            for (double b : slamAt)
                py[i] -= 0.3 * s * KinematicRig.bump((t - b + 0.04 * c) / (0.5 * c));
            double
                    strain =
                            0.7 * KinematicRig.bump((t - 5.1 * c) / (1.9 * c))
                                    + KinematicRig.bump((t - 8.3 * c) / (1.6 * c)),
                    w = 2 * Math.PI / k;
            pr[i] += strain * 0.55 * (Math.sin(w * 5.3 * t) + 0.6 * Math.sin(w * 7.9 * t + 1));
            pp[i] += strain * 0.4 * Math.sin(w * 6.4 * t + 2);
            double e =
                    KinematicRig.ease((t - shake) / (0.25 * c))
                            * (1
                                    - KinematicRig.ease(
                                            (t - shake - 0.3 * c)
                                                    / (end - 0.1 * c - shake - 0.3 * c)));
            pt[i] += e * 6.5 * Math.sin(w * 2.1 * (t - shake));
            pr[i] += e * 3 * Math.sin(w * 2.1 * (t - shake) - 0.9);
        }

        Supplier<Quaterniond> flat = Quaterniond::new;
        Map<Limb, Track> tracks = new LinkedHashMap<>();
        for (Limb l : new Limb[] {f1, f2, h1, h2}) tracks.put(l, new Track(l, asleep.get(l)));
        double[] slam = {3.5 * c, 4.75 * c};
        int i0 = 0;
        for (Limb l : new Limb[] {h1, h2}) {
            BipedalFallRecovery.Spot p = at.get(l);
            double hit = slam[i0++];
            Track t = tracks.get(l);
            Move m =
                    t.move(
                            hit - 1.25 * c,
                            hit,
                            gy + 12 * s,
                            true,
                            () -> new Vector3d(p.x, p.y - 0.3 * s, p.z),
                            flat);
            m.upBy = 0.56;
            m.downFrom = 0.6;
            m.overFrom = 0.38;
            m.overTo = 0.95;
            m.outX = side(l) * 0.3 * l.len;
            m.outZ = 0.05 * l.len;
            double off = i0 == 1 ? 8.6 * c : 8.35 * c;
            t.move(
                    off,
                    off + 1.35 * c,
                    Double.NaN,
                    false,
                    () -> {
                        Vector3d d = new Vector3d(l.a).add(l.b).mul(0.985);
                        return new Quaterniond(body.root.rot)
                                .slerp(new Quaterniond(), 0.7)
                                .transform(d)
                                .add(
                                        body.root
                                                .rot
                                                .transform(new Vector3d(l.upper.offset))
                                                .add(body.root.pos));
                    },
                    flat);
        }
        for (Limb l : new Limb[] {f1, f2}) {
            BipedalFallRecovery.Spot p = at.get(l);
            Track t = tracks.get(l);
            double go = l == f1 ? 6.3 * c : 7.75 * c;
            t.move(
                    5.0 * c,
                    6.2 * c,
                    Double.NaN,
                    false,
                    () -> {
                        Vector3d hip =
                                body.root
                                        .rot
                                        .transform(new Vector3d(l.upper.offset))
                                        .add(body.root.pos);
                        double a = hip.z - 0.05 * l.len,
                                b = rimF - 0.95 * l.toe - 2.5 * s,
                                kz = 3 * s,
                                h = KinematicRig.clamp(0.5 + 0.5 * (b - a) / kz, 0, 1);
                        double z1 = KinematicRig.lerp(b, a, h) - kz * h * (1 - h),
                                dz = KinematicRig.clamp(hip.z - z1, 0, 0.8 * l.len),
                                dy = Math.sqrt(0.93 * 0.93 * l.len * l.len - dz * dz);
                        return new Vector3d(hip.x, hip.y - dy + l.soleY, z1);
                    },
                    () -> new Quaterniond().rotateX(Math.toRadians(20)));
            Move m =
                    t.move(
                            go,
                            go + (l == f1 ? 1.15 : 1.0) * c,
                            Math.max(p.y, gy) + 2.6 * s,
                            true,
                            () -> new Vector3d(p.x, p.y, p.z),
                            () -> p.rot);
            m.upBy = 0.55;
            m.overFrom = 0.25;
            m.overTo = 0.94;
            m.downFrom = 0.62;
            m.outX = side(l) * 0.36 * l.len;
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
                            lo = (weight ? 0.36 : 0.42) * l.len,
                            e = len > hi ? len - hi : len < lo ? len - lo : 0;
                    if (e == 0) continue;
                    if (weight) worst = Math.max(worst, Math.abs(e) / l.len);
                    d.mul(e / len * (weight ? 1 : 0.6));
                    dx[i] += d.x * 0.6;
                    dy[i] += d.y * 0.6;
                    dz[i] += d.z * 0.6;
                }
            }
            if (worst < 0.01) break;
            dx = smooth(dx, spread);
            dy = smooth(dy, spread);
            dz = smooth(dz, spread);
            for (int i = 0; i < n; i++) {
                ox[i] += dx[i] * 1.6;
                oy[i] += dy[i] * 1.6;
                oz[i] += dz[i] * 1.6;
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
                                    (l.end != null ? l.end : l.lower).name,
                                    local,
                                    (int) Math.ceil(from * TPS),
                                    (int) Math.floor(m.t0 * TPS),
                                    where));
                where = m.plant ? m.to.get() : null;
                from = m.t1;
            }
            if (where != null)
                out.plants.add(
                        new Plant(
                                (l.end != null ? l.end : l.lower).name,
                                local,
                                (int) Math.ceil(from * TPS),
                                n - 1,
                                where));
        }

        sleep();
        out.frames = new double[n][];
        double lag = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) TPS;
            place(px[i] + ox[i], py[i] + oy[i], pz[i] + oz[i], pp[i], pr[i], pt[i]);
            for (Track tr : tracks.values()) {
                tr.at(t, p, q);
                if (tr.carries(t) == 0) reachable(tr, t, p, q);
                hold(tr.limb, p, q);
                boolean arm = tr.limb.end == null;
                double free = arm ? KinematicRig.ease((t - tr.moves.get(1).t0) / (1.35 * c)) : 0;
                tr.limb.solve(new Quaterniond(), swivel(tr.limb) * (1 - free), 1.0 / TPS);
                if (tr.carries(t) > 0) out.stretch = Math.max(out.stretch, tr.limb.stretch);
            }
            lag += (pt[i] - lag) * (1 - Math.exp(-9.0 / k / TPS));
            body.head.local.rotationYXZ(
                    Math.toRadians(lag - pt[i]) * 1.3, Math.toRadians(ph[i]), 0);
            body.head.follow();
            out.frames[i] = write();
        }
        out.stirEnds = tick(1.3 * c);
        out.crackEnds = tick(2.5 * c);
        out.shakeAt = tick(shake);
        out.beats.add(new Beat("stir", tick(0.2 * c), new Vector3d(rest.x, gy, rest.z), 0.35));
        out.beats.add(new Beat("stir", tick(1.3 * c), new Vector3d(rest.x, gy, rest.z), 0.45));
        for (Limb l : new Limb[] {h1, h2}) {
            BipedalFallRecovery.Spot a = at.get(l);
            double hit = l == h1 ? slam[0] : slam[1];
            out.beats.add(
                    new Beat(
                            "burst",
                            tick(hit - 0.75 * c),
                            new Vector3d(asleep.get(l).x, gy, asleep.get(l).z),
                            0.6));
            out.beats.add(new Beat("slam", tick(hit - 0.05 * c), new Vector3d(a.x, a.y, a.z), 1));
        }
        out.beats.add(new Beat("push", tick(5.3 * c), new Vector3d(rest.x, gy, rest.z), 0.8));
        for (Limb l : new Limb[] {f1, f2}) {
            BipedalFallRecovery.Spot a = at.get(l);
            out.beats.add(
                    new Beat(
                            "step",
                            tick((l == f1 ? 7.4 : 8.7) * c),
                            new Vector3d(a.x, a.y, a.z),
                            0.8));
        }
        out.beats.add(
                new Beat("roar", tick(headUp + 0.45 * c), new Vector3d(0, up + 20 * s, midZ), 0.5));
        out.beats.add(new Beat("shake", out.shakeAt, new Vector3d(0, up + 15 * s, midZ), 0.4));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        if (out.stretch > 0.998 && rough < 2)
            out.problem =
                    String.format(
                            "the ground is too uneven to get up on (a limb is %.0f%% stretched)",
                            out.stretch * 100);
        return out;
    }

    private void reachable(Track tr, double t, Vector3d p, Quaterniond q) {
        Limb l = tr.limb;
        double w = 0;
        boolean hung = false;
        for (Move m : tr.moves) {
            if (t > m.t0)
                w =
                        Math.min(
                                hung ? 1 : KinematicRig.ease((t - m.t0) / (0.2 * (m.t1 - m.t0))),
                                m.plant
                                        ? KinematicRig.ease((m.t1 - t) / (0.2 * (m.t1 - m.t0)))
                                        : 1);
            hung = !m.plant;
        }
        Vector3d sole = l.end != null ? q.transform(new Vector3d(0, -l.soleY, 0)) : new Vector3d(),
                j = body.root.rot.transform(new Vector3d(l.upper.offset)).add(body.root.pos),
                d = new Vector3d(p).add(sole).sub(j);
        double r = d.length() / l.len;
        if (r <= 0.9) return;
        p.add(d.mul((0.9 + 0.09 * Math.tanh((r - 0.9) / 0.09)) / r - 1).mul(w));
    }

    private static int tick(double t) {
        return (int) Math.round(t * TPS);
    }

    private void place(double x, double y, double z, double pitch, double roll, double twist) {
        body.root.rot.rotationYXZ(
                Math.toRadians(twist), Math.toRadians(pitch), Math.toRadians(roll));
        body.root.pos.set(x, y, z).sub(body.root.rot.transform(new Vector3d(body.pelvis)));
    }

    private static final double[][] DIGS = {
        {17, -9, 14, 33}, {28, -9, 17, 25}, {32, -13, 17, 20}, {35, -15, 18, 14}, {36, -16, 33, 8}
    };

    public static double digs(double x, double z, double hill) {
        for (double[] q : DIGS)
            if (Math.abs(x) <= q[0] && z >= q[1] && z <= q[2])
                return q[3] - (hill - 13) * (q[3] >= 20 ? 1 : 0.3);
        return 0;
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(36 * s);
        return new Box(
                -a,
                level - (int) Math.ceil(35 * s),
                -(int) Math.ceil(30 * s),
                a,
                crest + (int) Math.ceil(26 * s),
                (int) Math.ceil(46 * s));
    }
}
