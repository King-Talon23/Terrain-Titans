package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SerpentBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class SnakeStrike extends TitanAttack {
    private final SerpentBody k;
    private final double s, q;
    private final Vector3d start = new Vector3d(), from = new Vector3d();
    private final double startPitch;
    public final int side;
    private boolean off, waits;
    private double fade = 1, waited;
    private int told;
    public double jaws;

    public SnakeStrike(SerpentBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        start.set(k.joints()[0]);
        from.set(start);
        Vector3d d = new Vector3d(k.joints()[0]).sub(k.joints()[1]);
        startPitch =
                Math.toDegrees(
                        Math.asin(KinematicRig.clamp(d.y / Math.max(1e-6, d.length()), -1, 1)));
        side = m.tail.isEmpty() ? k.beside(at) : k.tailBeside(at);
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public boolean rises() {
        return is("burst") || is("breach");
    }

    @Override
    boolean secret() {
        return rises() && waits && !off && !k.bursting();
    }

    public void tick(double dt) {
        if (off && (fade -= dt / (0.6 * q)) <= 0) {
            done = true;
            return;
        }
        if (!locked) strike.set(target);
        if (waits && !off) {
            waited += dt;
            if (is("squeeze")) {
                k.ringAt(strike);
                if (!locked && k.ringed() > 0.6) locked = true;
                if (k.ringed() >= 5.2) waits = false;
                else if (waited > 17 * q || k.ringed() == 0 && waited > 7 * q) {
                    event.accept("they got away from its coils");
                    abort();
                }
            } else {
                if (!locked) k.burstsAt(strike);
                if (k.holds()) locked = true;
                if (k.bursting()) {
                    locked = true;
                    if (k.breaks()) waits = false;
                } else if (waited > 19 * q) {
                    event.accept("cannot get under them");
                    k.surfaces();
                    abort();
                }
            }
        } else t += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked && t >= move.lock && !waits && move.lock < 90) locked = true;
        jaws =
                move.jaws.isEmpty()
                        ? 0
                        : KinematicRig.ease(fade)
                                * KinematicRig.clamp(
                                        KeyframedAttack.sample(move.jaws, t)[0], 0, 1.2);
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "hiss", "snap" -> k.shows.at(what, k.face(), 1.4 * q);
                case "ring" -> {
                    waits = true;
                    waited = 0;
                    k.rings(strike, side);
                }
                case "under" -> {
                    waits = true;
                    waited = 0;
                    k.dive(new Vector3d(strike));
                }
                case "dust" -> {
                    for (int i = 1; i < k.joints().length; i += 2)
                        k.shows.at("silt", k.joints()[i], 1.2 * q);
                }
                case "lands" -> k.shows.at("cloud", new Vector3d(strike).add(0, 0.5, 0), q);
                default -> event.accept(what);
            }
        }
    }

    public double front() {
        if (move.reach.isEmpty()) return 0;
        double a = move.reach.get(0).t(), b = move.reach.get(move.reach.size() - 1).t();
        return KinematicRig.ease(fade)
                * KinematicRig.ease((t - a) / 0.45)
                * KinematicRig.ease((b - t) / 0.6);
    }

    public Vector3d head(Vector3d base) {
        int n = 0;
        while (n < move.reach.size() - 2 && t > move.reach.get(n + 1).t()) n++;
        MoveLibrary.Key x = move.reach.get(n), y = move.reach.get(n + 1);
        double u = KinematicRig.clamp((t - x.t()) / (y.t() - x.t()), 0, 1);
        u =
                y.how() == MoveLibrary.HIT
                        ? u * u
                        : y.how() == MoveLibrary.PASS ? u : KinematicRig.ease(u);
        return key(x, base).lerp(key(y, base), u);
    }

    private Vector3d key(MoveLibrary.Key a, Vector3d base) {
        double[] v = a.v();
        Vector3d f = new Vector3d(strike).sub(base);
        f.y = 0;
        if (f.lengthSquared() < 1) f.set(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
        else f.normalize();
        Vector3d o =
                new Vector3d(f.z, 0, -f.x)
                        .mul(v[0] * side * s)
                        .add(new Vector3d(f).mul(v[2] * s))
                        .add(0, v[1] * s, 0);
        return switch (a.space()) {
            case TARGET -> o.add(strike);
            case START -> o.add(start);
            default -> o.add(base);
        };
    }

    public double pitch() {
        double[] b = KeyframedAttack.sample(move.body, t);
        double u = KinematicRig.ease(t / 0.35);
        return Math.toRadians(KinematicRig.lerp(startPitch, b[0], u));
    }

    public double lifts() {
        return KeyframedAttack.sample(move.body, t)[4];
    }

    public double[] wave() {
        if (move.body.isEmpty()) return new double[3];
        double[] b = KeyframedAttack.sample(move.body, t);
        double f = KinematicRig.ease(fade);
        return new double[] {f * Math.toRadians(b[2]), f * b[3] * s, f * b[5] * s};
    }

    public double ahead() {
        return !off && with("dash", 0) > 0 && t > with("dashFrom", 0) && t < with("dashTo", 0)
                ? with("dash", 0) * q
                : 0;
    }

    public double[] tail(double late) {
        double[] b = KeyframedAttack.sample(move.tail, Math.max(0, t - late));
        double f = KinematicRig.ease(fade);
        return new double[] {f * b[5], f * Math.toRadians(b[4]) * side, f * b[0] * s};
    }

    public double tight() {
        if (!is("squeeze") || waits || off) return 1;
        double a = with("closes", 0.3), b = with("closed", 1.1);
        return KinematicRig.lerp(1, with("to", 0.66), KinematicRig.ease((t - a) / (b - a)));
    }

    @Override
    public void abort() {
        if (!off) {
            off = true;
            if (rises()) k.gives();
            k.letsGo();
        }
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    public boolean striking() {
        return !off && !waits && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return !is("thrash") && k.cannot(move) != null;
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "bite" -> "jaws";
            case "tail" -> "tail";
            case "squeeze" -> "coils";
            case "burst", "breach" -> "head";
            default -> "body";
        };
    }

    @Override
    public boolean uses(String part) {
        return switch (move.name) {
            case "bite", "burst", "breach" ->
                    part.contains("head") || part.contains("jaw") || part.contains("neck");
            case "tail" -> part.contains("tail");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        Vector3d[] j = k.joints();
        return switch (move.name) {
            case "bite" -> Math.max(0, CombatMoveSelector.toSegment(p, j[0], j[1]) - k.jowl() * s);
            case "burst", "breach" ->
                    Math.max(
                            0,
                            Math.min(
                                            CombatMoveSelector.toSegment(p, j[0], j[1]),
                                            CombatMoveSelector.toSegment(p, j[1], j[2]))
                                    - 5 * s);
            case "squeeze" ->
                    Math.abs(p.y - strike.y) > 11 * s
                            ? 1e9
                            : Math.hypot(p.x - strike.x, p.z - strike.z) * 4.5 / with("inside", 10);
            case "tail" -> Math.max(0, k.near(p, k.pivot(), k.last()) - 3.5 * s);
            default -> Math.max(0, k.near(p, k.first(), k.last()) - 5.5 * s);
        };
    }

    @Override
    public Vector3d tip() {
        Vector3d[] j = k.joints();
        return new Vector3d(is("tail") ? j[k.last()] : j[k.first()]);
    }

    @Override
    @Nullable
    Vector3d way() {
        Vector3d[] j = k.joints();
        return switch (move.name) {
            case "bite" -> {
                Vector3d d = new Vector3d(j[0]).sub(j[Math.min(5, j.length - 1)]);
                yield new Vector3d(d.x, 0, d.z);
            }
            case "tail" -> {
                Vector3d d = new Vector3d(strike).sub(j[k.pivot()]);
                yield new Vector3d(d.z * side, 0, -d.x * side);
            }
            default -> null;
        };
    }

    @Override
    public Vector3d from() {
        return is("squeeze") ? from.set(strike) : from.set(k.closest(strike));
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean shakes() {
        return with("shakes", 0) > 0;
    }
}
