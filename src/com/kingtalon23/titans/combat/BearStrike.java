package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.BearBody;
import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.physics.RubbleBodySimulator;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class BearStrike extends TitanAttack {
    private final BearBody k;
    private final double s, q;
    private boolean off, ran;
    private double fade = 1, runSpeed;
    private int told;
    public final int side;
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
            jaw;
    private final Vector3d leave = new Vector3d();

    public BearStrike(BearBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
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
        } else t = Math.min(t + dt / q, Math.max(t, waitAt));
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
        jaw = move.jaws.isEmpty() ? 0 : f * KeyframedAttack.sample(move.jaws, t)[0];
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        paw = 0;
        across = 0;
        reachOut = is("hug") ? with("reachOut", 1) : 0;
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
        if (is("lunge") && !ran && t >= with("runFrom", 0.9)) {
            ran = true;
            Vector3d m = k.muzzle();
            double dist =
                    Math.max(0, Math.hypot(strike.x - m.x, strike.z - m.z) - with("jaws", 4) * s);
            double time =
                    Math.max(
                            0.3,
                            (move.hitFrom - with("runFrom", 0.9) - 0.5 * with("runUp", 0.6)) * q
                                    - q / BearBody.n("charges", 4));
            runSpeed =
                    KinematicRig.clamp(dist / time, with("runMin", 6) * s, with("runMax", 26) * s);
            k.land.sound("SFX_Bear_Grizzly_Run", k.pos);
        }
        if (!is("swipe") && !is("shake") && !is("treethrow") && t < move.lock + 0.2 && !off) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            double ty = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.6, 0.6);
            headYaw = KinematicRig.lerp(headYaw, ty, 0.5);
        }
        if (is("treethrow") && gripAt != null && t < move.load.get(1).t() && !off) {
            Vector3d o = k.frame(new Vector3d(gripAt).add(0, 2, 0));
            headYaw =
                    KinematicRig.lerp(
                            headYaw, KinematicRig.clamp(Math.atan2(o.x, o.z), -0.5, 0.5), 0.8);
        }
        if (is("treethrow") && toss != null && !released && !off && t >= toss.go) lets();
        if (is("spiny_roll")
                && !off
                && t >= 0.55
                && t <= 2.55
                && (int) (t * 6) != (int) ((t - dt / q) * 6)) {
            k.land.dust("clods", new Vector3d(k.pos.x, k.groundY() + 1, k.pos.z), 1.4 * q);
        }
        if (is("burrow_ambush")
                && !off
                && t >= 0.5
                && t <= 2.35
                && (int) (t * 7) != (int) ((t - dt / q) * 7)) {
            k.land.dust("clods", new Vector3d(k.pos.x, k.groundY() + 1.5, k.pos.z), 1.8 * q);
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "roar" -> {
                    k.land.sound("SFX_Bear_Voidtaken_Roar", k.muzzle());
                    k.land.effect("roar", k.muzzle(), 1.2 * q);
                    k.land.dust("clods", k.forePaws(), q);
                }
                case "growl" -> k.land.sound("SFX_Bear_Voidtaken_Growl", k.muzzle());
                case "whoosh" -> k.land.sound("SFX_Bear_Grizzly_Attack", k.pawAt(side));
                case "bite" -> k.land.sound("SFX_Bear_Grizzly_Attack", k.muzzle());
                case "squeeze" -> {
                    k.land.sound("SFX_Bear_Voidtaken_Growl", k.muzzle());
                    k.land.dust("clods", k.chest(), 0.6 * q);
                }
                case "thud" -> {
                    Vector3d fp = k.forePaws();
                    strike.set(fp);
                    k.land.sound("SFX_Bear_Voidtaken_Stomp_Impact", fp);
                    k.land.effect("step", fp, 0.9 * q);
                    k.land.dust("step", fp, 1.4 * q);
                    event.accept("impact");
                }
                case "rip" -> {
                    k.land.sound("SFX_Bear_Voidtaken_Charge_Roar", k.muzzle());
                    event.accept("heave");
                }
                default -> event.accept(what);
            }
        }
    }

    private void lets() {
        carry();
        leave.set(load);
        landing.set(strike);
        double angle = Math.toRadians(KinematicRig.lerp(toss.low, toss.high, steep));
        Vector3d v = RubbleBodySimulator.launch(leave, landing, toss.gravity, angle);
        if (v == null) v = new Vector3d(k.ahead()).mul(12 * q).add(0, 8, 0);
        if (v.length() > toss.fast * q) {
            v.normalize(toss.fast * q);
            shortOf = true;
        }
        launch.set(v);
        fly =
                RubbleBodySimulator.during(
                        launch, Math.hypot(landing.x - leave.x, landing.z - leave.z));
        spin.set(launch.z, 0, -launch.x).normalize(turns / Math.max(0.4, fly));
        released = planned = true;
        k.land.sound("SFX_Bear_Voidtaken_Roar", k.muzzle());
        event.accept("release");
    }

    public double drive() {
        if (off) return Double.NaN;
        return switch (move.name) {
            case "lunge" ->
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
            case "spiny_roll" -> t >= 0.65 && t <= 2.45 ? with("speed", 22) * s / q : 0;
            case "burrow_ambush" -> t >= 0.75 && t <= 2.15 ? with("speed", 20) * s / q : 0;
            case "hug" ->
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
                        || is("spiny_roll")
                        || is("quill_barrage")
                        || is("lunge") && t > move.hitFrom - 0.5 && t < move.hitFrom + 0.4
                        || is("treethrow") && toss != null && t > toss.cock - 0.4);
    }

    public boolean holdsFeet() {
        return !off
                && (is("roar")
                        || is("shake")
                        || is("swipe")
                        || is("treethrow")
                        || is("quill_barrage"));
    }

    public boolean turns() {
        return !off
                && !is("shake")
                && !is("treethrow")
                && !is("quill_barrage")
                && t < move.lock + 0.3;
    }

    @Override
    public void abort() {
        off = true;
    }

    @Override
    public boolean ploughs() {
        return (is("lunge") && ran && t < move.hitFrom + 0.25
                        || is("spiny_roll") && t >= 0.65 && t <= 2.45
                        || is("burrow_ambush") && t >= 0.75 && t <= 2.35)
                && !off;
    }

    @Override
    public boolean gouges() {
        return (is("swipe") || is("spiny_roll")) && !off;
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
        return is("shake") || is("quill_barrage");
    }

    @Override
    boolean riders() {
        return is("shake") || is("roar") || is("quill_barrage") || is("spiny_roll");
    }

    @Override
    boolean grips() {
        return is("hug") && !off && k.horns();
    }

    @Override
    boolean holds() {
        return is("hug") && !off && t < with("drops", 3.4) && k.horns();
    }

    @Override
    Vector3d grip() {
        return new Vector3d(k.forePaws()).lerp(k.chest(), 0.5);
    }

    @Override
    boolean firm() {
        return is("hug");
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "lunge", "treethrow" -> !k.hasHead();
            case "swipe" -> !k.paw(side);
            case "hug" -> !k.horns();
            case "roar" -> k.legs() < 4;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "lunge" -> "jaws";
            case "swipe" -> "paw";
            case "hug" -> "fore legs";
            case "roar" -> "roar";
            case "treethrow" -> "tree";
            case "spiny_roll" -> "cactus spines";
            case "burrow_ambush" -> "sandstone eruption";
            case "quill_barrage" -> "icicle quills";
            default -> "back";
        };
    }

    @Override
    public boolean uses(String part) {
        String p = BearBody.part(part);
        String paw = side > 0 ? "leg_l1" : "leg_r1";
        return switch (move.name) {
            case "lunge", "treethrow", "roar" ->
                    p.equals("head") || p.equals("jaw") || p.equals("neck");
            case "swipe" -> p.startsWith(paw);
            case "hug" -> p.startsWith("leg_l1") || p.startsWith("leg_r1");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "lunge" -> {
                Vector3d m = k.muzzle();
                yield Math.hypot(p.x - m.x, p.z - m.z)
                        - with("jaws", 4) * s
                        + Math.max(0, Math.abs(p.y - m.y) - 5 * s)
                        + hit;
            }
            case "swipe" -> {
                Vector3d w = k.pawAt(side);
                yield Math.hypot(p.x - w.x, p.z - w.z)
                        - with("paw", 5) * s
                        + Math.max(0, Math.abs(p.y - w.y) - 4 * s)
                        + hit;
            }
            case "hug" -> {
                Vector3d c = grip();
                yield Math.hypot(p.x - c.x, p.z - c.z)
                        - with("arms", 6) * s
                        + Math.max(0, c.y - p.y - 14 * s)
                        + hit;
            }
            case "roar" -> {
                Vector3d m = k.muzzle();
                yield Math.hypot(p.x - m.x, p.z - m.z)
                        - with("roar", 16) * s
                        + Math.max(0, m.y - p.y - 45 * s)
                        + hit;
            }
            case "spiny_roll" ->
                    Math.hypot(p.x - k.pos.x, p.z - k.pos.z)
                            - with("radius", 11) * s
                            + Math.max(0, Math.abs(p.y - k.pos.y) - 10 * s)
                            + hit;
            case "burrow_ambush" ->
                    Math.hypot(p.x - k.pos.x, p.z - k.pos.z)
                            - with("radius", 13) * s
                            + Math.max(0, Math.abs(p.y - k.pos.y) - 14 * s)
                            + hit;
            case "quill_barrage" ->
                    Math.hypot(p.x - k.pos.x, p.z - k.pos.z)
                            - with("radius", 24) * s
                            + Math.max(0, Math.abs(p.y - k.pos.y) - 14 * s)
                            + hit;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "swipe" -> k.pawAt(side);
            case "hug" -> grip();
            case "shake" -> k.pos;
            default -> k.muzzle();
        };
    }

    @Override
    Vector3d lands() {
        return is("swipe") ? k.pawAt(side) : is("hug") ? grip() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        if (is("shake") || is("roar")) return null;
        if (is("swipe"))
            return new Vector3d(k.leftOf()).mul(-side).add(new Vector3d(k.ahead()).mul(0.4));
        return k.ahead();
    }

    @Override
    public Vector3d from() {
        return is("roar") ? k.muzzle() : k.pos;
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }

    @Override
    boolean carrying() {
        return !off && !move.load.isEmpty() && t >= move.load.get(0).t() && !released;
    }

    @Override
    Vector3d hands() {
        return k.muzzle();
    }

    @Override
    void carry() {
        Vector3d m = k.muzzle();
        double lay =
                move.load.size() < 2
                        ? 0
                        : KinematicRig.ease(
                                (t - move.load.get(1).t())
                                        / Math.max(
                                                0.2,
                                                toss == null
                                                        ? 1
                                                        : toss.cock - move.load.get(1).t()));
        load.set(m).add(0, -0.5 * s, 0);
        loadRot.set(k.headRot()).rotateX(Math.toRadians(-80 * lay));
    }
}
