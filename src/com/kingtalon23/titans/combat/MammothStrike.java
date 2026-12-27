package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.MammothWalker;
import com.kingtalon23.titans.shape.MammothShape;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class MammothStrike extends TitanAttack {
    private final MammothWalker k;
    private final double s, q;
    private final boolean gesture;
    private final Vector3d from = new Vector3d();
    private boolean off, stopped;
    private double fade = 1, end, driveTo;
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
            trunkSide,
            trunkAim,
            front,
            weight;
    public final double[] trunk = new double[MammothShape.TRUNK.length];

    public MammothStrike(MammothWalker k, MoveLibrary.Move m, Vector3d at, boolean gesture) {
        super(m);
        this.k = k;
        this.gesture = gesture;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        from.set(k.pos);
        end = m.end;
        driveTo = with("driveTo", 4.4);
        side = k.frame(at).x >= 0 ? 1 : -1;
    }

    public double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return move.name.equals(name);
    }

    public void tick(double dt) {
        if (off) {
            if ((fade -= dt / (0.6 * q)) <= 0) {
                done = true;
                return;
            }
        } else t += dt / q;
        if (t >= end) {
            done = true;
            return;
        }
        if (!locked) {
            strike.set(target);
            if (t >= move.lock) {
                locked = true;
                if (is("charge")) {
                    driveTo =
                            with("driveFrom", 0.9)
                                    + Math.hypot(strike.x - k.pos.x, strike.z - k.pos.z)
                                            / (0.75 * speed())
                                            / q;
                    end = driveTo + move.end - with("driveTo", 4.4);
                }
            }
        }
        if (is("stamp") && !locked) strike.set(k.foreFeet()).add(k.ahead().mul(4 * s));
        double f = KinematicRig.ease(fade), d = Math.PI / 180;
        double tt =
                !is("charge")
                        ? t
                        : t < 0.9 ? t : t < driveTo ? Math.min(t, 4.0) : 4.4 + (t - driveTo);
        double[] b = move.body.isEmpty() ? new double[9] : KeyframedAttack.sample(move.body, tt);
        pitch = f * b[0] * d;
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        headPitch = b[7] * d;
        headYaw = b[8] * d * side;
        if (!move.tail.isEmpty()) {
            double[] tl = KeyframedAttack.sample(move.tail, tt);
            if (trunk.length == 2) {
                trunk[0] = (tl[0] + 0.65 * tl[1]) * d;
                trunk[1] = (tl[2] + tl[3]) * d;
            } else {
                for (int i = 0; i < trunk.length; i++) trunk[i] = tl[i] * d;
            }
            trunkSide = tl[4] * d * side;
            trunkAim = tl[5] * f;
        }
        front = move.legs.isEmpty() ? 0 : f * KeyframedAttack.sample(move.legs, t)[0];
        if (is("shake")) {
            double u =
                    KinematicRig.clamp(
                            Math.min((t - with("from", 0.6)) / 0.4, (with("to", 3.2) - t) / 0.5),
                            0,
                            1);
            roll +=
                    f
                            * u
                            * Math.toRadians(with("shake", 7))
                            * Math.sin(2 * Math.PI * with("hz", 2.2) * t);
            yaw +=
                    f
                            * u
                            * Math.toRadians(0.4 * with("shake", 7))
                            * Math.sin(2 * Math.PI * with("hz", 2.2) * t + 1.3);
        }
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (end - t) / 0.5), 0, 1);
        if (drives()
                && (Math.hypot(strike.x - k.face().x, strike.z - k.face().z) < with("short", 6) * s
                        || k.frame(strike).z < 0))
            stops("comes to a halt before the place it ran at");
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "avalanche" -> {
                    if (!gesture)
                        k.land.avalanche(
                                new Vector3d(k.pos.x, k.groundY(), k.pos.z),
                                k.yaw(),
                                with("size", 1),
                                true);
                }
                case "trumpet" -> {
                    k.shows.at("trumpet", k.face(), 1.4 * q);
                    event.accept("tell");
                }
                case "stamp" -> {}
                default -> event.accept(what);
            }
        }
    }

    public void landed(Vector3d at) {
        if (off || gesture || !is("stamp")) return;
        strike.set(at);
        k.shows.at("stamp", at, 1.4 * q);
        event.accept("impact");
    }

    public boolean drives() {
        return is("charge") && !off && !stopped && t >= with("driveFrom", 0.9) && t < driveTo;
    }

    public double speed() {
        return with("speed", 14) * q;
    }

    public boolean skids() {
        return is("charge") && (stopped || t >= driveTo);
    }

    public boolean turns() {
        return !is("charge") && !is("shake") && t < move.lock + 0.3;
    }

    public void stops(String why) {
        if (stopped) return;
        stopped = true;
        k.log.accept(why);
    }

    public Vector3d reachFor() {
        return new Vector3d(strike).add(0, is("grab") ? 1.2 : 0.4, 0);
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
        return !off
                && !gesture
                && t >= move.hitFrom
                && (is("charge") ? t < driveTo + 0.3 : t <= move.hitTo);
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "sweep" -> !k.hasTrunk();
            case "grab" -> !k.hasTrunkTip();
            case "charge", "stamp" -> k.standingLegs() < 4;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "sweep", "grab" -> "trunk";
            case "charge" -> "tusks";
            case "stamp" -> "fore feet";
            default -> "body";
        };
    }

    @Override
    public boolean uses(String part) {
        return switch (move.name) {
            case "sweep", "grab" -> part.contains("trunk");
            case "charge" -> part.contains("tusk") || part.endsWith("head");
            case "stamp" -> part.contains("leg_l1") || part.contains("leg_r1");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        return switch (move.name) {
            case "sweep", "grab" -> k.trunkReach(p) + 1.2 * s;
            case "charge" -> k.ramReach(p);
            case "stamp" ->
                    Math.hypot(p.x - strike.x, p.z - strike.z)
                            - 6 * s
                            + Math.max(0, Math.abs(p.y - strike.y) - 3);
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "charge" -> k.tuskTip(side);
            case "stamp" -> k.foreFeet();
            default -> k.trunkTip();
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
            case "sweep" -> k.leftOf().mul(-side);
            case "charge", "stamp" -> k.ahead();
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
        return is("shake") && !gesture;
    }

    @Override
    public boolean ploughs() {
        return drives();
    }

    @Override
    public boolean gouges() {
        return is("sweep") && !off && !gesture;
    }

    @Override
    boolean grips() {
        return is("grab") && !off && !gesture && k.hasTrunkTip();
    }

    @Override
    boolean holds() {
        return is("grab") && !off && t < with("drops", 3.4) && k.hasTrunkTip();
    }

    @Override
    boolean firm() {
        return false;
    }

    @Override
    Vector3d grip() {
        return k.trunkTip().sub(0, 1.0, 0);
    }
}
