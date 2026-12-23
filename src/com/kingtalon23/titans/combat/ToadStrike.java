package com.kingtalon23.titans.combat;

import com.kingtalon23.titans.body.KinematicRig;
import com.kingtalon23.titans.body.ToadBody;

import org.joml.Vector3d;

import javax.annotation.Nullable;

public final class ToadStrike extends TitanAttack {
    private final ToadBody k;
    private final double s, q;
    private boolean off, jumped;
    private double fade = 1, aim;
    private int told;
    private final Vector3d shotFrom = new Vector3d(),
            dir = new Vector3d(0, 0, 1),
            tipAt = new Vector3d();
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
            jaw,
            sac,
            weight,
            tongue;

    public ToadStrike(ToadBody k, MoveLibrary.Move m, Vector3d at) {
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
        jaw = move.legs.isEmpty() ? 0 : f * KeyframedAttack.sample(move.legs, t)[0];
        sac = 0;
        weight = f * KinematicRig.clamp(Math.min(t / 0.3, (move.end - t) / 0.5), 0, 1);
        if (is("croak"))
            sac =
                    f
                            * KinematicRig.bump(
                                    KinematicRig.clamp(
                                            (t - with("swellFrom", 0.3))
                                                    / Math.max(
                                                            0.1,
                                                            with("swellTo", 2.2)
                                                                    - with("swellFrom", 0.3)),
                                            0,
                                            1))
                            * 1.0;
        if (!is("shake") && !is("flop") && t < move.lock + 0.2 && !off) {
            Vector3d o = k.frame(new Vector3d(strike).add(0, 1, 0));
            headYaw =
                    KinematicRig.lerp(
                            headYaw, KinematicRig.clamp(Math.atan2(o.x, o.z), -0.35, 0.35), 0.6);
        }
        if (is("tongue")) tongues();
        if (is("leap") && !jumped && t >= with("jumpAt", 0.7) && !off) {
            jumped = true;
            String no = k.leapTo(strike, true, with("crouch", 0.3) * q, with("fly", 1.3) * q);
            if (no != null) {
                k.log.accept("does not leap: " + no);
                off = true;
            }
        }
        if (is("leap") && jumped && k.leapT >= 0) strike.set(k.leapEnd());
        while (!off && told < move.events.size() && t >= move.events.get(told).t()) {
            String what = move.events.get(told++).what();
            switch (what) {
                case "croak" -> {
                    k.land.sound("SFX_Frog_Croak", k.throatAt());
                    k.land.sound("SFX_Toad_Rhino_Alerted", k.throatAt());
                    k.land.effect("roar", k.throatAt(), 1.0 * q);
                    event.accept("swell");
                }
                case "belly" -> {
                    strike.set(k.centre().x, k.groundY(), k.centre().z);
                    k.land.sound("SFX_Golem_Earth_Slam_Impact", strike);
                    k.land.dust("clods", strike, 2 * q);
                    k.slosh(1);
                    event.accept("belly");
                }
                case "whoosh" -> k.land.sound("SFX_Toad_Rhino_Tongue_Whoosh", k.mouth());
                case "gulp" -> k.land.sound("SFX_Drink_Gulps", k.mouth());
                case "spit" -> k.land.sound("SFX_Goblin_Feastmaster_Vomit_Splash", k.mouth());
                case "slosh" -> k.slosh(0.6);
                case "hum" -> k.land.sound("SFX_Frog_Idle", k.throatAt());
                default -> event.accept(what);
            }
        }
    }

    private void tongues() {
        double sf = with("shootFrom", 1.0),
                st = with("shootTo", 1.3),
                pt = with("pullTo", 2.4),
                spF = with("spitFrom", 3.0),
                spT = with("spitTo", 3.25);
        Vector3d m = k.mouth();
        if (t < sf || off) {
            tongue = 0;
            shotFrom.set(m);
            if (off) k.land.tongue(null, null, 0);
            return;
        }
        if (aim == 0) {
            Vector3d to = new Vector3d(strike).add(0, 1.0, 0).sub(m);
            double l = to.length(), most = with("reach", 70) * s;
            aim = Math.min(l, most);
            dir.set(to).div(Math.max(1e-6, l));
            k.land.sound("SFX_Toad_Rhino_Tongue_Whoosh", m);
        }
        double out;
        if (t < st) out = KinematicRig.ease((t - sf) / (st - sf));
        else if (t < st + 0.15) out = 1;
        else if (t < pt) out = 1 - KinematicRig.ease((t - st - 0.15) / (pt - st - 0.15));
        else out = 0;
        tongue = out;
        Vector3d tip = new Vector3d(dir).mul(aim * out).add(m);
        if (t >= spF && t < spT + 0.1) {
            double u = KinematicRig.clamp((t - spF) / (spT - spF), 0, 1);
            double sp = u * u * (2 - u);
            tip.set(k.ahead()).mul(with("spit", 10) * s * sp).add(m).add(0, 4 * s * sp, 0);
        }
        tipAt.set(tip);
        if (out > 0.02) k.land.tongue(m, tip, with("thick", 3.2) * q);
        else k.land.tongue(null, null, 0);
        if (t >= st && told < move.events.size() && out > 0.98) strike.set(tip);
    }

    Vector3d tongueTip() {
        return tipAt.lengthSquared() == 0 ? k.mouth() : new Vector3d(tipAt);
    }

    public boolean snaps() {
        return is("tongue") && t > with("shootFrom", 1.0) - 0.2 && t < with("pullTo", 2.4) + 0.4;
    }

    public double drive() {
        return off ? Double.NaN : 0;
    }

    public boolean holdsFeet() {
        return !off && !is("leap");
    }

    public boolean turns() {
        return !off && !is("shake") && !is("flop") && t < move.lock + 0.3;
    }

    @Override
    public void abort() {
        off = true;
        k.land.tongue(null, null, 0);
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
        return is("shake") || is("flop");
    }

    @Override
    boolean riders() {
        return is("shake") || is("flop");
    }

    @Override
    boolean grips() {
        return is("tongue") && !off && k.jaws();
    }

    @Override
    boolean holds() {
        return is("tongue")
                && !off
                && t < with("spitFrom", 3.0) + 0.75 * (with("spitTo", 3.25) - with("spitFrom", 3.0))
                && k.jaws();
    }

    @Override
    Vector3d grip() {
        return tongueTip();
    }

    @Override
    public boolean lost(boolean holds) {
        return switch (move.name) {
            case "tongue" -> !k.jaws();
            case "croak" -> !k.sacs();
            case "leap" -> k.legs() < 4 && !jumped;
            case "flop" -> k.legs() < 3;
            default -> false;
        };
    }

    @Override
    public String with() {
        return switch (move.name) {
            case "tongue" -> "tongue";
            case "croak" -> "croak";
            case "leap", "flop" -> "belly";
            default -> "back";
        };
    }

    @Override
    public boolean uses(String part) {
        String p = ToadBody.part(part);
        return switch (move.name) {
            case "tongue" -> p.equals("head") || p.equals("jaw");
            case "croak" -> p.equals("throat") || p.equals("jaw");
            default -> false;
        };
    }

    @Override
    public double reach(Vector3d p) {
        double hit = MoveLibrary.rule("hit", "armRadius", 4.5) * s;
        return switch (move.name) {
            case "tongue" -> p.distance(tongueTip()) - with("pad", 1.5) * s + 0 * hit;
            case "croak" -> {
                Vector3d c = k.throatAt();
                yield Math.hypot(p.x - c.x, p.z - c.z)
                        - with("blast", 12) * s
                        + Math.max(0, Math.abs(p.y - c.y) - 8 * s)
                        + hit;
            }
            case "leap", "flop" ->
                    k.under(p) + Math.max(0, p.y - k.groundY() - 6 * s) - with("edge", 2) * s + hit;
            default -> 1e9;
        };
    }

    @Override
    public Vector3d tip() {
        return switch (move.name) {
            case "tongue" -> tongueTip();
            case "croak" -> k.throatAt();
            default -> new Vector3d(k.centre().x, k.groundY(), k.centre().z);
        };
    }

    @Override
    Vector3d lands() {
        return is("tongue") || is("croak")
                ? strike
                : new Vector3d(k.centre().x, k.groundY(), k.centre().z);
    }

    @Override
    @Nullable
    Vector3d way() {
        return is("tongue") ? k.ahead() : null;
    }

    @Override
    public Vector3d from() {
        return is("croak") ? k.throatAt() : k.centre();
    }

    @Override
    double left() {
        return Math.max(0, (move.hitFrom - t) * q);
    }
}
