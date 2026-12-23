package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.SwimmerBody;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class SeaStrike extends TitanAttack {
    private final SwimmerBody k;
    private final double s, q;
    private final Vector3d from = new Vector3d(), flow = new Vector3d(), flowWay = new Vector3d();
    private final double[] ik = new double[8];
    public double missed;
    private boolean off, flows, aimed;
    private int told;
    private double fade = 1;

    int side;
    public final double y0;
    @Nullable public Vector3d pin;
    public double pitch, yaw, roll, up, ahead;
    public final double[] tailUp = new double[8], tailSide = new double[8];
    public double tail;

    public SeaStrike(SwimmerBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.middle());
        y0 = k.centre().y;
        side = k.beside(at) >= 0 ? 1 : -1;
        if (is("wingbeat") && k.wing(side) == 0) side = -side;
    }

    public double with(String name, double d) {
        return move.with(name, d);
    }

    public boolean is(String name) {
        return move.name.equals(name);
    }

    public boolean steers() {
        return with("lies", 0) == 0 && (off || t >= with("rises", 0));
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.9 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q * (missed > 0 ? 1.3 : 1);
        if (missed > 0) missed += dt / q;
        if (t >= move.end) {
            done = true;
            return;
        }
        if (!locked) {
            strike.set(target);
            if (t < 0.4 * move.lock && !is("wingbeat")) side = k.beside(target) >= 0 ? 1 : -1;
            if (t >= move.lock) {
                locked = true;
                if (is("sting")) k.lands(strike);
            }
        }
        double f = KinematicRig.ease(fade);
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, t);
        pitch = f * b[0];
        yaw = f * b[1] * side;
        roll = f * b[2] * side;
        up = b[3];
        ahead = b[4];
        if (missed > 0) {
            double u = KinematicRig.ease(missed / 0.5);
            pitch = KinematicRig.lerp(pitch, 4 * Math.sin(1.6 * missed), u);
            roll = KinematicRig.lerp(roll, 5 * Math.sin(1.3 * missed), u);
            up = KinematicRig.lerp(up, 0, u);
            ahead = KinematicRig.lerp(ahead, 4, u);
        }
        tail = 0;
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            if (what.equals("stick")) {
                if (k.reaches(strike)) {
                    pin = new Vector3d(strike);
                    k.shows.at("stab", new Vector3d(pin).add(0, 1, 0), q);
                } else missed = 1e-3;
            } else if (what.equals("free")) {
                if (pin != null) k.shows.at("stab", new Vector3d(pin).add(0, 1, 0), 0.8 * q);
                pin = null;
            } else if (what.equals("flow")) flows();
            else if (what.startsWith("sea ")) k.shows.at(what.substring(4), new Vector3d(tip()), q);
            else if (what.equals("slaps")) k.onSlapImpact.run();
            else if (what.equals("stirs")) k.stirs();
            else event.accept(what);
        }
    }

    private void flows() {
        flows = true;
        flow.set(k.middle());
        flowWay.set(Math.cos(k.yaw()) * side, 0, -Math.sin(k.yaw()) * side);
    }

    public void curls(Vector3d root, Quaterniond rot, double[] link, int n) {
        if (move.tail.isEmpty()) {
            tail = 0;
            return;
        }
        double goes = 0;
        double[] aim = new double[n];
        for (int i = 0; i < n; i++) {
            double[] v = KeyframedAttack.sample(move.tail, Math.max(0, t - 0.03 * i));
            tailUp[i] = Math.toRadians(v[i]);
            tailSide[i] = -side * Math.toRadians(v[4]);
            aim[i] = v[5];
            goes = Math.max(goes, v[5]);
        }
        tail =
                KinematicRig.ease(t / 0.35)
                        * KinematicRig.ease((move.end - t) / 0.8)
                        * KinematicRig.ease(fade);
        if (goes <= 0.001 && missed == 0) return;
        if (pin != null || t < move.hitTo && missed == 0) {
            arch(root, rot, link, n, pin != null ? pin : strike);
            reach(root, rot, link, n, pin != null ? pin : strike);
        }
        if (missed > 0) {
            double on = KinematicRig.ease(missed / 0.6),
                    loose = KinematicRig.ease((missed - 0.4) / 1.6),
                    deep = KinematicRig.clamp((root.y - k.low()) / k.tailLength() - 0.45, 0.12, 1);
            for (int i = 0; i < n; i++) {
                tailUp[i] =
                        KinematicRig.lerp(
                                ik[i] - on * deep * (i == 0 ? 1.0 : 0.12 * i),
                                0.1 * Math.sin(2.1 * missed - 0.8 * i),
                                loose);
                tailSide[i] =
                        KinematicRig.lerp(
                                ik[4 + i] - on * 0.12 * side * i,
                                0.26 * Math.sin(1.7 * missed - 0.8 * i),
                                loose);
            }
            return;
        }
        for (int i = 0; i < n; i++) {
            tailUp[i] = KinematicRig.lerp(tailUp[i], ik[i], aim[i]);
            tailSide[i] = KinematicRig.lerp(tailSide[i], ik[4 + i], aim[i]);
        }
    }

    private static final double MOST = 1.65;

    private void arch(Vector3d root, Quaterniond rot, double[] link, int n, Vector3d to) {
        Vector3d l = rot.transformInverse(new Vector3d(to).sub(root));
        double d = l.length(),
                flat = Math.hypot(l.x, l.z),
                low = 0,
                high = Math.toRadians(with("bend", 58)),
                x = 0,
                y = 0;
        for (int round = 0; round < 12; round++) {
            double b = (low + high) / 2;
            x = y = 0;
            for (int i = 0; i < n; i++) {
                x += link[i] * Math.cos(b * i);
                y -= link[i] * Math.sin(b * i);
            }
            if (Math.hypot(x, y) > d) low = b;
            else high = b;
        }
        double keeps = aimed ? 0.75 : 0;
        aimed = true;
        ik[0] =
                KinematicRig.lerp(
                        KinematicRig.clamp(Math.atan2(l.y, flat) - Math.atan2(y, x), -MOST, MOST),
                        ik[0],
                        keeps);
        double side = Math.atan2(-l.x, -l.z), wide = Math.toRadians(with("bendSide", 46));
        for (int i = 0; i < n; i++) {
            if (i > 0) ik[i] = KinematicRig.lerp(-(low + high) / 2, ik[i], keeps);
            ik[4 + i] =
                    KinematicRig.lerp(
                            i == 0 ? KinematicRig.clamp(side, -wide, wide) : 0, ik[4 + i], keeps);
        }
    }

    private void reach(Vector3d root, Quaterniond rot, double[] link, int n, Vector3d to) {
        Vector3d[] p = new Vector3d[n + 1];
        Quaterniond[] r = new Quaterniond[n + 1];
        double most = Math.toRadians(with("bend", 58)), wide = Math.toRadians(with("bendSide", 46));
        Vector3d a = new Vector3d(), b = new Vector3d();
        for (int round = 0; round < 5; round++)
            for (int i = n - 1; i >= 0; i--) {
                p[0] = root;
                r[0] = rot;
                for (int j = 0; j < n; j++) {
                    r[j + 1] =
                            new Quaterniond(r[j])
                                    .mul(new Quaterniond().rotationYXZ(ik[4 + j], ik[j], 0));
                    p[j + 1] = r[j + 1].transform(new Vector3d(0, 0, -link[j])).add(p[j]);
                }
                if (p[n].distanceSquared(to) < 0.02 * s * s) return;
                r[i].transformInverse(a.set(p[n]).sub(p[i]));
                r[i].transformInverse(b.set(to).sub(p[i]));
                if (a.lengthSquared() < 1e-6 || b.lengthSquared() < 1e-6) continue;
                double pa = Math.asin(KinematicRig.clamp(a.y / a.length(), -1, 1)),
                        pb = Math.asin(KinematicRig.clamp(b.y / b.length(), -1, 1));
                double fa = Math.hypot(a.x, a.z),
                        fb = Math.hypot(b.x, b.z),
                        turn =
                                fa < 0.15 * a.length() || fb < 0.15 * b.length()
                                        ? 0
                                        : KinematicRig.wrap(
                                                Math.atan2(-b.x, -b.z) - Math.atan2(-a.x, -a.z));
                ik[i] =
                        KinematicRig.clamp(
                                ik[i] + 0.8 * (pb - pa),
                                i == 0 ? -MOST : -most,
                                i == 0 ? MOST : most);
                ik[4 + i] =
                        KinematicRig.clamp(
                                ik[4 + i] + 0.8 * KinematicRig.clamp(turn, -1, 1),
                                i == 0 ? -wide : -0.5 * wide,
                                i == 0 ? wide : 0.5 * wide);
            }
    }

    public double lifts(int wing, int at) {
        if (move.wings.isEmpty()) return 0;
        double[] v = KeyframedAttack.sample(move.wings, Math.max(0, t - 0.04 * at));
        return Math.toRadians(wing == side ? v[0] : v[1]) * KinematicRig.ease(fade);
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
        if (is("sting")) return !k.stings();
        if (is("wingbeat")) return k.wing(side) == 0;
        return false;
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "sting" -> "tail";
            case "wingbeat" -> side > 0 ? "left wing" : "right wing";
            case "thrash" -> k.wing(1) + k.wing(-1) > 0 ? "wings" : "body";
            case "rub" -> "back";
            default -> "body";
        };
    }

    @Override
    public boolean uses(String part) {
        return part.contains(is("sting") ? "tail" : "wing");
    }

    @Override
    public double reach(Vector3d p) {
        return switch (move.name) {
            case "sting" -> k.fromTail(p);
            case "wingbeat" -> k.fromWing(side, p);
            case "thrash" ->
                    Math.min(
                            k.fromWing(1, p),
                            Math.min(k.fromWing(-1, p), k.fromBody(p, 14 * s, 14 * s) + s));
            case "rush" -> k.fromBody(p, 0.62 * k.span(), 21 * s);
            case "ambush" -> k.fromBody(p, 0.6 * k.span(), 20 * s);
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return is("sting")
                ? k.sting()
                : is("wingbeat") ? k.wingTip(side) : is("rush") ? k.face() : k.middle();
    }

    @Override
    @Nullable
    Vector3d way() {
        return switch (move.name) {
            case "rush" -> new Vector3d(Math.sin(k.yaw()), 0, Math.cos(k.yaw()));
            case "wingbeat" -> new Vector3d(Math.cos(k.yaw()) * side, 0, -Math.sin(k.yaw()) * side);
            case "sting" -> new Vector3d(strike).sub(k.middle()).mul(1, 0, 1);
            default -> null;
        };
    }

    @Override
    public Vector3d from() {
        return flows ? flow : from.set(k.middle());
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
    boolean grinds() {
        return is("rub");
    }

    @Override
    double flows(Vector3d p) {
        if (!flows || off) return 0;
        double far = with("flowReach", 40) * s,
                d = p.distance(flow),
                x = p.x - flow.x,
                z = p.z - flow.z,
                flat = Math.hypot(x, z);
        if (d > far || Math.abs(p.y - flow.y) > 0.5 * far) return 0;
        if (with("flowRound", 0) == 0
                && (flat < 4 * s || (x * flowWay.x + z * flowWay.z) / flat < 0.55)) return 0;
        return with("flow", 15) * q * Math.pow(1 - d / far, 0.6);
    }
}
