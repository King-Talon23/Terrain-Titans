package com.kingtalon23.titans.wake;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KinematicRig.Ground;
import com.kingtalon23.titans.body.KinematicRig.Limb;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.shape.MantisShape;
import com.kingtalon23.titans.shape.TitanShape;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class CrawlerRise extends TitanRiseSequence {
    final TitanBody body;
    private final Vector3d rest;
    private final double standing;
    private final List<Limb> walkLegs = new ArrayList<>();
    private final List<Limb> arms = new ArrayList<>();
    private final Map<Limb, Vector3d> asleep = new HashMap<>();
    private final List<Bone> headBones = new ArrayList<>();
    private final List<Bone> weaponBones = new ArrayList<>();
    private final double bodyMaxZ, bodyMinZ, bodyHalfW;

    public CrawlerRise(TitanShape g, double hill) {
        super(g);
        body = g.kind.live().of(g, bones::get, g.seed);

        for (Limb l : body.limbs()) {
            String nm = l.upper.name;
            if (nm.startsWith("leg_") || nm.startsWith("l_") || nm.startsWith("r_"))
                walkLegs.add(l);
            else arms.add(l);
        }
        if (walkLegs.isEmpty()) walkLegs.addAll(body.limbs());

        for (TitanShape.Part q : g.parts) {
            if (q.parent == null) continue;
            String nm = q.name;
            if (nm.equals("head")
                    || nm.equals("neck")
                    || nm.equals("front")
                    || nm.startsWith("thorax")) {
                headBones.add(bones.get(nm));
            } else if (nm.contains("claw")
                    || nm.contains("scythe")
                    || nm.contains("pincer")
                    || nm.contains("arm")
                    || nm.contains("fang")
                    || nm.contains("blade")
                    || nm.startsWith("eye_")) {
                boolean isIk = false;
                for (Limb a : arms)
                    if (a.upper.name.equals(nm)
                            || a.lower.name.equals(nm)
                            || (a.end != null && a.end.name.equals(nm))) isIk = true;
                if (!isIk) weaponBones.add(bones.get(nm));
            }
        }

        int top = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxX = 0;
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

        double h = KinematicRig.clamp(Math.min(hill, Math.max(4.5, (crest / s) * 0.34)), 4.0, 9.0);
        level = crest - (int) Math.round(h * s);

        TitanShape.V t = g.joint(g.parts.get(0));
        rest = new Vector3d(t.x(), t.y(), t.z());
        standing = rest.y;

        for (Limb l : walkLegs) {
            Vector3d sh = shoulder(l);
            double sx = Math.signum(sh.x == 0 ? 1 : sh.x);
            asleep.put(
                    l,
                    new Vector3d(
                            sh.x + sx * 0.35 * l.len,
                            Math.min(sh.y - 0.55 * l.len, level - 4.0 * s),
                            sh.z));
        }
        for (Limb l : arms) {
            Vector3d sh = shoulder(l);
            double sx = Math.signum(sh.x == 0 ? 1 : sh.x);
            asleep.put(
                    l,
                    new Vector3d(
                            sh.x + sx * 0.25 * l.len,
                            Math.min(sh.y - 0.65 * l.len, level - 6.0 * s),
                            sh.z + 0.15 * l.len));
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

    private Vector3d shoulder(Limb l) {
        Vector3d p = new Vector3d(l.upper.offset);
        Bone par = l.upper.parent;
        while (par != null && par != body.root) {
            p.add(par.offset);
            par = par.parent;
        }
        return p.add(rest);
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

    private double headFoldDeg(Bone b) {
        return (g instanceof MantisShape && b.name.equals("neck")) ? 88.0 : 34.0;
    }

    private double weaponFoldDeg(Bone b) {
        return b.name.startsWith("eye_") ? 85.0 : 58.0;
    }

    @Override
    void sleep() {
        body.root.rot.identity();
        body.root.pos.set(rest);
        for (Bone hb : headBones) hb.local.identity().rotateX(Math.toRadians(headFoldDeg(hb)));
        for (Bone wb : weaponBones) wb.local.identity().rotateX(Math.toRadians(weaponFoldDeg(wb)));
        for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
        for (Map.Entry<Limb, Vector3d> e : asleep.entrySet()) {
            hold(e.getKey(), e.getValue(), new Quaterniond());
            for (int i = 0; i < 10; i++) e.getKey().solve(new Quaterniond(), 0, 1);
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
                outX;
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
                            KinematicRig.lerp(p.z, b.z, h));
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
            for (double dx : new double[] {0, 1.5, -1.5, 3, -3}) {
                double sx = x + dx * s, sz = z + dz * s;
                double y = base.top(sx, sz, level);
                if (Double.isNaN(y) || Math.abs(y - level) > (rough == 0 ? 5 : 9) * s) continue;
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
        double c = k * Math.max(7.2, seconds * 0.78) / 8.8, gy = level;

        double rimZ = frontRim();
        double minLegZ = Double.POSITIVE_INFINITY;
        for (Limb l : walkLegs) minLegZ = Math.min(minLegZ, shoulder(l).z);
        if (!Double.isFinite(minLegZ)) minLegZ = rest.z;
        double padZ = bodyHalfW > 14 * s ? 12.0 * s : 7.5 * s;
        double crawlZ = Math.max(10 * s, Math.min(rimZ + padZ - minLegZ, 58 * s));
        boolean twoPhase = crawlZ > 22 * s;
        double midZ = crawlZ * 0.52;

        List<Track> tracks = new ArrayList<>();
        double gySum = 0;
        int idx = 0;
        for (Limb l : walkLegs) {
            Vector3d sh = shoulder(l);
            double sx = Math.signum(sh.x == 0 ? 1 : sh.x);
            double outW = sx * Math.max(3.0 * s, 0.48 * l.len);
            double s1Off =
                    twoPhase
                            ? Math.min(0.65 * l.len, crawlZ * 0.30)
                            : Math.min(0.70 * l.len, crawlZ * 0.55);
            Vector3d g1 = findSpot(base, sh.x + outW, sh.z + s1Off);
            Vector3d gm = twoPhase ? findSpot(base, sh.x + outW, sh.z + midZ) : null;
            Vector3d fin = findSpot(base, sh.x + outW * 0.9, sh.z + crawlZ);
            gySum += fin.y;

            double wave = (idx % 2) * 0.55 * c + (idx / 2) * 0.22 * c;
            Track tr = new Track(l, asleep.get(l));
            tr.move(
                                    (0.8 + wave * 0.7) * c,
                                    (1.9 + wave * 0.7) * c,
                                    gy + 5.0 * s,
                                    true,
                                    () -> g1,
                                    Quaterniond::new)
                            .outX =
                    sx * 2.5 * s;
            if (twoPhase) {
                tr.move(
                                        (3.2 + wave * 0.6) * c,
                                        (4.2 + wave * 0.6) * c,
                                        gy + 5.0 * s,
                                        true,
                                        () -> gm,
                                        Quaterniond::new)
                                .outX =
                        sx * 2.0 * s;
                tr.move(
                                        (5.0 + wave * 0.6) * c,
                                        (6.0 + wave * 0.6) * c,
                                        fin.y + 5.0 * s,
                                        true,
                                        () -> fin,
                                        Quaterniond::new)
                                .outX =
                        sx * 1.5 * s;
            } else {
                tr.move(
                                        (3.6 + wave * 0.6) * c,
                                        (4.8 + wave * 0.6) * c,
                                        fin.y + 5.0 * s,
                                        true,
                                        () -> fin,
                                        Quaterniond::new)
                                .outX =
                        sx * 1.8 * s;
            }
            tracks.add(tr);
            idx++;
        }

        double gyFin = walkLegs.isEmpty() ? gy : gySum / walkLegs.size();
        double standY = gyFin + standing;
        double standZ = rest.z + crawlZ;
        double endStep = (twoPhase ? 6.8 : 5.6) * c;
        double total = endStep + 2.2 * c;
        int N = Math.max(10, (int) Math.round(total * TPS));

        Keys kz = new Keys(), ky = new Keys(), kx = new Keys(), kp = new Keys(), kr = new Keys();
        kz.key(0, rest.z);
        kz.key(2.0 * c, rest.z + 2.0 * s);
        ky.key(0, rest.y);
        ky.key(1.6 * c, rest.y + 2.0 * s);
        ky.key(2.8 * c, gy + standing * 0.78);
        kp.key(0, 0);
        kp.key(2.2 * c, Math.toRadians(-10));
        kp.key(endStep, 0);
        kp.key(total, 0);
        kx.key(0, 0);
        kx.key(total, 0);
        kr.key(0, 0);
        kr.key(total, 0);
        if (twoPhase) {
            kz.key(4.2 * c, rest.z + midZ);
            ky.key(4.4 * c, gyFin + standing * 0.94);
        } else {
            kz.key(3.8 * c, rest.z + crawlZ * 0.6);
            ky.key(4.0 * c, gyFin + standing * 0.95);
        }
        kz.key(endStep + 0.2 * c, standZ);
        kz.key(total, standZ);
        ky.key(endStep + 0.2 * c, standY);
        ky.key(total, standY);

        double[] pz = kz.curve(N, 0.7 * c), py = ky.curve(N, 0.7 * c), px = kx.curve(N, 0.6 * c);
        double[] pitch = kp.curve(N, 0.7 * c), roll = kr.curve(N, 0.6 * c);

        double shakeAt = endStep + 0.4 * c, shakeDur = 1.2 * c;
        out.shakeAt = (int) Math.round(shakeAt * TPS);
        for (int i = 0; i < N; i++) {
            double t = i / (double) TPS;
            if (t >= shakeAt && t <= shakeAt + shakeDur) {
                double u = (t - shakeAt) / shakeDur;
                double sh = Math.sin(u * 4.0 * 2 * Math.PI) * Math.sin(u * Math.PI);
                roll[i] += sh * 0.12;
                px[i] += sh * 0.85 * s;
            }
        }

        for (Track tr : tracks) {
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
            body.root.rot.identity().rotateX(pitch[i]).rotateZ(roll[i]);

            double unfurl = KinematicRig.ease((t - 2.2 * c) / (2.4 * c));
            for (Bone hb : headBones)
                hb.local.identity().rotateX(Math.toRadians(headFoldDeg(hb) * (1.0 - unfurl)));
            for (Bone wb : weaponBones)
                wb.local.identity().rotateX(Math.toRadians(weaponFoldDeg(wb) * (1.0 - unfurl)));
            for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();

            for (Track tr : tracks) {
                tr.at(t, fp, fq);
                hold(tr.limb, fp, fq);
                for (int it = 0; it < 10; it++)
                    tr.limb.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
                if (tr.carries(t) > 0) out.stretch = Math.max(out.stretch, tr.limb.stretch);
            }
            for (Limb a : arms) {
                Vector3d aSleep = asleep.get(a);
                Vector3d aStand =
                        new Vector3d(a.upper.offset)
                                .add(
                                        Math.signum(a.upper.offset.x) * 0.25 * a.len,
                                        -0.35 * a.len,
                                        0.55 * a.len);
                body.root.rot.transform(aStand).add(body.root.pos);
                fp.set(aSleep).lerp(aStand, unfurl);
                hold(a, fp, new Quaterniond());
                for (int it = 0; it < 8; it++)
                    a.solve(new Quaterniond(body.root.rot), 0, 1.0 / TPS);
            }
            for (TitanShape.Part q : g.parts) if (q.parent != null) bones.get(q.name).follow();
            out.frames[i] = write();
        }

        out.stirEnds = (int) Math.round(0.8 * c * TPS);
        out.crackEnds = (int) Math.round(1.6 * c * TPS);
        out.beats.add(
                new Beat(
                        "burst",
                        (int) Math.round(1.0 * c * TPS),
                        new Vector3d(rest.x, gy, rest.z + 6 * s),
                        0.9));
        out.beats.add(
                new Beat(
                        "push",
                        (int) Math.round(2.8 * c * TPS),
                        new Vector3d(rest.x, gy, rest.z),
                        0.85));
        out.beats.add(new Beat("shake", out.shakeAt, new Vector3d(0, standY, standZ), 0.7));
        out.beats.sort((a, b) -> a.tick() - b.tick());
        return out;
    }

    public static double digs(double x, double z, double hill) {
        double w = 24, back = 20, ahead = 26;
        if (Math.abs(x) > w || z < -back || z > ahead) return 0;
        double d = Math.hypot(x / w, z < 0 ? z / back : z / ahead);
        return d >= 1 ? 0 : Math.max(0, (1 - d * d) * 24);
    }

    @Override
    Box box() {
        int a = (int) Math.ceil(Math.max(28 * s, bodyHalfW + 22 * s));
        int down = (int) Math.ceil(Math.max(24 * s, standing + 10 * s));
        int upBox = (int) Math.ceil(Math.max(24 * s, g.height - crest + 16 * s));
        int back = (int) Math.ceil(Math.max(28 * s, -bodyMinZ + 14 * s));
        int front = (int) Math.ceil(Math.max(76 * s, bodyMaxZ + 72 * s));
        return new Box(-a, level - down, -back, a, crest + upBox, front);
    }
}
