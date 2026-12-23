package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.TortoiseWalker;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.annotation.Nullable;

public final class TortoiseStrike extends TitanAttack {
    private final TortoiseWalker k;
    private final double s, q;
    private final Random rng;
    private final Vector3d from = new Vector3d();
    private final List<Vector3d> spots = new ArrayList<>();
    private boolean off, chosen;
    private double fade = 1, nextSteam;
    private int told;
    final int side;
    public double pitch,
            yaw,
            roll,
            up,
            ahead,
            aside,
            headPitch,
            headYaw,
            neck,
            aim,
            front,
            draw,
            weight;

    public TortoiseStrike(TortoiseWalker k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        rng = new Random(Double.doubleToLongBits(k.clock()) ^ 0x7015E);
        target.set(at);
        strike.set(at);
        from.set(k.pos);
        side = k.frame(at).x >= 0 ? 1 : -1;
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.6 * q)) <= 0) {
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
            if (t >= move.lock) {
                locked = true;
                if (is("eruption")) choose();
            }
        }
        if (is("stamp") && !locked) strike.set(k.foreFeet()).add(k.ahead().mul(4 * s));
        double f = KinematicRig.ease(fade), d = Math.PI / 180;
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        draw = f * KinematicRig.clamp(b[6], 0, 1);
        headPitch = b[7] * d;
        headYaw = b[8] * d * side;
        if (!move.neck.isEmpty()) {
            double[] n = KeyframedAttack.sample(move.neck, t);
            neck = f * n[0] * d;
            aim = f * KinematicRig.clamp(n[4], 0, 1);
        }
        if (aim > 0.001) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            double ty = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.9, 0.9),
                    tp =
                            KinematicRig.clamp(
                                    -Math.atan2(o.y - 3 * s, Math.max(6 * s, Math.hypot(o.x, o.z))),
                                    -0.6,
                                    0.7);
            headYaw = KinematicRig.lerp(headYaw, ty, aim);
            headPitch = KinematicRig.lerp(headPitch, tp, aim);
        }
        front = move.legs.isEmpty() ? 0 : f * KeyframedAttack.sample(move.legs, t)[0];
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        if (is("steam") && !off && t >= move.hitFrom && t <= move.hitTo && (nextSteam -= dt) <= 0) {
            nextSteam = with("every", 0.18) * q;
            double
                    u =
                            KinematicRig.clamp(
                                    (t - move.hitFrom) / Math.max(0.1, move.hitTo - move.hitFrom),
                                    0,
                                    1),
                    far = (4 + u * (with("range", 26) - 4)) * s;
            Vector3d at = new Vector3d(k.facing()).mul(far).add(k.beak());
            at.y = Math.max(at.y, k.top(at.x, at.z) + 1);
            k.shows.at("steam", at, (0.8 + 0.6 * u) * q);
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "puffs" -> {
                    if (!chosen) choose();
                    for (Vector3d p : spots) k.shows.at("puff", p, 1.1 * q);
                    for (Vector3d p : vents()) k.shows.at("puff", p, 1.3 * q);
                    event.accept("rumble");
                }
                case "erupt" -> {
                    if (!chosen) choose();
                    for (Vector3d p : vents()) k.shows.at("geyser", p, 1.2 * q);
                    for (Vector3d p : spots) k.shows.at("geyser", p, q);
                    event.accept("rock");
                }
                case "hiss" -> k.shows.at("puff", k.beak(), 1.2 * q);
                case "scald" -> {
                    for (Vector3d p : vents()) k.shows.at("scald", p, 1.3 * q);
                }
                default -> event.accept(what);
            }
        }
    }

    private List<Vector3d> vents() {
        List<Vector3d> l = new ArrayList<>();
        l.add(k.vent());
        l.addAll(k.vents());
        return l;
    }

    private void choose() {
        chosen = true;
        spots.clear();
        int n = (int) with("spots", 3);
        double spread = with("spread", 11) * s;
        for (int i = 0; i < n; i++) {
            double a = rng.nextDouble() * 2 * Math.PI,
                    r = i == 0 ? 0 : spread * (0.5 + 0.5 * rng.nextDouble());
            double x = strike.x + Math.sin(a) * r, z = strike.z + Math.cos(a) * r;
            if (k.onBack(new Vector3d(x, strike.y, z))) continue;
            spots.add(new Vector3d(x, k.top(x, z), z));
        }
    }

    public double drive() {
        if (off || !is("death_roll")) return Double.NaN;
        return t >= 0.4 && t <= 1.65 ? with("speed", 22) * s / q : 0;
    }

    public boolean holdsFeet() {
        return !off && (is("stamp") || is("withdraw"));
    }

    public boolean turns() {
        return !off && !is("withdraw") && t < move.lock + 0.3;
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
        return !off && t >= move.hitFrom && t <= move.hitTo;
    }

    @Override
    boolean riders() {
        return is("eruption") || is("withdraw");
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "bite", "steam" -> !k.hasHead();
            case "stamp" -> k.legs() < 4;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "bite" -> "beak";
            case "death_roll" -> "crocodile jaws";
            case "steam" -> "steam";
            case "stamp" -> "fore feet";
            case "eruption" -> "geysers";
            case "withdraw" -> "scalding steam";
            default -> "shell";
        };
    }

    @Override
    public boolean uses(String part) {
        return switch (move.name) {
            case "bite", "steam", "death_roll" -> part.endsWith("head") || part.endsWith("neck");
            case "stamp" -> part.contains("leg_l1") || part.contains("leg_r1");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "bite" -> p.distance(k.beak()) - with("beak", 2.5) * s;
            case "death_roll" ->
                    Math.min(p.distance(k.beak()), p.distance(k.pos)) - with("beak", 6.5) * s;
            case "stamp" ->
                    Math.hypot(p.x - strike.x, p.z - strike.z)
                            - with("wide", 7) * s
                            + Math.max(0, Math.abs(p.y - strike.y) - 3);
            case "steam" -> {
                Vector3d m = k.beak(), f = k.facing(), o = new Vector3d(p).sub(m);
                double along = o.x * f.x + o.z * f.z,
                        range = with("range", 26) * s,
                        u =
                                KinematicRig.clamp(
                                        (t - move.hitFrom)
                                                / Math.max(0.1, move.hitTo - move.hitFrom),
                                        0,
                                        1);
                double reached = (4 + u * (with("range", 26) - 4)) * s,
                        wide = 2 * s + Math.max(0, along) * with("cone", 0.35);
                double aside = Math.sqrt(Math.max(0, o.lengthSquared() - along * along));
                double out =
                        Math.max(
                                Math.max(aside - wide, -along),
                                Math.max(
                                        along - Math.min(range, reached),
                                        Math.abs(o.y) - wide - 2));
                yield out + hit;
            }
            case "eruption" -> {
                double best = 1e9, col = with("column", 3) * s, high = with("high", 14) * s;
                for (Vector3d v : spots) {
                    double dd =
                            Math.hypot(p.x - v.x, p.z - v.z)
                                    - col
                                    + Math.max(0, Math.max(v.y - 2 - p.y, p.y - v.y - high));
                    if (dd < best) {
                        best = dd;
                        from.set(v);
                    }
                }
                for (Vector3d v : vents()) {
                    double dd =
                            Math.hypot(p.x - v.x, p.z - v.z)
                                    - col
                                    + Math.max(0, Math.max(v.y - 3 - p.y, p.y - v.y - high));
                    if (dd < best) {
                        best = dd;
                        from.set(v);
                    }
                }
                yield best + hit;
            }
            case "withdraw" -> k.onBack(p) && draw > 0.4 ? 0 : 1e9;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "stamp" -> k.foreFeet();
            case "bite", "steam" -> k.beak();
            default -> k.vent();
        };
    }

    @Override
    Vector3d lands() {
        return is("stamp") ? k.foreFeet() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        return switch (move.name) {
            case "bite", "steam", "stamp" -> k.ahead();
            default -> null;
        };
    }

    @Override
    public Vector3d from() {
        if (is("withdraw")) from.set(k.pos);
        else if (!is("eruption")) from.set(k.pos);
        return from;
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }
}
