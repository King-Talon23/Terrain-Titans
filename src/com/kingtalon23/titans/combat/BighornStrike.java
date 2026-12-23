package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.BighornBody;
import com.kingtalon23.titans.body.KinematicRig;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class BighornStrike extends TitanAttack {
    private final BighornBody k;
    private final double s, q;
    private boolean off, ran;
    private double fade = 1, runSpeed;
    private int told;
    @Nullable private Vector3d edge;
    final int side;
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
            weight;

    public BighornStrike(BighornBody k, MoveLibrary.Move m, Vector3d at) {
        super(m);
        this.k = k;
        s = k.scale;
        q = Math.sqrt(s);
        target.set(at);
        strike.set(at);
        side = k.frame(at).x >= 0 ? 1 : -1;
        if (is("cliffbutt")) edge = k.edge();
    }

    double with(String name, double d) {
        return move.with(name, d);
    }

    boolean is(String name) {
        return BighornBody.as(move.name).equals(name);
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
        if (is("rearstomp") && !locked) strike.set(k.foreFeet()).add(k.ahead().mul(5 * s));
        if (is("cliffbutt") && edge != null) strike.set(edge);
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
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        paw = 0;
        if (is("charge")) {
            double pawFrom = with("pawFrom", 1.2), pawTo = with("pawTo", 2.6);
            if (t > pawFrom && t < pawTo)
                paw =
                        0.6
                                * Math.max(
                                        0,
                                        Math.sin(
                                                Math.PI
                                                        * with("paws", 2)
                                                        * (t - pawFrom)
                                                        / (pawTo - pawFrom)));
            if (!ran && t >= pawTo) {
                ran = true;
                Vector3d br = k.brow();
                double dist =
                        Math.max(
                                0,
                                Math.hypot(strike.x - br.x, strike.z - br.z)
                                        - 0.5 * with("horns", 6) * s);
                double time =
                        Math.max(
                                0.3,
                                (move.hitFrom - pawTo - 0.175) * q
                                        - q / BighornBody.n("charges", 4));
                runSpeed =
                        KinematicRig.clamp(
                                dist / time, with("runMin", 6) * s, with("runMax", 22) * s);
                k.land.sound(k.g.sfx("SFX_Ram_Run"), k.pos);
            }
        }
        if (is("hornsweep")) {
            double u =
                    KinematicRig.ease(
                            (t - with("sweepFrom", 0.9))
                                    / Math.max(0.1, with("sweepTo", 1.5) - with("sweepFrom", 0.9)));
            double back = KinematicRig.ease((t - with("sweepTo", 1.5) - 0.3) / 1.2);
            headYaw =
                    d
                            * side
                            * KinematicRig.lerp(
                                    KinematicRig.lerp(-with("from", 55), with("to", 50), u),
                                    0,
                                    back)
                            * KinematicRig.clamp(t / 0.6, 0, 1);
            headRoll = -side * d * 18 * Math.sin(Math.PI * u) * (1 - back);
        }
        if (!is("hornsweep") && !is("shake") && !is("cliffbutt") && t < move.lock + 0.2 && !off) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            double ty = KinematicRig.clamp(Math.atan2(o.x, o.z), -0.6, 0.6);
            headYaw = KinematicRig.lerp(headYaw, ty, 0.5);
        }
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "impact" -> {
                    if (is("charge") || is("cliffbutt")) strike.set(k.brow());
                    else if (is("rearstomp")) strike.set(k.foreFeet());
                    event.accept("impact");
                    k.land.sound(
                            is("rearstomp")
                                    ? "SFX_Golem_Earth_Stomp_Impact"
                                    : "SFX_Golem_Earth_Slam_Impact",
                            strike);
                }
                case "landslide" -> {
                    Vector3d e = edge != null ? edge : k.brow();
                    k.land.effect("slam", e, 1.1 * q);
                    k.land.landslide(new Vector3d(e), k.heading, with("size", 1));
                    event.accept("rumble");
                }
                case "shed" -> k.sheds();
                case "snort" -> k.land.sound(k.g.sfx("SFX_Ram_Alerted"), k.muzzle());
                case "paw" -> {
                    k.land.sound("SFX_Goat_Stomp", k.foreFeet());
                    k.land.dust("step", k.foreFeet(), 0.8 * q);
                }
                case "whoosh" -> k.land.sound("SFX_Golem_Earth_Swing", k.brow());
                default -> event.accept(what);
            }
        }
    }

    public double drive() {
        if (off) return Double.NaN;
        return switch (BighornBody.as(move.name)) {
            case "charge" ->
                    t < with("backTo", 1.0)
                            ? -with("back", 3)
                                    * s
                                    * Math.sin(
                                            Math.PI
                                                    * KinematicRig.clamp(
                                                            t / with("backTo", 1.0), 0, 1))
                                    / q
                            : t < with("pawTo", 2.6)
                                    ? 0
                                    : t < move.hitFrom
                                            ? runSpeed
                                                    / q
                                                    * KinematicRig.ease(
                                                            (t - with("pawTo", 2.6)) / 0.35)
                                            : runSpeed / q * Math.exp(-(t - move.hitFrom) * 6);
            case "cliffbutt" ->
                    t < move.hitFrom - 0.4
                            ? with("step", 2)
                                    * s
                                    / q
                                    * Math.sin(
                                            Math.PI
                                                    * KinematicRig.clamp(
                                                            t / (move.hitFrom - 0.4), 0, 1))
                            : 0;
            default -> 0;
        };
    }

    public boolean whips() {
        return !off
                && (is("hornsweep")
                        || is("shake")
                        || (is("charge") || is("cliffbutt"))
                                && t > move.hitFrom - 0.6
                                && t < move.hitFrom + 0.4);
    }

    public boolean holdsFeet() {
        return !off && (is("rearstomp") || is("shake") || is("hornsweep"));
    }

    public boolean turns() {
        return !off && !is("shake") && t < move.lock + 0.3;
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
    public boolean ploughs() {
        return is("charge") && ran && !off && t < move.hitFrom + 0.25;
    }

    @Override
    public boolean gouges() {
        return is("hornsweep") && !off;
    }

    @Override
    boolean riders() {
        return is("shake") || is("rearstomp");
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (BighornBody.as(move.name)) {
            case "charge", "hornsweep", "cliffbutt" -> !k.hasHead() || !k.horns();
            case "rearstomp" -> k.legs() < 4;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (BighornBody.as(move.name)) {
            case "charge", "hornsweep", "cliffbutt" -> "curls";
            case "rearstomp" -> "fore hooves";
            default -> "back";
        };
    }

    @Override
    public boolean uses(String part) {
        String p = BighornBody.part(part);
        return switch (BighornBody.as(move.name)) {
            case "charge", "hornsweep", "cliffbutt" ->
                    p.equals("head")
                            || p.equals("neck")
                            || (p.equals(k.g.hornPart(1)) || p.equals(k.g.hornPart(-1)));
            case "rearstomp" -> p.startsWith("leg_l1") || p.startsWith("leg_r1");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (BighornBody.as(move.name)) {
            case "charge", "cliffbutt" -> {
                Vector3d b = k.brow();
                yield Math.hypot(p.x - b.x, p.z - b.z)
                        - with("horns", 6) * s
                        + Math.max(0, p.y - b.y - 4 * s)
                        + hit;
            }
            case "hornsweep" -> {
                double best = 1e9;
                for (int sd = -1; sd <= 1; sd += 2)
                    if (k.curl(sd, true)) {
                        Vector3d c = k.curl(sd);
                        best =
                                Math.min(
                                        best,
                                        Math.hypot(p.x - c.x, p.z - c.z)
                                                - with("curl", 7) * s
                                                + Math.max(0, p.y - c.y - 6 * s));
                    }
                yield best + hit;
            }
            case "rearstomp" ->
                    Math.hypot(p.x - strike.x, p.z - strike.z)
                            - with("wide", 7) * s
                            + Math.max(0, Math.abs(p.y - strike.y) - 3);
            case "shake" -> 1e9;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (BighornBody.as(move.name)) {
            case "rearstomp" -> k.foreFeet();
            case "shake" -> k.pos;
            default -> k.brow();
        };
    }

    @Override
    Vector3d lands() {
        return is("rearstomp") ? k.foreFeet() : strike;
    }

    @Override
    @Nullable
    Vector3d way() {
        return is("shake") ? null : k.ahead();
    }

    @Override
    public Vector3d from() {
        return k.pos;
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }
}
