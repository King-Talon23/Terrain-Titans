package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.LynxBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class LynxStrike extends TitanAttack {
    private final LynxBody k;
    private final double s, q;
    private boolean off, ran;
    private double fade = 1, runSpeed;
    private int told;
    public final int side;
    public final boolean rears;
    public double pitch,
            yaw,
            roll,
            up,
            ahead,
            aside,
            headPitch,
            headYaw,
            headRoll,
            front,
            paw,
            across,
            reachOut,
            weight,
            jaw,
            kick;
    private final Vector3d leave = new Vector3d();

    public LynxStrike(LynxBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        side = k.frame(at).x >= 0 ? 1 : -1;
        double most = 0;
        for (MoveLibrary.Key key : m.body)
            if (Math.abs(key.v()[0]) > Math.abs(most)) most = key.v()[0];
        rears = most >= 0;
    }

    double with(String name, double d) {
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
        yaw = f * b[1] * d * side;
        roll = f * b[2] * d * side;
        up = f * b[3] * s;
        ahead = f * b[4] * s;
        aside = f * b[5] * s * side;
        headPitch = b[7] * d;
        headYaw = b[8] * d * side;
        headRoll = 0;
        front = move.legs.isEmpty() ? 0 : f * KeyframedAttack.sample(move.legs, t)[0];
        kick =
                is("kick")
                        ? f
                                * KinematicRig.ease(
                                        KinematicRig.clamp(
                                                Math.min(
                                                        (t - with("kickFrom", 0.5))
                                                                / with("kickUp", 0.35),
                                                        (with("kickEnd", 2.0) - t) / 0.6),
                                                0,
                                                1))
                        : 0;
        jaw = move.jaws.isEmpty() ? 0 : f * KeyframedAttack.sample(move.jaws, t)[0];
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        paw = 0;
        across = 0;
        reachOut = is("pin") || is("pounce") ? with("reachOut", 1) : 0;
        if (is("swipe")) {
            double from = with("from", 0.9), to = with("to", 1.4);
            paw =
                    f
                            * KinematicRig.clamp(
                                    Math.min(
                                            t / Math.max(0.1, from - 0.1),
                                            (move.end - 0.3 - t) / 0.8),
                                    0,
                                    1);
            across =
                    KinematicRig.lerp(
                            -1, 1, KinematicRig.ease((t - from) / Math.max(0.1, to - from)));
            headRoll =
                    -side
                            * d
                            * 10
                            * Math.sin(
                                    Math.PI
                                            * KinematicRig.clamp(
                                                    (t - from) / Math.max(0.1, to - from), 0, 1));
        }
        if (is("pounce") && !ran && t >= with("runFrom", 0.9)) {
            ran = true;
            Vector3d m = k.forePaws();
            double dist =
                    Math.max(0, Math.hypot(strike.x - m.x, strike.z - m.z) - with("paws", 6) * s);
            double time =
                    Math.max(
                            0.3,
                            (move.hitFrom - with("runFrom", 0.9) - 0.5 * with("runUp", 0.6)) * q
                                    - q / LynxBody.n("charges", 4));
            runSpeed =
                    KinematicRig.clamp(dist / time, with("runMin", 6) * s, with("runMax", 26) * s);
            k.land.sound("SFX_Leopard_Snow_Run", k.pos);
        }
        if (!is("swipe") && !is("shake") && !is("kick") && t < move.lock + 0.2 && !off) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            double ty = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.6, 0.6);
            headYaw = KinematicRig.lerp(headYaw, ty, 0.5);
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "snarl" -> k.land.sound("SFX_Tiger_Sabertooth_Alerted", k.muzzle());
                case "spring" -> {
                    k.land.sound("SFX_Leopard_Snow_Run", k.pos);
                    k.land.burst(k.hindPaws(), 1.1 * q);
                }
                case "whoosh" -> k.land.sound("SFX_Leopard_Snow_Hurt", k.pawAt(side));
                case "press" -> {
                    k.land.sound("SFX_Tiger_Sabertooth_Alerted", k.muzzle());
                    k.land.burst(k.forePaws(), 0.7 * q);
                }
                case "thud" -> {
                    k.land.sound("SFX_Golem_Earth_Stomp_Impact", k.forePaws());
                    k.land.effect("step", k.forePaws(), 0.9 * q);
                    k.land.burst(k.forePaws(), 1.3 * q);
                }
                case "snowspray" -> {
                    k.land.sound("SFX_Leopard_Snow_Run", k.hips());
                    event.accept("snowspray");
                }
                default -> event.accept(what);
            }
        }
    }

    public double drive() {
        if (off) return Double.NaN;
        return switch (move.name) {
            case "pounce" ->
                    t < with("runFrom", 0.9)
                            ? -with("back", 1.5)
                                    * s
                                    * Math.sin(
                                            Math.PI
                                                    * KinematicRig.clamp(
                                                            t / with("runFrom", 0.9), 0, 1))
                                    / q
                            : t < move.hitFrom
                                    ? runSpeed
                                            / q
                                            * KinematicRig.ease(
                                                    (t - with("runFrom", 0.9)) / with("runUp", 0.6))
                                    : runSpeed / q * Math.exp(-(t - move.hitFrom) * 3);
            case "pin" ->
                    t > with("stepFrom", 0.6) && t < move.hitFrom
                            ? with("step", 4)
                                    * s
                                    / q
                                    * Math.sin(
                                            Math.PI
                                                    * KinematicRig.clamp(
                                                            (t - with("stepFrom", 0.6))
                                                                    / (move.hitFrom
                                                                            - with(
                                                                                    "stepFrom",
                                                                                    0.6)),
                                                            0,
                                                            1))
                            : 0;
            default -> 0;
        };
    }

    public boolean whips() {
        return !off
                && (is("swipe")
                        || is("shake")
                        || is("kick")
                        || is("pounce") && t > move.hitFrom - 0.5 && t < move.hitFrom + 0.4);
    }

    public boolean holdsFeet() {
        return !off && (is("shake") || is("swipe") || is("kick"));
    }

    public boolean turns() {
        return !off && !is("shake") && !is("kick") && t < move.lock + 0.3;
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
    boolean shakes() {
        return is("shake");
    }

    @Override
    boolean riders() {
        return is("shake") || is("kick");
    }

    @Override
    boolean grips() {
        return is("pin") && !off && k.paw(1) && k.paw(-1);
    }

    @Override
    boolean holds() {
        return is("pin") && !off && t < with("drops", 3.4) && k.paw(1) && k.paw(-1);
    }

    @Override
    Vector3d grip() {
        return new Vector3d(k.forePaws()).add(0, 1.5 * s, 0);
    }

    @Override
    boolean firm() {
        return is("pin");
    }

    Vector3d spray() {
        Vector3d h = k.hips();
        return new Vector3d(k.ahead()).mul(-with("spray", 12) * s).add(h.x, k.groundY(), h.z);
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "pounce" -> k.legs() < 4;
            case "swipe" -> !k.paw(side);
            case "pin" -> !k.paw(1) || !k.paw(-1);
            case "kick" -> !k.hindLegs();
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "pounce" -> "pounce";
            case "swipe" -> "paw";
            case "pin" -> "fore paws";
            case "kick" -> "hind paws";
            default -> "back";
        };
    }

    @Override
    public boolean uses(String part) {
        String p = LynxBody.part(part);
        String paw = side > 0 ? "leg_l1" : "leg_r1";
        return switch (move.name) {
            case "pounce", "pin" ->
                    p.startsWith("leg_l1")
                            || p.startsWith("leg_r1")
                            || p.equals("head")
                            || p.equals("jaw");
            case "swipe" -> p.startsWith(paw);
            case "kick" -> p.startsWith("leg_l2") || p.startsWith("leg_r2");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "pounce" -> {
                Vector3d m = k.forePaws();
                yield Math.hypot(p.x - m.x, p.z - m.z)
                        - with("paws", 6) * s
                        + Math.max(0, Math.abs(p.y - m.y) - 6 * s)
                        + hit;
            }
            case "swipe" -> {
                Vector3d w = k.pawAt(side);
                yield Math.hypot(p.x - w.x, p.z - w.z)
                        - with("paw", 5) * s
                        + Math.max(0, Math.abs(p.y - w.y) - with("pawHigh", 8) * s)
                        + hit;
            }
            case "pin" -> {
                Vector3d c = grip();
                yield Math.hypot(p.x - c.x, p.z - c.z)
                        - with("arms", 6) * s
                        + Math.max(0, Math.abs(c.y - p.y) - 8 * s)
                        + hit;
            }
            case "kick" -> {
                Vector3d c = spray();
                yield Math.hypot(p.x - c.x, p.z - c.z)
                        - with("sprayR", 9) * s
                        + Math.max(0, Math.abs(p.y - c.y) - 10 * s)
                        + hit;
            }
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "swipe" -> k.pawAt(side);
            case "pin", "pounce" -> k.forePaws();
            case "kick" -> k.hindPaws();
            case "shake" -> k.pos;
            default -> k.muzzle();
        };
    }

    @Override
    Vector3d lands() {
        return is("swipe") ? k.pawAt(side) : is("pin") ? grip() : is("kick") ? spray() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        if (is("shake")) return null;
        if (is("kick")) return new Vector3d(k.ahead()).mul(-1);
        if (is("swipe"))
            return new Vector3d(k.leftOf()).mul(-side).add(new Vector3d(k.ahead()).mul(0.4));
        return k.ahead();
    }

    @Override
    public Vector3d from() {
        return is("kick") ? k.hips() : k.pos;
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }
}
