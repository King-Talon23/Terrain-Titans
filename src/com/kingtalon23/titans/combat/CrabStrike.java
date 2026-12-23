package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.ScuttlerBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class CrabStrike extends TitanAttack {
    private final ScuttlerBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d();
    private boolean off;
    private double fade = 1;
    private int told;
    public final int side;
    public double pitch, yaw, roll, up, ahead, aside;
    public final double[] arm = new double[5], other = new double[5];
    public double weight;
    private final java.util.List<double[]> shots = new java.util.ArrayList<>();
    private double smokeAt;
    private boolean charged, stopped;

    public CrabStrike(ScuttlerBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.pos);
        int d = k.leftness(at) >= 0 ? 1 : -1;
        if (!k.claw(d) && k.claw(-d)) d = -d;
        if (is("pinch") && !k.pincer(d) && k.pincer(-d)) d = -d;
        side = d;
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.5 * q)) <= 0) {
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
        pitch = -f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        claw(move.arm, arm);
        claw(move.other, other);
        weight = f * KinematicRig.clamp(Math.min(t / 0.15, (move.end - t) / 0.25), 0, 1);
        if (is("broadside") && !off) broadside();
        if (is("ram") && !off) ram();
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "click" -> k.shows.at("snap", k.clawTip(side), q);
                case "hiss" -> k.shows.at("hiss", k.face(), q);
                case "charge" -> k.shows.at("charge", k.face(), q);
                case "slam" -> {
                    Vector3d p = new Vector3d(k.middle().x, k.groundY(), k.middle().z);
                    strike.set(p);
                    k.shows.at("slam", p, q);
                    event.accept("impact");
                }
                case "skid" -> {
                    Vector3d bw = k.bow(2);
                    k.shows.at("push", new Vector3d(bw.x, k.groundY(), bw.z), q);
                }
                default -> event.accept(what);
            }
        }
    }

    private void broadside() {
        double open = with("open", 0.15), fire = with("fire", 1.25);
        if (t > open + 0.2 && t < fire && (smokeAt -= 1.0 / 30) <= 0) {
            smokeAt = with("smokeEvery", 0.2);
            for (int i = 0; i < k.guns(); i++)
                if (k.gunSide(i) > 0 && k.gunOn(i)) k.shows.at("portsmoke", k.muzzle(i), q);
        }
        if (t >= fire && shots.isEmpty()) {
            java.util.Random r =
                    new java.util.Random(
                            Double.doubleToLongBits(strike.x) ^ Double.doubleToLongBits(strike.z));
            Vector3d across = new Vector3d(k.bowWay());
            int n = 0;
            for (int round = 0; round < (int) with("rounds", 2); round++)
                for (int i = 0; i < k.guns(); i++) {
                    if (k.gunSide(i) <= 0 || !k.gunOn(i)) continue;
                    double sp = with("spread", 5) * s,
                            a = (r.nextDouble() - 0.5) * 2 * sp,
                            b = (r.nextDouble() - 0.5) * sp;
                    Vector3d m = k.muzzle(i), at = new Vector3d(strike).fma(a, across);
                    Vector3d out = new Vector3d(at).sub(m);
                    out.y = 0;
                    if (out.lengthSquared() > 1e-4) at.fma(b, out.normalize());
                    shots.add(
                            new double[] {
                                fire + n++ * with("stagger", 0.14), i, at.x, strike.y, at.z, 0
                            });
                }
        }
        for (double[] sh : shots) {
            if (sh[5] == 0 && t >= sh[0]) {
                sh[5] = 1;
                k.shows.at("cannon", k.muzzle((int) sh[1]), q);
            }
            if (sh[5] == 1 && t >= sh[0] + with("flight", 0.3)) {
                sh[5] = 2;
                k.shows.at("impact", new Vector3d(sh[2], sh[3] + 0.5, sh[4]), q);
            }
        }
    }

    private void ram() {
        if (!charged && t >= with("charge", 0.9)) {
            charged = true;
            Vector3d to = new Vector3d(strike).sub(k.pos);
            to.y = 0;
            if (to.lengthSquared() < 1e-4) to.set(k.bowWay());
            to.normalize(with("past", 12) * s).add(strike);
            k.go(to.x, Double.NaN, to.z, 0, 0);
            k.sprint = true;
        }
        if (charged && !stopped)
            k.ramming =
                    KinematicRig.clamp(
                            Math.min(
                                    (t - with("charge", 0.9)) / 0.35,
                                    (with("stop", 2.4) - t) / 0.45),
                            0,
                            1);
        if (charged && !stopped && t >= with("stop", 2.4)) {
            stopped = true;
            k.ramming = 0;
            k.halt();
        }
    }

    public double ports(int side) {
        if (!is("broadside") || side <= 0 || off) return 0;
        return t >= with("open", 0.15) && t < with("shut", 2.9) ? 1 : 0;
    }

    public boolean hunkered() {
        return is("hunker") && !off && t >= with("down", 0.5) && t < with("rise", 5.2);
    }

    private void claw(java.util.List<MoveLibrary.Key> keys, double[] into) {
        if (keys.isEmpty()) {
            java.util.Arrays.fill(into, 0);
            return;
        }
        double[] v = KeyframedAttack.sample(keys, t);
        for (int i = 0; i < 5; i++) into[i] = v[i];
    }

    public double aims() {
        double a = with("aimFrom", -1), b = with("aimTo", -1);
        if (a < 0 || off) return 0;
        return KinematicRig.ease(KinematicRig.clamp(Math.min((t - a) / 0.25, (b - t) / 0.3), 0, 1));
    }

    public Vector3d aimAt() {
        if (!is("sweep")) return new Vector3d(strike).add(0, is("pinch") ? 1.1 : 0.2, 0);
        Vector3d in = k.frame(strike);
        double r = Math.max(14 * s, Math.hypot(in.x, in.z)),
                u =
                        KinematicRig.ease(
                                KinematicRig.clamp(
                                        (t - with("from", 0.75))
                                                / (with("to", 1.45) - with("from", 0.75)),
                                        0,
                                        1)),
                f =
                        Math.toRadians(
                                side * KinematicRig.lerp(with("start", 65), with("end", -45), u));
        Vector3d l = k.leftOf(), a = k.ahead();
        return l.mul(Math.sin(f) * r)
                .add(a.mul(Math.cos(f) * r))
                .add(k.pos)
                .setComponent(1, strike.y + 1.4);
    }

    @Override
    public void abort() {
        off = true;
        if (k.ramming > 0) {
            k.ramming = 0;
            k.halt();
        }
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
        return !move.arm.isEmpty() && !k.claw(side)
                || is("pinch") && !holds && t < move.hitTo && !k.pincer(side);
    }

    @Override
    public String with() {
        return is("broadside")
                ? "its cannons"
                : is("ram")
                        ? "its bow"
                        : is("hunker")
                                ? "its hull"
                                : is("shake") || move.arm.isEmpty()
                                        ? "body"
                                        : (side > 0 ? "left" : "right") + " claw";
    }

    @Override
    public boolean uses(String part) {
        return !is("broadside")
                && !move.arm.isEmpty()
                && (part.contains("claw_" + (side > 0 ? "l" : "r"))
                        || is("pinch") && part.contains("pincer_" + (side > 0 ? "l" : "r")));
    }

    @Override
    public double reach(Vector3d p) {
        if (is("broadside")) {
            double best = 1e9;
            for (double[] sh : shots)
                if (sh[5] == 2 && t < sh[0] + with("flight", 0.3) + 0.3)
                    best =
                            Math.min(
                                    best,
                                    Math.max(
                                            0,
                                            Math.hypot(p.x - sh[2], p.z - sh[4])
                                                    + 0.4 * Math.abs(p.y - sh[3] - 1)
                                                    - with("blast", 1.5) * s));
            return best;
        }
        if (is("ram"))
            return charged && !stopped
                    ? CombatMoveSelector.toSegment(p, k.bow(0), k.bow(6)) - with("wide", 3) * s
                    : 1e9;
        if (is("hunker")) {
            Vector3d c = k.middle();
            return Math.max(0, Math.hypot(p.x - c.x, p.z - c.z) - with("round", 16) * s);
        }
        return move.arm.isEmpty() || !k.claw(side)
                ? 1e9
                : CombatMoveSelector.toSegment(p, k.wrist(side), k.clawTip(side)) + 1.2 * s;
    }

    @Override
    public Vector3d tip() {
        return is("broadside")
                ? new Vector3d(strike)
                : is("ram") ? k.bow(0) : is("hunker") ? k.middle() : k.clawTip(side);
    }

    @Override
    @Nullable
    Vector3d way() {
        return switch (move.name) {
            case "sweep" -> {
                Vector3d l = k.leftOf();
                yield new Vector3d(l.x, 0, l.z).mul(-side);
            }
            case "pinch", "snap" -> {
                Vector3d a = k.ahead();
                yield new Vector3d(a.x, 0, a.z);
            }
            case "ram" -> k.bowWay();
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

    @Override
    public boolean ploughs() {
        return !off && is("ram") && charged && !stopped;
    }

    @Override
    public boolean gouges() {
        return !off && is("sweep");
    }

    @Override
    boolean grips() {
        return is("pinch") && !off && k.pincer(side);
    }

    @Override
    boolean holds() {
        return is("pinch") && !off && t < with("drops", 5) && k.claw(side) && k.pincer(side);
    }

    @Override
    boolean firm() {
        return true;
    }

    @Override
    Vector3d grip() {
        return k.between(side).sub(0, 1.2, 0);
    }
}
