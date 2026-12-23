package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.KrakenBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class KrakenStrike extends TitanAttack {
    private final KrakenBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d(), last = new Vector3d(), at0 = new Vector3d();
    @Nullable final KrakenBody.Chain use, also;
    private boolean off;
    private double fade = 1, env;
    private int told;
    public double pitch, roll, up, squeeze;

    public KrakenStrike(KrakenBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.pos);
        at0.set(at);
        use =
                switch (m.name) {
                    case "slam", "reef" -> k.armToward(at, null);
                    case "grab" -> k.grabber(at);
                    case "smash" -> k.clubToward(at);
                    default -> null;
                };
        also = m.name.equals("reef") && use != null ? k.armToward(at, use) : null;
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.9 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked) {
            strike.set(target);
            if (t >= move.lock) locked = true;
        }
        double f = KinematicRig.ease(fade), d = Math.PI / 180;
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0] * d;
        roll = f * b[2] * d;
        up = f * b[3] * s;
        env = f * KinematicRig.clamp(Math.min(t / 0.8, (move.end - t) / 1.0), 0, 1);
        squeeze =
                is("ink")
                        ? -f
                                * Math.toRadians(14)
                                * Math.sin(Math.PI * KinematicRig.clamp((t - 0.6) / 1.0, 0, 1))
                        : 0;
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "pour" -> {
                    if (use != null) k.waters.shows("pour", use.tip(), 1.1 * q);
                }
                case "slam" -> {
                    k.waters.shows("slam", new Vector3d(strike.x, k.line, strike.z), 2.2 * q);
                    k.onSlapImpact.run();
                }
                case "under" -> k.waters.shows("splash", grip(), 1.5 * q);
                case "ink" ->
                        k.waters.ink(
                                new Vector3d(k.hips().x, k.line - 2 * s, k.hips().z),
                                KrakenBody.n("inkBlocks", 22) * s,
                                KrakenBody.n("inkSeconds", 11) * q);
                case "whirl" ->
                        k.waters.whirl(
                                new Vector3d(k.pos.x, k.line, k.pos.z),
                                KrakenBody.n("whirlBlocks", 46) * s,
                                KrakenBody.n("whirlPush", 7.5) * q,
                                KrakenBody.n("whirlSeconds", 8) * q,
                                Math.signum(with("spin", 0.55)));
                case "reef" -> {
                    int n =
                            k.waters.reef(
                                    new Vector3d(strike),
                                    KrakenBody.n("reefReach", 5) * s,
                                    (int) (KrakenBody.n("reefBlocks", 26) * s * s));
                    k.log.accept("rakes the reef there: " + n + " blocks broken up");
                }
                default -> event.accept(what);
            }
        }
        if (grips() && holds()) {
            Vector3d g = grip();
            k.waters.drags(g, new Vector3d(g).sub(last).div(Math.max(dt, 1e-3)));
            last.set(g);
        }
    }

    public boolean turns() {
        return !is("whirl") && !is("ink") && t < move.lock + 0.3;
    }

    public double spins() {
        return is("whirl") && !off ? with("spin", 0.55) * env / q : 0;
    }

    public double sweep(int i) {
        return is("whirl") ? -0.28 * Math.signum(with("spin", 0.55)) * env : 0;
    }

    public double aims() {
        return (is("slam") || is("grab") || is("smash")) && use != null
                ? (use.club ? k.gap(use) : use.angle)
                : k.g.front();
    }

    public double parts(KrakenBody.Chain c) {
        if (!is("smash") || use == null || !use.club) return 0;
        KrakenBody.Chain o = k.over(use), b = k.beside(use);
        if (c != o && c != b) return 0;
        double w =
                KinematicRig.ease(
                                KinematicRig.clamp(
                                        Math.min(t / 0.9, (move.end - 0.4 - t) / 1.2), 0, 1))
                        * KinematicRig.ease(fade);
        return 0.3 * Math.signum(KinematicRig.wrap(c.angle - k.gap(use))) * w;
    }

    private Vector3d gapAt(double a, double r) {
        return new Vector3d(Math.sin(a) * r, surf() - 7 * s, Math.cos(a) * r);
    }

    private double surf() {
        return k.line - k.root.pos.y;
    }

    public void poses(double dt) {
        double f = KinematicRig.ease(fade);
        if (use == null) return;
        Vector3d tg = k.body(strike);
        if (is("slam")) {
            double upT = with("up", 1.5),
                    down = with("down", 2.05),
                    hit = with("hit", 2.3),
                    back = with("back", 3.6);
            double[] rear = {0, 0, 0.15, 0.55, 0.95, 1.2, 1.25, 0.95, 0.45, -0.05};
            Vector3d[] d = new Vector3d[use.n];
            for (int j = 0; j < use.n; j++) {
                double tt = t - 0.045 * j, w;
                if (tt < upT) w = KinematicRig.ease(tt / upT);
                else if (tt < down) w = 1;
                else if (tt < hit) w = 1 - Math.pow((tt - down) / (hit - down), 1.4);
                else w = 0;
                w *= f * with("arch", 1);
                Vector3d now = new Vector3d(use.p[j + 1]).sub(use.p[j]).normalize();
                double el = Math.asin(KinematicRig.clamp(now.y, -1, 1)),
                        az = Math.atan2(now.x, now.z);
                if (tt >= hit && tt < back) el -= 0.05 * f;
                el = KinematicRig.lerp(el, rear[Math.min(j, rear.length - 1)], w);
                d[j] =
                        new Vector3d(
                                Math.sin(az) * Math.cos(el),
                                Math.sin(el),
                                Math.cos(az) * Math.cos(el));
            }
            k.lay(use, d);
        } else if (is("grab")) {
            double out = use.club ? with("out", 0.8) : 0,
                    reach = with("reach", 1.8),
                    drops = with("drops", 6.4),
                    a = use.club ? k.gap(use) : use.angle,
                    hold = reach + 0.5;
            double ur = use.club ? 0.9 * use.length() : 26 * s;
            Vector3d
                    under =
                            new Vector3d(
                                    Math.sin(a) * ur,
                                    surf() - with("under", 9) * s,
                                    Math.cos(a) * ur),
                    top = new Vector3d(tg).add(0, 1.2 * s, 0);
            if (t < out)
                k.reach(use, gapAt(a, 0.97 * use.length()), f * KinematicRig.ease(t / out));
            else if (t < reach)
                k.reach(
                        use,
                        out > 0
                                ? gapAt(a, 0.97 * use.length())
                                        .lerp(top, KinematicRig.ease((t - out) / (reach - out)))
                                : top,
                        f * (out > 0 ? 1 : KinematicRig.ease(t / reach)));
            else if (t < hold) k.reach(use, tg, f);
            else if (t < drops)
                k.reach(use, new Vector3d(tg).lerp(under, KinematicRig.ease((t - hold) / 1.8)), f);
            else k.reach(use, under, f * (1 - KinematicRig.ease((t - drops) / (move.end - drops))));
        } else if (is("smash")) {
            double out = with("out", 0.9),
                    upT = with("up", 2.2),
                    down = with("down", 2.75),
                    hit = with("hit", 3.05),
                    back = with("back", 4.6),
                    a = k.gap(use),
                    L = use.length();
            double r = Math.min(0.92 * L, Math.max(0.72 * L, Math.hypot(tg.x, tg.z)));
            Vector3d deep = gapAt(a, 0.99 * L),
                    land = new Vector3d(Math.sin(a) * r, surf() + 0.4 * s, Math.cos(a) * r);
            k.reach(
                    use,
                    t < out
                            ? deep
                            : new Vector3d(deep)
                                    .lerp(
                                            land,
                                            KinematicRig.ease(
                                                    KinematicRig.clamp(
                                                            (t - out) / (hit - out), 0, 1))),
                    f * KinematicRig.ease(Math.min(1, t / out)));
            double[] rear = {0, 0, 0, 0.25, 0.75, 1.15, 1.3, 1.0, 0.45, 0};
            Vector3d[] d = new Vector3d[use.n];
            for (int j = 0; j < use.n; j++) {
                double tt = t - 0.05 * j, w;
                if (tt < out) w = 0;
                else if (tt < upT) w = KinematicRig.ease((tt - out) / (upT - out));
                else if (tt < down) w = 1;
                else if (tt < hit) w = 1 - Math.pow((tt - down) / (hit - down), 1.4);
                else w = 0;
                w *= f * with("arch", 1);
                Vector3d now = new Vector3d(use.p[j + 1]).sub(use.p[j]).normalize();
                double el = Math.asin(KinematicRig.clamp(now.y, -1, 1)),
                        az = Math.atan2(now.x, now.z);
                el = KinematicRig.lerp(el, rear[Math.min(j, rear.length - 1)], w);
                d[j] =
                        new Vector3d(
                                Math.sin(az) * Math.cos(el),
                                Math.sin(el),
                                Math.cos(az) * Math.cos(el));
            }
            k.lay(use, d);
        } else if (is("reef")) {
            double sweep = with("sweep", 2.1);
            Vector3d side = new Vector3d(tg.z, 0, -tg.x).normalize(4 * s),
                    in = new Vector3d(-tg.x, 0, -tg.z).normalize(10 * s);
            for (KrakenBody.Chain c : new KrakenBody.Chain[] {use, also}) {
                if (c == null) continue;
                double sd = Math.signum(new Vector3d(c.root).sub(tg).dot(side));
                if (sd == 0) sd = c == use ? 1 : -1;
                Vector3d p = new Vector3d(tg).fma(sd, side);
                if (t < sweep)
                    k.reach(
                            c,
                            new Vector3d(p).add(0, 5 * s * (1 - KinematicRig.ease(t / sweep)), 0),
                            f * KinematicRig.ease(t / sweep));
                else if (t < 3.4)
                    k.reach(c, new Vector3d(p).fma(KinematicRig.ease((t - sweep) / 1.3), in), f);
                else
                    k.reach(
                            c,
                            new Vector3d(p).add(in),
                            f * (1 - KinematicRig.ease((t - 3.4) / (move.end - 3.4))));
            }
        }
    }

    @Override
    public void abort() {
        off = true;
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    boolean secret() {
        return t < 0.3;
    }

    @Override
    public boolean striking() {
        return !off && t >= move.hitFrom && t <= move.hitTo && use != null;
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "slam" -> use == null || use.left() < use.n - 2;
            case "grab" -> use == null || use.left() < use.n - 2 || k.armsLeft() <= 4;
            case "smash" -> use == null || use.left() < use.n - 1;
            case "reef" -> use == null || use.left() < use.n - 2;
            default -> false;
        };
    }

    @Override
    public String with() {
        return use != null && use.club
                ? "hunting arm"
                : switch (move.name) {
                    case "slam", "grab", "reef" -> "arm";
                    case "ink" -> "ink";
                    default -> "body";
                };
    }

    @Override
    public boolean uses(String part) {
        return use != null && part.contains(use.name + "_")
                || also != null && part.contains(also.name + "_");
    }

    @Override
    public double reach(Vector3d p) {
        if (use == null) return 1e9;
        return switch (move.name) {
            case "slam" -> use.reach(p, 3) - 1.5 * s;
            case "smash" -> use.reach(p, use.n - 3) - 1.8 * s;
            case "grab" -> use.reach(p, use.n - 2) - 1.2 * s;
            case "reef" ->
                    Math.min(
                                    use.reach(p, use.n - 4),
                                    also == null ? 1e9 : also.reach(p, also.n - 4))
                            - 1.2 * s;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return use != null ? use.tip() : k.face();
    }

    @Override
    Vector3d lands() {
        return strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        if (is("reef")) return new Vector3d(strike).sub(k.pos).mul(1, 0, 1);
        if (is("slam") || is("smash")) return new Vector3d(strike).sub(k.pos).mul(1, 0, 1);
        return null;
    }

    @Override
    public Vector3d from() {
        return from.set(k.pos);
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean grips() {
        return is("grab") && !off && use != null && use.left() >= use.n - 2;
    }

    @Override
    boolean holds() {
        return grips() && t < with("drops", 6.4);
    }

    @Override
    boolean firm() {
        return k.hasClub();
    }

    @Override
    Vector3d grip() {
        return use == null ? k.face() : use.tip().sub(0, 0.5 * s, 0);
    }
}
