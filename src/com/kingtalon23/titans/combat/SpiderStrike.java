package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.CrawlerBody;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import java.util.List;

import javax.annotation.Nullable;

public final class SpiderStrike extends TitanAttack {
    private final CrawlerBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d(), way = new Vector3d();
    private final Vector3d[] start = new Vector3d[2];
    private final int[] legs = {-1, -1};
    private boolean off, waits;
    private double fade = 1, waited;
    private int told, peeled;
    private final double[] rest = new double[6];
    final int side;
    public double pitch, yaw, roll, up, ahead, aside, jaws;
    @Nullable public Vector3d pin;

    public SpiderStrike(CrawlerBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.pos);
        int d = k.beside(at) >= 0 ? 1 : -1;
        if (is("stab") && k.striker(d) < 0) d = -d;
        side = d;
        if (!m.reach.isEmpty()) legs[0] = k.striker(side);
        if (!m.other.isEmpty()) legs[1] = k.striker(-side);
        for (int i = 0; i < 2; i++) if (legs[i] >= 0) start[i] = k.frame(k.foot(legs[i]));
    }

    public int leg() {
        return legs[0];
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            pin = null;
            if ((fade -= dt / (0.5 * q)) <= 0) {
                done = true;
                return;
            }
        } else if (waits) {
            if ((waited += dt) > 0.1 && !k.flies() || waited > 5) {
                waits = false;
                t += dt / q;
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
        double f = KinematicRig.ease(fade), d = Math.PI / 180, keeps = Math.exp(-5 * dt / q);
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = -f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        pitch += rest[0] *= keeps;
        yaw += rest[1] *= keeps;
        roll += rest[2] *= keeps;
        up += rest[3] *= keeps;
        ahead += rest[4] *= keeps;
        aside += rest[5] *= keeps;
        jaws =
                move.jaws.isEmpty()
                        ? 0
                        : f * KinematicRig.clamp(KeyframedAttack.sample(move.jaws, t)[0], 0, 1);
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "hiss" -> k.shows.at("hiss", k.face(), q);
                case "stick" -> {
                    pin = legs[0] < 0 ? null : k.sticks(legs[0], strike);
                    if (pin != null) k.shows.at("stab", new Vector3d(pin), 0.6 * q);
                    else skips(with("free", t));
                }
                case "free" -> {
                    if (pin != null) k.shows.at("stab", new Vector3d(pin), 0.45 * q);
                    pin = null;
                }
                case "peel" -> {
                    peeled++;
                    k.shows.at("claw", k.foot(peels(peeled - 1)), q);
                }
                case "let" -> {
                    waits = true;
                    waited = 0;
                    k.dropsOn(strike, with("steers", 14) * q);
                }
                case "leap" -> {
                    way.set(strike).sub(k.pos);
                    if (k.leaps(strike)) {
                        waits = true;
                        waited = 0;
                        k.shows.at("claw", k.foot(0), q);
                    } else {
                        event.accept("no way there");
                        off = true;
                    }
                }
                case "snap" -> k.shows.at("snap", k.face(), q);
                default -> event.accept(what);
            }
        }
    }

    private void skips(double to) {
        if (to <= t || move.body.isEmpty()) return;
        double d = Math.PI / 180;
        double[] a = KeyframedAttack.sample(move.body, t),
                b = KeyframedAttack.sample(move.body, to);
        double[] by = {-d, d * side, d * side, s, s, s * side};
        for (int i = 0; i < 6; i++) rest[i] += (a[i] - b[i]) * by[i];
        t = to;
    }

    private int peels(int i) {
        List<Integer> l = k.standing8();
        return l.get(Math.min(Math.max(0, i), l.size() - 1));
    }

    public boolean claims(int leg) {
        if (off) return false;
        if (peeled > 0 && !waits && t < move.hitFrom) {
            List<Integer> l = k.standing8();
            for (int i = 0; i < Math.min(peeled, l.size() - 2); i++)
                if (l.get(i) == leg) return true;
            return false;
        }
        for (int i = 0; i < 2; i++)
            if (legs[i] == leg && leg >= 0) {
                List<MoveLibrary.Key> a = i == 0 ? move.reach : move.other;
                return t > a.get(0).t() && t < a.get(a.size() - 1).t();
            }
        return false;
    }

    public Vector3d foot(int leg) {
        for (int i = 0; i < 2; i++)
            if (legs[i] == leg) {
                List<MoveLibrary.Key> a = i == 0 ? move.reach : move.other;
                int n = 0;
                while (n < a.size() - 2 && t > a.get(n + 1).t()) n++;
                MoveLibrary.Key x = a.get(n), y = a.get(n + 1);
                double u = KinematicRig.clamp((t - x.t()) / (y.t() - x.t()), 0, 1);
                u =
                        y.how() == MoveLibrary.HIT
                                ? u * u
                                : y.how() == MoveLibrary.PASS ? u : KinematicRig.ease(u);
                return key(x, i).lerp(key(y, i), u);
            }
        Vector3d h = k.home(leg);
        return new Vector3d(
                h.x * 0.8, h.y + 0.62 * k.high() + Math.sin(6 * t + leg) * s, h.z * 0.8);
    }

    private Vector3d key(MoveLibrary.Key a, int i) {
        double[] v = a.v();
        int d = i == 0 ? side : -side;
        Vector3d o = new Vector3d(v[0] * d, v[1], v[2]).mul(s);
        return switch (a.space()) {
            case TARGET -> k.frame(strike).add(o);
            case START -> new Vector3d(start[i]).add(o);
            case HOME -> k.home(legs[i]).add(o);
            default -> o;
        };
    }

    @Override
    public void abort() {
        off = true;
        pin = null;
    }

    @Override
    public boolean aborted() {
        return off;
    }

    @Override
    public boolean striking() {
        return !off && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    public boolean lost(boolean holds) {
        return !move.reach.isEmpty() && is("stab") && !k.whole(legs[0])
                || is("pounce") && !waits && k.legs() < 5;
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "stab" -> (side > 0 ? "left" : "right") + " leg";
            case "bite" -> "fangs";
            case "web" -> "web";
            case "shed" -> "roof";
            default -> "body";
        };
    }

    @Override
    public boolean uses(String part) {
        return is("stab") && legs[0] >= 0 && part.contains(k.name(legs[0]));
    }

    @Override
    public double reach(Vector3d p) {
        return switch (move.name) {
            case "stab" ->
                    legs[0] < 0
                            ? 1e9
                            : CombatMoveSelector.toSegment(p, k.ankle(legs[0]), k.tip(legs[0]))
                                    + 0.8 * s;
            case "bite" -> p.distance(mouth()) + s;
            case "drop", "pounce" ->
                    Math.max(0, CombatMoveSelector.toSegment(p, k.mouth(), k.hips()) - 6 * s);
            default -> 1e9;
        };
    }

    private Vector3d mouth() {
        return k.mouth();
    }

    @Override
    public Vector3d tip() {
        return is("stab") && legs[0] >= 0 ? k.tip(legs[0]) : mouth();
    }

    @Override
    @Nullable
    Vector3d way() {
        return switch (move.name) {
            case "pounce" -> new Vector3d(way.x, 0, way.z);
            case "bite", "stab" -> {
                Vector3d a = k.ahead();
                yield new Vector3d(a.x, 0, a.z);
            }
            default -> null;
        };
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
    boolean shakes() {
        return with("shakes", 0) > 0;
    }
}
